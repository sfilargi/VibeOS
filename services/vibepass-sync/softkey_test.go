// SPDX-License-Identifier: GPL-3.0-only

package main

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/binary"
	"encoding/json"
	"testing"

	"github.com/go-webauthn/webauthn/protocol/webauthncbor"
)

// softKey is a software WebAuthn authenticator for the tests: P-256 (COSE ES256), "none" attestation, the
// android:apk-key-hash origin a native app sends (WebAuthn L3 §5.8.1 CollectedClientData; authenticator data
// layout §6.1; attested credential data §6.5.1). It answers the options this server sends as VibePass will.
type softKey struct {
	t       *testing.T
	id      []byte
	key     *ecdsa.PrivateKey
	counter uint32
	origin  string
	rpID    string
	flags   byte // UP|UV unless a test clears one
	// noCounter: always 0, as an Android Keystore (StrongBox) key signs (it keeps no signature counter).
	noCounter bool
}

const (
	flagUP = 0x01
	flagUV = 0x04
	flagAT = 0x40
)

func newSoftKey(t *testing.T, origin string) *softKey {
	k, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	id := make([]byte, 16)
	rand.Read(id)
	return &softKey{t: t, id: id, key: k, origin: origin, rpID: testRPID, flags: flagUP | flagUV}
}

func b64(b []byte) string { return base64.RawURLEncoding.EncodeToString(b) }

func (k *softKey) clientData(typ, challenge string) []byte {
	cd, _ := json.Marshal(map[string]any{"type": typ, "challenge": challenge, "origin": k.origin, "crossOrigin": false})
	return cd
}

func (k *softKey) authData(attested bool) []byte {
	rp := sha256.Sum256([]byte(k.rpID))
	ad := append([]byte{}, rp[:]...)
	flags := k.flags
	if attested {
		flags |= flagAT
	}
	ad = append(ad, flags)
	ad = binary.BigEndian.AppendUint32(ad, k.counter)
	if attested {
		ad = append(ad, make([]byte, 16)...) // AAGUID: none
		ad = binary.BigEndian.AppendUint16(ad, uint16(len(k.id)))
		ad = append(ad, k.id...)
		x := k.key.PublicKey.X.FillBytes(make([]byte, 32))
		y := k.key.PublicKey.Y.FillBytes(make([]byte, 32))
		cose, err := webauthncbor.Marshal(map[int]any{1: 2, 3: -7, -1: 1, -2: x, -3: y})
		if err != nil {
			k.t.Fatal(err)
		}
		ad = append(ad, cose...)
	}
	return ad
}

// create answers PublicKeyCredentialCreationOptions with a RegistrationResponseJSON.
func (k *softKey) create(options map[string]any) json.RawMessage {
	challenge := options["challenge"].(string)
	cd := k.clientData("webauthn.create", challenge)
	att, err := webauthncbor.Marshal(map[string]any{"fmt": "none", "attStmt": map[string]any{}, "authData": k.authData(true)})
	if err != nil {
		k.t.Fatal(err)
	}
	out, _ := json.Marshal(map[string]any{
		"id": b64(k.id), "rawId": b64(k.id), "type": "public-key",
		"response": map[string]any{
			"clientDataJSON": b64(cd), "attestationObject": b64(att), "transports": []string{"internal"},
		},
		"clientExtensionResults": map[string]any{},
	})
	return out
}

// get answers PublicKeyCredentialRequestOptions with an AuthenticationResponseJSON.
func (k *softKey) get(options map[string]any) json.RawMessage {
	if !k.noCounter {
		k.counter++
	}
	challenge := options["challenge"].(string)
	cd := k.clientData("webauthn.get", challenge)
	ad := k.authData(false)
	h := sha256.Sum256(cd)
	digest := sha256.Sum256(append(append([]byte{}, ad...), h[:]...))
	sig, err := ecdsa.SignASN1(rand.Reader, k.key, digest[:])
	if err != nil {
		k.t.Fatal(err)
	}
	out, _ := json.Marshal(map[string]any{
		"id": b64(k.id), "rawId": b64(k.id), "type": "public-key",
		"response": map[string]any{
			"clientDataJSON": b64(cd), "authenticatorData": b64(ad), "signature": b64(sig),
		},
		"clientExtensionResults": map[string]any{},
	})
	return out
}
