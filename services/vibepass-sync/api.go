// SPDX-License-Identifier: GPL-3.0-only

package main

import (
	"encoding/base64"
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/go-webauthn/webauthn/protocol"
)

// The HTTP API of PROTOCOL.md. JSON in and out; binary values as unpadded base64url; errors as
// {"error": code, "message": text}.

const (
	smallBody = 64 << 10
	bigBody   = 64 << 20
	maxPull   = 5000
	maxPush   = 100000
)

type API struct {
	auth  *Auth
	store *Store
	log   *slog.Logger
	cfg   Config
	// backups, when set, is reported by /healthz (503 while the latest snapshot attempt failed).
	backups *Backups
}

func (a *API) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", a.healthz)
	mux.HandleFunc("GET /v1/status", a.status)
	mux.HandleFunc("POST /v1/register/begin", a.registerBegin)
	mux.HandleFunc("POST /v1/register/finish", a.registerFinish)
	mux.HandleFunc("POST /v1/signin/begin", a.signinBegin)
	mux.HandleFunc("POST /v1/signin/finish", a.signinFinish)
	mux.HandleFunc("POST /v1/signout", a.authed(a.signout))
	mux.HandleFunc("GET /v1/credentials", a.authed(a.credentials))
	mux.HandleFunc("PUT /v1/credentials/{id}/name", a.authed(a.renameCredential))
	mux.HandleFunc("DELETE /v1/credentials/{id}", a.authed(a.deleteCredential))
	mux.HandleFunc("GET /v1/slots", a.authed(a.slots))
	mux.HandleFunc("PUT /v1/slots/{id}", a.authed(a.putSlot))
	mux.HandleFunc("GET /v1/sync", a.authed(a.pull))
	mux.HandleFunc("POST /v1/sync", a.authed(a.push))
	mux.HandleFunc("POST /v1/rotate", a.authed(a.rotate))
	return a.logging(mux)
}

type statusWriter struct {
	http.ResponseWriter
	status int
}

func (w *statusWriter) WriteHeader(code int) {
	w.status = code
	w.ResponseWriter.WriteHeader(code)
}

// logging records method, route pattern, status and duration; never bodies, query strings or tokens.
func (a *API) logging(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		sw := &statusWriter{ResponseWriter: w, status: 200}
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		next.ServeHTTP(sw, r)
		route := r.Pattern
		if route == "" {
			route = r.Method + " (no route)"
		}
		a.log.Info("request", "route", route, "status", sw.status, "ms", time.Since(start).Milliseconds())
	})
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(v)
}

func writeError(w http.ResponseWriter, status int, code, message string, extra map[string]any) {
	body := map[string]any{"error": code, "message": message}
	for k, v := range extra {
		body[k] = v
	}
	writeJSON(w, status, body)
}

