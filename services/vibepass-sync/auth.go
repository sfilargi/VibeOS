// SPDX-License-Identifier: GPL-3.0-only

package main

import (
	"bytes"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base32"
	"encoding/base64"
	"errors"
	"log/slog"
	"strings"
	"sync"
	"time"
	"unicode"
	"unicode/utf8"

	"github.com/go-webauthn/webauthn/protocol"
	"github.com/go-webauthn/webauthn/webauthn"
)

// Sign-in is WebAuthn only (owner 2026-12-22: "Using passkey for authentication"): each phone has its own
// StrongBox key, each security key its own credential, all with user verification. A sign-in gives a short-lived
// bearer session (random, kept only as its SHA-256, in memory), as Vaultwarden and Gitea hand out a session after
// their WebAuthn login. The very first credential is registered with a one-time setup code that the server prints
// to its log while nothing is registered (Jenkins' initial admin password works the same way).

const (
	ceremonyTTL    = 5 * time.Minute
	maxCeremonies  = 256
	maxSetupErrors = 10
)

var (
	ErrUnauthorized = errors.New("not signed in")
	ErrSetupCode    = errors.New("wrong setup code")
	ErrSetupClosed  = errors.New("setup is closed: sign in with a registered phone or key")
	ErrCeremony     = errors.New("unknown or expired ceremony")
	ErrBusy         = errors.New("too many ceremonies in progress")
	ErrCounter      = errors.New("signature counter went backwards: possible cloned key")
	ErrBadName      = errors.New("name must be 1 to 64 printable characters")
	ErrBadKind      = errors.New(`kind must be "phone" or "key"`)
)

type ceremony struct {
	register bool
	setup    bool
	kind     string
	name     string
	data     webauthn.SessionData
	expires  time.Time
}

type Session struct {
	Credential []byte
	Kind       string
	Expires    time.Time
}

type Auth struct {
	wa    *webauthn.WebAuthn
	store *Store
	ttl   time.Duration
	now   func() time.Time
	log   *slog.Logger

	mu          sync.Mutex
	ceremonies  map[string]*ceremony
	sessions    map[[32]byte]*Session
	setupCode   string
	setupErrors int
}

func NewAuth(cfg Config, store *Store, log *slog.Logger) (*Auth, error) {
	wa, err := webauthn.New(&webauthn.Config{
		RPID:                  cfg.RPID,
		RPDisplayName:         "VibePass",
		RPOrigins:             []string{cfg.RPOrigin},
		RPOpaqueOrigins:       cfg.AppOrigins,
		AttestationPreference: protocol.PreferNoAttestation,
	})
	if err != nil {
		return nil, err
	}
	return &Auth{
		wa: wa, store: store, ttl: cfg.SessionTTL, now: time.Now, log: log,
		ceremonies: map[string]*ceremony{}, sessions: map[[32]byte]*Session{},
	}, nil
}

type vaultUser struct {
	id    []byte
	creds []webauthn.Credential
}

func (u vaultUser) WebAuthnID() []byte                         { return u.id }
func (u vaultUser) WebAuthnName() string                       { return "vibepass" }
func (u vaultUser) WebAuthnDisplayName() string                { return "VibePass vault" }
func (u vaultUser) WebAuthnCredentials() []webauthn.Credential { return u.creds }

func (a *Auth) user(filter func(Credential) bool) (vaultUser, error) {
	all, err := a.store.Credentials()
	if err != nil {
		return vaultUser{}, err
	}
	u := vaultUser{id: a.store.UserID()}
	for _, c := range all {
		if filter == nil || filter(c) {
			u.creds = append(u.creds, c.WebAuthn)
		}
	}
	return u, nil
}

func randomString(n int) string {
	b := make([]byte, n)
	if _, err := rand.Read(b); err != nil {
		panic(err)
	}
	return base64.RawURLEncoding.EncodeToString(b)
}

// AnnounceSetup prints a setup code while nothing is registered.
func (a *Auth) AnnounceSetup() {
	a.mu.Lock()
	defer a.mu.Unlock()
	a.announceSetupLocked()
}