// fail maps an error to its status and code.
func (a *API) fail(w http.ResponseWriter, err error) {
	var epoch *EpochError
	var slots *SlotSetError
	var mbe *http.MaxBytesError
	var pe *protocol.Error
	var inv *InvalidError
	switch {
	case errors.As(err, &inv):
		writeError(w, 400, "bad_request", inv.Msg, nil)
	case errors.As(err, &epoch):
		writeError(w, 409, "epoch", "the vault key was replaced; fetch your slot and pull again", map[string]any{"epoch": epoch.Current})
	case errors.As(err, &slots):
		writeError(w, 400, "slots", slots.Msg, nil)
	case errors.As(err, &mbe):
		writeError(w, 413, "too_large", "request body too large", nil)
	case errors.Is(err, ErrUnauthorized):
		writeError(w, 401, "unauthorized", err.Error(), nil)
	case errors.Is(err, ErrSetupCode):
		writeError(w, 403, "setup_code", err.Error(), nil)
	case errors.Is(err, ErrSetupClosed), errors.Is(err, ErrNotEmpty):
		writeError(w, 403, "setup_closed", ErrSetupClosed.Error(), nil)
	case errors.Is(err, ErrCounter):
		writeError(w, 401, "counter", err.Error(), nil)
	case errors.Is(err, ErrCeremony):
		writeError(w, 400, "ceremony", err.Error(), nil)
	case errors.Is(err, ErrBusy):
		writeError(w, 429, "busy", err.Error(), nil)
	case errors.Is(err, ErrNotFound):
		writeError(w, 404, "not_found", err.Error(), nil)
	case errors.Is(err, ErrLastCredential):
		writeError(w, 409, "last_credential", err.Error(), nil)
	case errors.Is(err, ErrSinceAhead):
		writeError(w, 409, "since_ahead", "the server has fewer changes than you have seen; pull from 0", nil)
	case errors.Is(err, ErrStale):
		writeError(w, 409, "stale", "the vault changed since your last pull; pull, merge and rotate again", nil)
	case errors.Is(err, ErrExists):
		writeError(w, 409, "exists", err.Error(), nil)
	case errors.As(err, &pe):
		// A WebAuthn ceremony that does not verify: wrong origin, signature, challenge, flags. Details go to the log
		// only, as go-webauthn advises (DevInfo is for the relying party, not the client).
		a.log.Warn("webauthn ceremony refused", "type", pe.Type, "details", pe.Details, "info", pe.DevInfo)
		writeError(w, 401, "webauthn", pe.Details, nil)
	case errors.Is(err, ErrBadName), errors.Is(err, ErrBadKind):
		writeError(w, 400, "bad_request", err.Error(), nil)
	default:
		a.log.Error("internal error", "err", err)
		writeError(w, 500, "internal", "internal error", nil)
	}
}

func decode(w http.ResponseWriter, r *http.Request, limit int64, v any) error {
	r.Body = http.MaxBytesReader(w, r.Body, limit)
	d := json.NewDecoder(r.Body)
	d.DisallowUnknownFields()
	if err := d.Decode(v); err != nil {
		var mbe *http.MaxBytesError
		if errors.As(err, &mbe) {
			return err
		}
		return invalid("%v", err)
	}
	if _, err := d.Token(); err != io.EOF {
		return invalid("trailing data after the JSON body")
	}
	return nil
}

func bearer(r *http.Request) string {
	h := r.Header.Get("Authorization")
	if t, ok := strings.CutPrefix(h, "Bearer "); ok {
		return t
	}
	return ""
}

func (a *API) authed(h func(http.ResponseWriter, *http.Request, *Session)) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		s, err := a.auth.Session(bearer(r))
		if err != nil {
			a.fail(w, err)
			return
		}
		h(w, r, s)
	}
}

func (a *API) healthz(w http.ResponseWriter, r *http.Request) {
	if a.backups != nil && a.backups.Failing() != nil {
		writeJSON(w, 503, map[string]string{"status": "backup failing"})
		return
	}
	writeJSON(w, 200, map[string]string{"status": "ok"})
}

func (a *API) status(w http.ResponseWriter, r *http.Request) {
	epoch, _, _ := a.store.State()
	writeJSON(w, 200, map[string]any{
		"service": "vibepass-sync",
		"version": version,
		"rp_id":   a.cfg.RPID,
		"setup":   a.store.CredentialCount() == 0,
		"epoch":   epoch,
	})
}

func (a *API) registerBegin(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Kind      string `json:"kind"`
		Name      string `json:"name"`
		SetupCode string `json:"setup_code,omitempty"`
	}
	if err := decode(w, r, smallBody, &req); err != nil {
		a.fail(w, err)
		return
	}
	var session *Session
	if t := bearer(r); t != "" {
		s, err := a.auth.Session(t)
		if err != nil {
			a.fail(w, err)
			return
		}
		session = s
	} else if req.SetupCode == "" {
		a.fail(w, ErrUnauthorized)
		return
	}
	id, creation, err := a.auth.BeginRegistration(session, req.Kind, req.Name, req.SetupCode)
	if err != nil {
		a.fail(w, err)
		return
	}
	writeJSON(w, 200, map[string]any{"ceremony": id, "publicKey": creation.Response})
}

type credentialView struct {
	ID       B64        `json:"id"`
	Kind     string     `json:"kind"`
	Name     string     `json:"name"`
	Created  time.Time  `json:"created"`
	LastUsed *time.Time `json:"last_used,omitempty"`
	HasSlot  bool       `json:"has_slot"`
}

func view(c Credential, slot bool) credentialView {
	v := credentialView{ID: c.ID, Kind: c.Kind, Name: c.Name, Created: c.Created, HasSlot: slot}
	if !c.LastUsed.IsZero() {
		t := c.LastUsed
		v.LastUsed = &t
	}
	return v
}

func (a *API) registerFinish(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Ceremony   string          `json:"ceremony"`
		Credential json.RawMessage `json:"credential"`
	}
	if err := decode(w, r, smallBody, &req); err != nil {
		a.fail(w, err)
		return
	}
	c, err := a.auth.FinishRegistration(req.Ceremony, req.Credential)
	if err != nil {
		a.fail(w, err)
		return
	}
	writeJSON(w, 201, map[string]any{"credential": view(*c, false)})
}

func (a *API) signinBegin(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Credential B64    `json:"credential,omitempty"`
		Kind       string `json:"kind,omitempty"`
	}
	if err := decode(w, r, smallBody, &req); err != nil {
		a.fail(w, err)
		return
	}
	id, assertion, err := a.auth.BeginSignIn(req.Credential, req.Kind)
	if err != nil {
		a.fail(w, err)
		return
	}
	writeJSON(w, 200, map[string]any{"ceremony": id, "publicKey": assertion.Response})
}

func (a *API) signinFinish(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Ceremony   string          `json:"ceremony"`
		Credential json.RawMessage `json:"credential"`
	}
	if err := decode(w, r, smallBody, &req); err != nil {
		a.fail(w, err)
		return
	}
	token, s, err := a.auth.FinishSignIn(req.Ceremony, req.Credential)
	if err != nil {
		a.fail(w, err)
		return
	}
	writeJSON(w, 200, map[string]any{"token": token, "expires": s.Expires.UTC(), "credential": B64(s.Credential), "kind": s.Kind})
}

func (a *API) signout(w http.ResponseWriter, r *http.Request, _ *Session) {
	a.auth.SignOut(bearer(r))
	w.WriteHeader(204)
}

func (a *API) credentials(w http.ResponseWriter, r *http.Request, _ *Session) {
	creds, err := a.store.Credentials()
	if err != nil {
		a.fail(w, err)
		return
	}
	_, slots, err := a.store.Slots()
	if err != nil {
		a.fail(w, err)
		return
	}
	has := map[string]bool{}
	for _, s := range slots {
		has[string(s.Credential)] = true
	}
	out := []credentialView{}
	for _, c := range creds {
		out = append(out, view(c, has[string(c.ID)]))
	}
	epoch, _, rotate := a.store.State()
	writeJSON(w, 200, map[string]any{"credentials": out, "epoch": epoch, "rotate": rotate})
}

func pathID(r *http.Request) ([]byte, error) {
	id, err := base64.RawURLEncoding.Strict().DecodeString(r.PathValue("id"))
	if err != nil || len(id) == 0 {
		return nil, invalid("credential id must be unpadded base64url")
	}
	return id, nil
}

func (a *API) renameCredential(w http.ResponseWriter, r *http.Request, _ *Session) {
	id, err := pathID(r)
	if err != nil {
		a.fail(w, err)
		return
	}
	var req struct {
		Name string `json:"name"`
	}
	if err := decode(w, r, smallBody, &req); err != nil {
		a.fail(w, err)
		return
	}
	if err := a.auth.RenameCredential(id, req.Name); err != nil {
		a.fail(w, err)
		return
	}
	w.WriteHeader(204)
}