func (a *Auth) announceSetupLocked() {
	if a.store.CredentialCount() > 0 {
		a.setupCode = ""
		return
	}
	b := make([]byte, 10)
	if _, err := rand.Read(b); err != nil {
		panic(err)
	}
	c := base32.StdEncoding.EncodeToString(b) // 16 characters, 80 bits
	a.setupCode, a.setupErrors = c, 0
	a.log.Info("no phone or key is registered yet; set up VibePass sync with this code",
		"setup_code", c[0:4]+"-"+c[4:8]+"-"+c[8:12]+"-"+c[12:16])
}

func normalizeCode(s string) string {
	return strings.Map(func(r rune) rune {
		if r == '-' || unicode.IsSpace(r) {
			return -1
		}
		return unicode.ToUpper(r)
	}, s)
}

func (a *Auth) checkSetupLocked(code string) error {
	if a.store.CredentialCount() > 0 {
		return ErrSetupClosed
	}
	if a.setupCode == "" {
		a.announceSetupLocked()
	}
	if subtle.ConstantTimeCompare([]byte(normalizeCode(code)), []byte(a.setupCode)) == 1 {
		return nil
	}
	a.setupErrors++
	if a.setupErrors >= maxSetupErrors {
		a.log.Warn("too many wrong setup codes; the code is replaced")
		a.announceSetupLocked()
	}
	return ErrSetupCode
}

func checkName(name string) error {
	if name == "" || utf8.RuneCountInString(name) > MaxName {
		return ErrBadName
	}
	for _, r := range name {
		if !unicode.IsPrint(r) {
			return ErrBadName
		}
	}
	return nil
}

func (a *Auth) putCeremonyLocked(c *ceremony) (string, error) {
	now := a.now()
	for id, old := range a.ceremonies {
		if now.After(old.expires) {
			delete(a.ceremonies, id)
		}
	}
	if len(a.ceremonies) >= maxCeremonies {
		return "", ErrBusy
	}
	id := randomString(16)
	c.expires = now.Add(ceremonyTTL)
	a.ceremonies[id] = c
	return id, nil
}

func (a *Auth) takeCeremony(id string, register bool) (*ceremony, error) {
	a.mu.Lock()
	defer a.mu.Unlock()
	c, ok := a.ceremonies[id]
	if !ok {
		return nil, ErrCeremony
	}
	delete(a.ceremonies, id) // one attempt per ceremony
	if c.register != register || a.now().After(c.expires) {
		return nil, ErrCeremony
	}
	return c, nil
}