func (a *API) deleteCredential(w http.ResponseWriter, r *http.Request, _ *Session) {
	id, err := pathID(r)
	if err == nil {
		err = a.auth.RemoveCredential(id)
	}
	if err != nil {
		a.fail(w, err)
		return
	}
	w.WriteHeader(204)
}

func (a *API) slots(w http.ResponseWriter, r *http.Request, _ *Session) {
	epoch, slots, err := a.store.Slots()
	if err != nil {
		a.fail(w, err)
		return
	}
	if slots == nil {
		slots = []Slot{}
	}
	writeJSON(w, 200, map[string]any{"epoch": epoch, "slots": slots})
}

func (a *API) putSlot(w http.ResponseWriter, r *http.Request, _ *Session) {
	id, err := pathID(r)
	if err != nil {
		a.fail(w, err)
		return
	}
	var sl Slot
	if err := decode(w, r, smallBody, &sl); err != nil {
		a.fail(w, err)
		return
	}
	if string(sl.Credential) != string(id) {
		a.fail(w, invalid("slot credential does not match the path"))
		return
	}
	if err := a.store.PutSlot(sl); err != nil {
		a.fail(w, err)
		return
	}
	w.WriteHeader(204)
}

func (a *API) pull(w http.ResponseWriter, r *http.Request, _ *Session) {
	q := r.URL.Query()
	since, err := strconv.ParseUint(q.Get("since"), 10, 64)
	if q.Get("since") == "" {
		since, err = 0, nil
	}
	limit := maxPull
	if l := q.Get("limit"); l != "" && err == nil {
		var n int
		n, err = strconv.Atoi(l)
		if err == nil && (n < 1 || n > maxPull) {
			err = invalid("limit out of range")
		}
		limit = n
	}
	if err != nil {
		a.fail(w, invalid("since and limit must be numbers"))
		return
	}
	ch, err := a.store.Pull(since, limit)
	if err != nil {
		a.fail(w, err)
		return
	}
	writeJSON(w, 200, ch)
}

func (a *API) push(w http.ResponseWriter, r *http.Request, _ *Session) {
	var req struct {
		Epoch   uint64  `json:"epoch"`
		Records []Entry `json:"records"`
		History []Entry `json:"history"`
	}
	if err := decode(w, r, bigBody, &req); err != nil {
		a.fail(w, err)
		return
	}
	if len(req.Records)+len(req.History) > maxPush {
		a.fail(w, invalid("too many entries in one push"))
		return
	}
	stored, seq, err := a.store.Push(req.Epoch, req.Records, req.History)
	if err != nil {
		a.fail(w, err)
		return
	}
	writeJSON(w, 200, map[string]any{"epoch": req.Epoch, "seq": seq, "stored": stored})
}

func (a *API) rotate(w http.ResponseWriter, r *http.Request, _ *Session) {
	var req struct {
		FromEpoch uint64  `json:"from_epoch"`
		Seq       uint64  `json:"seq"`
		Records   []Entry `json:"records"`
		History   []Entry `json:"history"`
		Slots     []Slot  `json:"slots"`
	}
	if err := decode(w, r, bigBody, &req); err != nil {
		a.fail(w, err)
		return
	}
	if len(req.Records)+len(req.History) > maxPush {
		a.fail(w, invalid("too many entries in one rotation"))
		return
	}
	epoch, seq, err := a.store.Rotate(req.FromEpoch, req.Seq, req.Records, req.History, req.Slots)
	if err != nil {
		a.fail(w, err)
		return
	}
	a.log.Info("vault key replaced", "epoch", epoch)
	writeJSON(w, 200, map[string]any{"epoch": epoch, "seq": seq})
}