// BeginRegistration starts registering a phone or key. Signed in (session != nil), or with the setup code while
// nothing is registered.
func (a *Auth) BeginRegistration(session *Session, kind, name, setupCode string) (string, *protocol.CredentialCreation, error) {
	if kind != KindPhone && kind != KindKey {
		return "", nil, ErrBadKind
	}
	if err := checkName(name); err != nil {
		return "", nil, err
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	if session == nil {
		if err := a.checkSetupLocked(setupCode); err != nil {
			return "", nil, err
		}
	}
	u, err := a.user(nil)
	if err != nil {
		return "", nil, err
	}
	var exclude []protocol.CredentialDescriptor
	for _, c := range u.creds {
		exclude = append(exclude, c.Descriptor())
	}
	no := false
	creation, data, err := a.wa.BeginRegistration(u,
		webauthn.WithAuthenticatorSelection(protocol.AuthenticatorSelection{
			RequireResidentKey: &no,
			ResidentKey:        protocol.ResidentKeyRequirementDiscouraged,
			UserVerification:   protocol.VerificationRequired,
		}),
		webauthn.WithConveyancePreference(protocol.PreferNoAttestation),
		webauthn.WithExclusions(exclude),
	)
	if err != nil {
		return "", nil, err
	}
	id, err := a.putCeremonyLocked(&ceremony{register: true, setup: session == nil, kind: kind, name: name, data: *data})
	if err != nil {
		return "", nil, err
	}
	return id, creation, nil
}

// FinishRegistration verifies the new credential and stores it.
func (a *Auth) FinishRegistration(ceremonyID string, response []byte) (*Credential, error) {
	c, err := a.takeCeremony(ceremonyID, true)
	if err != nil {
		return nil, err
	}
	parsed, err := protocol.ParseCredentialCreationResponseBytes(response)
	if err != nil {
		return nil, err
	}
	u, err := a.user(nil)
	if err != nil {
		return nil, err
	}
	wc, err := a.wa.CreateCredential(u, c.data, parsed)
	if err != nil {
		return nil, err
	}
	cred := Credential{ID: wc.ID, Kind: c.kind, Name: c.name, Created: a.now().UTC(), WebAuthn: *wc}
	if err := a.store.AddCredential(cred, c.setup); err != nil {
		return nil, err
	}
	if c.setup {
		a.mu.Lock()
		a.setupCode = ""
		a.mu.Unlock()
	}
	a.log.Info("registered", "kind", c.kind, "name", c.name)
	return &cred, nil
}

// BeginSignIn starts a sign-in with one credential (credentialID) or with any credential of a kind ("" for all).
func (a *Auth) BeginSignIn(credentialID []byte, kind string) (string, *protocol.CredentialAssertion, error) {
	if kind != "" && kind != KindPhone && kind != KindKey {
		return "", nil, ErrBadKind
	}
	u, err := a.user(func(c Credential) bool {
		return (credentialID == nil || bytes.Equal(c.ID, credentialID)) && (kind == "" || c.Kind == kind)
	})
	if err != nil {
		return "", nil, err
	}
	if len(u.creds) == 0 {
		return "", nil, ErrNotFound
	}
	assertion, data, err := a.wa.BeginLogin(u, webauthn.WithUserVerification(protocol.VerificationRequired))
	if err != nil {
		return "", nil, err
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	id, err := a.putCeremonyLocked(&ceremony{data: *data})
	if err != nil {
		return "", nil, err
	}
	return id, assertion, nil
}

// FinishSignIn verifies the assertion and opens a session. Returns the bearer token.
func (a *Auth) FinishSignIn(ceremonyID string, response []byte) (string, *Session, error) {
	c, err := a.takeCeremony(ceremonyID, false)
	if err != nil {
		return "", nil, err
	}
	parsed, err := protocol.ParseCredentialRequestResponseBytes(response)
	if err != nil {
		return "", nil, err
	}
	u, err := a.user(nil)
	if err != nil {
		return "", nil, err
	}
	wc, err := a.wa.ValidateLogin(u, c.data, parsed)
	if err != nil {
		return "", nil, err
	}
	if wc.Authenticator.CloneWarning {
		return "", nil, ErrCounter
	}
	all, err := a.store.Credentials()
	if err != nil {
		return "", nil, err
	}
	var kind string
	for _, s := range all {
		if bytes.Equal(s.ID, wc.ID) {
			kind = s.Kind
		}
	}
	now := a.now()
	if err := a.store.UpdateCredential(wc.ID, *wc, now.UTC()); err != nil {
		return "", nil, err
	}
	token := randomString(32)
	s := &Session{Credential: wc.ID, Kind: kind, Expires: now.Add(a.ttl)}
	a.mu.Lock()
	defer a.mu.Unlock()
	for k, old := range a.sessions {
		if now.After(old.Expires) {
			delete(a.sessions, k)
		}
	}
	a.sessions[sha256.Sum256([]byte(token))] = s
	return token, s, nil
}

// Session returns the live session for a bearer token.
func (a *Auth) Session(token string) (*Session, error) {
	if token == "" {
		return nil, ErrUnauthorized
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	k := sha256.Sum256([]byte(token))
	s, ok := a.sessions[k]
	if !ok {
		return nil, ErrUnauthorized
	}
	if a.now().After(s.Expires) {
		delete(a.sessions, k)
		return nil, ErrUnauthorized
	}
	return s, nil
}

func (a *Auth) SignOut(token string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	delete(a.sessions, sha256.Sum256([]byte(token)))
}

// RemoveCredential deletes a credential and ends its sessions.
// RenameCredential gives a phone or key a new name (the same rules as at registration).
func (a *Auth) RenameCredential(id []byte, name string) error {
	if err := checkName(name); err != nil {
		return err
	}
	if err := a.store.RenameCredential(id, name); err != nil {
		return err
	}
	a.log.Info("renamed a credential")
	return nil
}

func (a *Auth) RemoveCredential(id []byte) error {
	if err := a.store.DeleteCredential(id); err != nil {
		return err
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	for k, s := range a.sessions {
		if bytes.Equal(s.Credential, id) {
			delete(a.sessions, k)
		}
	}
	a.log.Info("removed a credential; the vault key is to be replaced")
	return nil
}
