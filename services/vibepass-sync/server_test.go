// SPDX-License-Identifier: GPL-3.0-only

package main

import (
	"bytes"
	"crypto/rand"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"
)

const (
	testRPID   = "vault.example.test"
	testOrigin = "android:apk-key-hash:AF1uPGG5KmjjeXLrDCpjCmm6lk66EctkVLJ6iqsLfqY"
	otherApp   = "android:apk-key-hash:EOYQnwP3b69b_ZNqrK56yZKPcqLrZgF7R70FvYeQnZc"
)

type fakeClock struct {
	mu sync.Mutex
	t  time.Time
}

func (c *fakeClock) now() time.Time { c.mu.Lock(); defer c.mu.Unlock(); return c.t }
func (c *fakeClock) add(d time.Duration) {
	c.mu.Lock()
	c.t = c.t.Add(d)
	c.mu.Unlock()
}

type env struct {
	t     *testing.T
	srv   *httptest.Server
	auth  *Auth
	store *Store
	clock *fakeClock
	path  string
}

func newEnv(t *testing.T) *env {
	t.Helper()
	path := filepath.Join(t.TempDir(), "vault.db")
	e := &env{t: t, path: path, clock: &fakeClock{t: time.Now()}}
	e.open()
	return e
}

func (e *env) open() {
	store, err := OpenStore(e.path)
	if err != nil {
		e.t.Fatal(err)
	}
	cfg := Config{RPID: testRPID, RPOrigin: "https://" + testRPID, AppOrigins: []string{testOrigin, otherApp}, SessionTTL: time.Hour}
	log := slog.New(slog.NewTextHandler(io.Discard, nil))
	auth, err := NewAuth(cfg, store, log)
	if err != nil {
		e.t.Fatal(err)
	}
	auth.now = e.clock.now
	auth.AnnounceSetup()
	e.store, e.auth = store, auth
	e.srv = httptest.NewServer((&API{auth: auth, store: store, log: log, cfg: cfg}).Handler())
	e.t.Cleanup(e.close)
}

func (e *env) close() {
	if e.srv != nil {
		e.srv.Close()
		e.store.Close()
		e.srv = nil
	}
}

// call makes a request and decodes the JSON answer (nil for 204).
func (e *env) call(method, path, token string, body any) (int, map[string]any) {
	e.t.Helper()
	var r io.Reader
	if body != nil {
		b, err := json.Marshal(body)
		if err != nil {
			e.t.Fatal(err)
		}
		r = bytes.NewReader(b)
	}
	req, _ := http.NewRequest(method, e.srv.URL+path, r)
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		e.t.Fatal(err)
	}
	defer resp.Body.Close()
	var out map[string]any
	if resp.StatusCode != 204 {
		if err := json.NewDecoder(resp.Body).Decode(&out); err != nil {
			e.t.Fatalf("%s %s: %d, body not JSON: %v", method, path, resp.StatusCode, err)
		}
	}
	return resp.StatusCode, out
}

func (e *env) must(want int, method, path, token string, body any) map[string]any {
	e.t.Helper()
	got, out := e.call(method, path, token, body)
	if got != want {
		e.t.Fatalf("%s %s: status %d, want %d (%v)", method, path, got, want, out)
	}
	return out
}

func (e *env) setupCode() string {
	e.auth.mu.Lock()
	defer e.auth.mu.Unlock()
	return e.auth.setupCode
}

// register runs a whole registration; token "" uses the setup code.
func (e *env) register(k *softKey, kind, name, token string) map[string]any {
	e.t.Helper()
	req := map[string]any{"kind": kind, "name": name}
	if token == "" {
		req["setup_code"] = e.setupCode()
	}
	begin := e.must(200, "POST", "/v1/register/begin", token, req)
	return e.must(201, "POST", "/v1/register/finish", "", map[string]any{
		"ceremony": begin["ceremony"], "credential": k.create(begin["publicKey"].(map[string]any)),
	})["credential"].(map[string]any)
}

func (e *env) signIn(k *softKey) string {
	e.t.Helper()
	begin := e.must(200, "POST", "/v1/signin/begin", "", map[string]any{"credential": b64(k.id)})
	out := e.must(200, "POST", "/v1/signin/finish", "", map[string]any{
		"ceremony": begin["ceremony"], "credential": k.get(begin["publicKey"].(map[string]any)),
	})
	return out["token"].(string)
}

func tag(n byte) []byte { t := make([]byte, TagSize); t[0] = n; return t }

func hlc(ms int64, device string) string { return fmt.Sprintf("%013x-%06x-%s", ms, 0, device) }

const devA, devB = "00000000000000aa", "00000000000000bb"

func entry(t []byte, h string, blob string) map[string]any {
	return map[string]any{"t": b64(t), "h": h, "b": b64([]byte(blob))}
}

func blobs(list any) []string {
	var out []string
	for _, x := range list.([]any) {
		m := x.(map[string]any)
		b, _ := decodeB64(m["b"].(string))
		out = append(out, string(b))
	}
	return out
}

func decodeB64(s string) ([]byte, error) {
	var b B64
	err := json.Unmarshal([]byte(`"`+s+`"`), &b)
	return b, err
}

func TestSetupCodeRegistersTheFirstPhoneOnly(t *testing.T) {
	e := newEnv(t)
	if st := e.must(200, "GET", "/v1/status", "", nil); st["setup"] != true || st["rp_id"] != testRPID {
		t.Fatalf("status %v", st)
	}
	code := e.setupCode()
	if len(code) != 16 {
		t.Fatalf("setup code %q", code)
	}
	e.must(401, "POST", "/v1/register/begin", "", map[string]any{"kind": "phone", "name": "macan"})
	if out := e.must(403, "POST", "/v1/register/begin", "", map[string]any{"kind": "phone", "name": "macan", "setup_code": "AAAA-BBBB-CCCC-DDDD"}); out["error"] != "setup_code" {
		t.Fatal(out)
	}
	// The code as a person types it: grouped, lower case.
	grouped := strings.ToLower(code[0:4] + "-" + code[4:8] + " " + code[8:12] + "-" + code[12:16])
	phone := newSoftKey(t, testOrigin)
	begin := e.must(200, "POST", "/v1/register/begin", "", map[string]any{"kind": "phone", "name": "macan", "setup_code": grouped})
	opts := begin["publicKey"].(map[string]any)
	sel := opts["authenticatorSelection"].(map[string]any)
	if sel["userVerification"] != "required" || sel["residentKey"] != "discouraged" || opts["rp"].(map[string]any)["id"] != testRPID {
		t.Fatalf("creation options %v", opts)
	}
	cred := e.must(201, "POST", "/v1/register/finish", "", map[string]any{"ceremony": begin["ceremony"], "credential": phone.create(opts)})["credential"].(map[string]any)
	if cred["kind"] != "phone" || cred["name"] != "macan" || cred["id"] != b64(phone.id) {
		t.Fatal(cred)
	}
	if st := e.must(200, "GET", "/v1/status", "", nil); st["setup"] != false {
		t.Fatal("still in setup")
	}
	if out := e.must(403, "POST", "/v1/register/begin", "", map[string]any{"kind": "phone", "name": "x", "setup_code": grouped}); out["error"] != "setup_closed" {
		t.Fatal(out)
	}
}

func TestTenWrongSetupCodesReplaceTheCode(t *testing.T) {
	e := newEnv(t)
	first := e.setupCode()
	for i := 0; i < maxSetupErrors; i++ {
		e.must(403, "POST", "/v1/register/begin", "", map[string]any{"kind": "phone", "name": "x", "setup_code": "WRONG"})
	}
	if e.setupCode() == first {
		t.Fatal("code not replaced")
	}
	e.must(403, "POST", "/v1/register/begin", "", map[string]any{"kind": "phone", "name": "x", "setup_code": first})
}

func TestSetupCeremonyCannotRegisterASecondPhone(t *testing.T) {
	e := newEnv(t)
	req := map[string]any{"kind": "phone", "name": "a", "setup_code": e.setupCode()}
	b1 := e.must(200, "POST", "/v1/register/begin", "", req)
	b2 := e.must(200, "POST", "/v1/register/begin", "", req)
	k1, k2 := newSoftKey(t, testOrigin), newSoftKey(t, testOrigin)
	e.must(201, "POST", "/v1/register/finish", "", map[string]any{"ceremony": b1["ceremony"], "credential": k1.create(b1["publicKey"].(map[string]any))})
	out := e.must(403, "POST", "/v1/register/finish", "", map[string]any{"ceremony": b2["ceremony"], "credential": k2.create(b2["publicKey"].(map[string]any))})
	if out["error"] != "setup_closed" {
		t.Fatal(out)
	}
}

func TestSignInAndSessions(t *testing.T) {
	e := newEnv(t)
	phone := newSoftKey(t, testOrigin)
	e.register(phone, "phone", "macan", "")
	token := e.signIn(phone)

	list := e.must(200, "GET", "/v1/credentials", token, nil)["credentials"].([]any)
	if len(list) != 1 || list[0].(map[string]any)["last_used"] == nil {
		t.Fatal(list)
	}
	e.must(401, "GET", "/v1/credentials", "", nil)
	e.must(401, "GET", "/v1/credentials", "not-a-token", nil)

	// The other phone's app origin is accepted too; a key registered from a session.
	key := newSoftKey(t, otherApp)
	e.register(key, "key", "YubiKey 1", token)
	if n := len(e.must(200, "GET", "/v1/credentials", token, nil)["credentials"].([]any)); n != 2 {
		t.Fatal(n)
	}
	// Renaming: any signed-in credential may rename any; same name rules as registration; nothing else changes.
	e.must(204, "PUT", "/v1/credentials/"+b64(key.id)+"/name", token, map[string]any{"name": "YubiKey blue"})
	e.must(204, "PUT", "/v1/credentials/"+b64(phone.id)+"/name", token, map[string]any{"name": "macan"})
	for _, c := range e.must(200, "GET", "/v1/credentials", token, nil)["credentials"].([]any) {
		m := c.(map[string]any)
		if want := map[string]string{"key": "YubiKey blue", "phone": "macan"}[m["kind"].(string)]; m["name"] != want {
			t.Fatal(m)
		}
	}
	if out := e.must(400, "PUT", "/v1/credentials/"+b64(key.id)+"/name", token, map[string]any{"name": ""}); out["error"] != "bad_request" {
		t.Fatal(out)
	}
	e.must(400, "PUT", "/v1/credentials/"+b64(key.id)+"/name", token, map[string]any{"name": "tab\there"})
	e.must(404, "PUT", "/v1/credentials/"+b64([]byte("no such credential"))+"/name", token, map[string]any{"name": "x"})
	e.must(401, "PUT", "/v1/credentials/"+b64(key.id)+"/name", "", map[string]any{"name": "x"})

	// Sign-in by kind lists all keys.
	begin := e.must(200, "POST", "/v1/signin/begin", "", map[string]any{"kind": "key"})
	allow := begin["publicKey"].(map[string]any)["allowCredentials"].([]any)
	if len(allow) != 1 || allow[0].(map[string]any)["id"] != b64(key.id) || begin["publicKey"].(map[string]any)["userVerification"] != "required" {
		t.Fatal(begin)
	}
	keyToken := e.must(200, "POST", "/v1/signin/finish", "", map[string]any{"ceremony": begin["ceremony"], "credential": key.get(begin["publicKey"].(map[string]any))})["token"].(string)

	// A ceremony is good for one attempt.
	e.must(400, "POST", "/v1/signin/finish", "", map[string]any{"ceremony": begin["ceremony"], "credential": key.get(begin["publicKey"].(map[string]any))})

	// Sign out ends that session only.
	e.must(204, "POST", "/v1/signout", keyToken, nil)
	e.must(401, "GET", "/v1/credentials", keyToken, nil)
	e.must(200, "GET", "/v1/credentials", token, nil)

	// Sessions expire.
	e.clock.add(61 * time.Minute)
	e.must(401, "GET", "/v1/credentials", token, nil)
}

func TestSignInIsRefusedWithoutUserVerificationOrFromAnotherApp(t *testing.T) {
	e := newEnv(t)
	phone := newSoftKey(t, testOrigin)
	e.register(phone, "phone", "macan", "")

	phone.flags = flagUP
	begin := e.must(200, "POST", "/v1/signin/begin", "", map[string]any{"credential": b64(phone.id)})
	if out := e.must(401, "POST", "/v1/signin/finish", "", map[string]any{"ceremony": begin["ceremony"], "credential": phone.get(begin["publicKey"].(map[string]any))}); out["error"] != "webauthn" {
		t.Fatal(out)
	}
	phone.flags = flagUP | flagUV

	phone.origin = "android:apk-key-hash:not-vibepass"
	begin = e.must(200, "POST", "/v1/signin/begin", "", map[string]any{"credential": b64(phone.id)})
	e.must(401, "POST", "/v1/signin/finish", "", map[string]any{"ceremony": begin["ceremony"], "credential": phone.get(begin["publicKey"].(map[string]any))})
	phone.origin = testOrigin

	phone.rpID = "evil.example"
	begin = e.must(200, "POST", "/v1/signin/begin", "", map[string]any{"credential": b64(phone.id)})
	e.must(401, "POST", "/v1/signin/finish", "", map[string]any{"ceremony": begin["ceremony"], "credential": phone.get(begin["publicKey"].(map[string]any))})
	phone.rpID = testRPID

	// A key nobody registered.
	stranger := newSoftKey(t, testOrigin)
	e.must(404, "POST", "/v1/signin/begin", "", map[string]any{"credential": b64(stranger.id)})
	begin = e.must(200, "POST", "/v1/signin/begin", "", map[string]any{})
	e.must(401, "POST", "/v1/signin/finish", "", map[string]any{"ceremony": begin["ceremony"], "credential": stranger.get(begin["publicKey"].(map[string]any))})

	// An expired ceremony.
	begin = e.must(200, "POST", "/v1/signin/begin", "", map[string]any{"credential": b64(phone.id)})
	e.clock.add(6 * time.Minute)
	e.must(400, "POST", "/v1/signin/finish", "", map[string]any{"ceremony": begin["ceremony"], "credential": phone.get(begin["publicKey"].(map[string]any))})
}

func TestACounterGoingBackIsRefused(t *testing.T) {
	e := newEnv(t)
	phone := newSoftKey(t, testOrigin)
	e.register(phone, "phone", "macan", "")
	token := e.signIn(phone)
	key := newSoftKey(t, testOrigin)
	e.register(key, "key", "YubiKey 1", token)
	e.signIn(key)
	e.signIn(key)
	key.counter = 0 // get() makes it 1, below the stored 2
	begin := e.must(200, "POST", "/v1/signin/begin", "", map[string]any{"credential": b64(key.id)})
	if out := e.must(401, "POST", "/v1/signin/finish", "", map[string]any{"ceremony": begin["ceremony"], "credential": key.get(begin["publicKey"].(map[string]any))}); out["error"] != "counter" {
		t.Fatal(out)
	}
}

func TestPhonesWithoutASignatureCounterSignInAgain(t *testing.T) {
	e := newEnv(t)
	phone := newSoftKey(t, testOrigin)
	phone.noCounter = true
	e.register(phone, "phone", "macan", "")
	for i := 0; i < 3; i++ {
		e.signIn(phone)
	}
}

func TestSyncKeepsTheNewestRecordAndAllHistory(t *testing.T) {
	e := newEnv(t)
	phone := newSoftKey(t, testOrigin)
	e.register(phone, "phone", "macan", "")
	tok := e.signIn(phone)

	e.must(401, "GET", "/v1/sync", "", nil)
	out := e.must(200, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": []any{
		entry(tag(1), hlc(1000, devA), "a1"), entry(tag(2), hlc(1000, devA), "b1"), entry(tag(3), hlc(1000, devA), "c1"),
	}})
	if out["stored"] != 3.0 || out["seq"] != 3.0 {
		t.Fatal(out)
	}
	ch := e.must(200, "GET", "/v1/sync?since=0", tok, nil)
	if ch["seq"] != 3.0 || ch["epoch"] != 1.0 || ch["more"] != false || len(ch["records"].([]any)) != 3 {
		t.Fatal(ch)
	}

	// Older and equal stamps lose; a newer one wins, whichever device wrote it.
	out = e.must(200, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": []any{
		entry(tag(1), hlc(999, devB), "a-old"), entry(tag(2), hlc(1000, devA), "b1-again"), entry(tag(3), hlc(1000, devB), "c2"),
	}})
	if out["stored"] != 1.0 {
		t.Fatal(out)
	}
	ch = e.must(200, "GET", "/v1/sync?since=3", tok, nil)
	if got := blobs(ch["records"]); len(got) != 1 || got[0] != "c2" || ch["seq"] != 4.0 {
		t.Fatal(ch)
	}
	// From 0 the replaced record appears once, with its new value.
	ch = e.must(200, "GET", "/v1/sync?since=0", tok, nil)
	if got := strings.Join(blobs(ch["records"]), ","); got != "a1,b1,c2" {
		t.Fatal(got)
	}

	// History is a set: the same (field, stamp) is kept once, every other one is kept.
	out = e.must(200, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "history": []any{
		entry(tag(3), hlc(1000, devA), "c1"), entry(tag(3), hlc(1000, devA), "c1-again"), entry(tag(3), hlc(500, devB), "c0"),
	}})
	if out["stored"] != 2.0 {
		t.Fatal(out)
	}
	ch = e.must(200, "GET", "/v1/sync?since=4", tok, nil)
	if got := strings.Join(blobs(ch["history"]), ","); got != "c1,c0" {
		t.Fatal(got)
	}

	// Pages.
	p1 := e.must(200, "GET", "/v1/sync?since=0&limit=2", tok, nil)
	if p1["more"] != true || p1["seq"] != 2.0 {
		t.Fatal(p1)
	}
	p2 := e.must(200, "GET", "/v1/sync?since=2&limit=2", tok, nil)
	p3 := e.must(200, "GET", fmt.Sprintf("/v1/sync?since=%v&limit=2", p2["seq"]), tok, nil)
	if p3["more"] != false || p3["seq"] != 6.0 {
		t.Fatal(p2, p3)
	}

	// Wrong epoch, a server that is behind, bad entries.
	if out := e.must(409, "POST", "/v1/sync", tok, map[string]any{"epoch": 2, "records": []any{}}); out["error"] != "epoch" || out["epoch"] != 1.0 {
		t.Fatal(out)
	}
	e.must(409, "GET", "/v1/sync?since=99", tok, nil)
	e.must(400, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": []any{entry(make([]byte, 31), hlc(1, devA), "x")}})
	e.must(400, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": []any{entry(tag(9), "0000000000001-000000-A", "x")}})
	e.must(400, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": []any{entry(tag(9), hlc(1, devA), "")}})
	e.must(400, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "unknown": true})
	e.must(400, "GET", "/v1/sync?since=x", tok, nil)
	// A refused push stores nothing, not even its valid entries.
	e.must(400, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": []any{entry(tag(9), hlc(5000, devA), "ok"), entry(tag(10), "bad", "x")}})
	if ch := e.must(200, "GET", "/v1/sync?since=6", tok, nil); len(ch["records"].([]any)) != 0 {
		t.Fatal(ch)
	}
}

func TestPagesAreBoundedBySize(t *testing.T) {
	e := newEnv(t)
	phone := newSoftKey(t, testOrigin)
	e.register(phone, "phone", "macan", "")
	tok := e.signIn(phone)
	defer func(old int) { maxPullBytes = old }(maxPullBytes)
	maxPullBytes = 250
	var recs []any
	for i := byte(1); i <= 5; i++ {
		recs = append(recs, entry(tag(i), hlc(1000, devA), strings.Repeat(string('a'+i), 100)))
	}
	e.must(200, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": recs})
	var got []string
	since, pages := 0.0, 0
	for more := true; more; pages++ {
		ch := e.must(200, "GET", fmt.Sprintf("/v1/sync?since=%v", since), tok, nil)
		got = append(got, blobs(ch["records"])...)
		since, more = ch["seq"].(float64), ch["more"].(bool)
	}
	if len(got) != 5 || pages != 2 {
		t.Fatalf("%d records in %d pages", len(got), pages)
	}
	maxPullBytes = 10 // smaller than one record: still one per page
	if ch := e.must(200, "GET", "/v1/sync?since=0", tok, nil); len(ch["records"].([]any)) != 1 || ch["more"] != true {
		t.Fatal(ch)
	}
}

func slot(cred []byte, epoch int, tagByte byte) map[string]any {
	p := func(n byte) string { return b64(bytes.Repeat([]byte{tagByte, n}, 8)) }
	return map[string]any{"credential": b64(cred), "epoch": epoch, "encapsulated_key": p(1), "encrypted_public_key": p(2), "encrypted_private_key": p(3)}
}

func TestRemovingAPhoneAndReplacingTheVaultKey(t *testing.T) {
	e := newEnv(t)
	a, b, key := newSoftKey(t, testOrigin), newSoftKey(t, otherApp), newSoftKey(t, testOrigin)
	e.register(a, "phone", "macan", "")
	ta := e.signIn(a)
	e.register(b, "phone", "grizzly", ta)
	e.register(key, "key", "YubiKey 1", ta)
	tb := e.signIn(b)

	for _, k := range []*softKey{a, b, key} {
		e.must(204, "PUT", "/v1/slots/"+b64(k.id), ta, slot(k.id, 1, 1))
	}
	e.must(409, "PUT", "/v1/slots/"+b64(a.id), ta, slot(a.id, 2, 1))
	e.must(400, "PUT", "/v1/slots/"+b64(a.id), ta, slot(b.id, 1, 1))
	stranger := newSoftKey(t, testOrigin)
	e.must(404, "PUT", "/v1/slots/"+b64(stranger.id), ta, slot(stranger.id, 1, 1))
	if s := e.must(200, "GET", "/v1/slots", tb, nil); len(s["slots"].([]any)) != 3 || s["epoch"] != 1.0 {
		t.Fatal(s)
	}
	e.must(200, "POST", "/v1/sync", ta, map[string]any{"epoch": 1,
		"records": []any{entry(tag(1), hlc(1000, devA), "old-key-a")}, "history": []any{entry(tag(1), hlc(900, devA), "old-key-h")}})

	// macan removes grizzly: its session ends, its slot goes, rotation is due.
	e.must(204, "DELETE", "/v1/credentials/"+b64(b.id), ta, nil)
	e.must(401, "GET", "/v1/sync", tb, nil)
	e.must(404, "DELETE", "/v1/credentials/"+b64(b.id), ta, nil)
	if ch := e.must(200, "GET", "/v1/sync", ta, nil); ch["rotate"] != true {
		t.Fatal(ch)
	}
	if s := e.must(200, "GET", "/v1/slots", ta, nil); len(s["slots"].([]any)) != 2 {
		t.Fatal(s)
	}

	// The rotation must carry a new slot for every credential that has one, for the next epoch.
	recs := []any{entry(tag(7), hlc(1000, devA), "new-key-a")}
	if out := e.must(400, "POST", "/v1/rotate", ta, map[string]any{"from_epoch": 1, "seq": 2, "records": recs, "slots": []any{slot(a.id, 2, 2)}}); out["error"] != "slots" {
		t.Fatal(out)
	}
	e.must(400, "POST", "/v1/rotate", ta, map[string]any{"from_epoch": 1, "seq": 2, "records": recs, "slots": []any{slot(a.id, 2, 2), slot(key.id, 3, 2)}})
	e.must(400, "POST", "/v1/rotate", ta, map[string]any{"from_epoch": 1, "seq": 2, "records": recs, "slots": []any{slot(a.id, 2, 2), slot(key.id, 2, 2), slot(b.id, 2, 2)}})
	e.must(409, "POST", "/v1/rotate", ta, map[string]any{"from_epoch": 2, "seq": 2, "records": recs, "slots": []any{slot(a.id, 3, 2), slot(key.id, 3, 2)}})
	// Something pushed after the rotating phone's last pull would be lost: refused as stale.
	if out := e.must(409, "POST", "/v1/rotate", ta, map[string]any{"from_epoch": 1, "seq": 1, "records": recs,
		"slots": []any{slot(a.id, 2, 2), slot(key.id, 2, 2)}}); out["error"] != "stale" {
		t.Fatal(out)
	}
	out := e.must(200, "POST", "/v1/rotate", ta, map[string]any{"from_epoch": 1, "seq": 2, "records": recs,
		"history": []any{entry(tag(7), hlc(900, devA), "new-key-h")}, "slots": []any{slot(a.id, 2, 2), slot(key.id, 2, 2)}})
	if out["epoch"] != 2.0 {
		t.Fatal(out)
	}
	ch := e.must(200, "GET", "/v1/sync?since=0", ta, nil)
	if ch["epoch"] != 2.0 || ch["rotate"] != false || strings.Join(blobs(ch["records"]), ",") != "new-key-a" || strings.Join(blobs(ch["history"]), ",") != "new-key-h" {
		t.Fatal(ch)
	}
	s := e.must(200, "GET", "/v1/slots", ta, nil)
	if s["epoch"] != 2.0 || len(s["slots"].([]any)) != 2 || s["slots"].([]any)[0].(map[string]any)["epoch"] != 2.0 {
		t.Fatal(s)
	}
	// A phone still on epoch 1 is told to fetch its slot.
	if out := e.must(409, "POST", "/v1/sync", ta, map[string]any{"epoch": 1, "records": []any{entry(tag(1), hlc(2000, devA), "late")}}); out["epoch"] != 2.0 {
		t.Fatal(out)
	}

	// The last credential stays: remove the key, then macan cannot remove itself.
	e.must(204, "DELETE", "/v1/credentials/"+b64(key.id), ta, nil)
	if out := e.must(409, "DELETE", "/v1/credentials/"+b64(a.id), ta, nil); out["error"] != "last_credential" {
		t.Fatal(out)
	}
}

func TestEverythingSurvivesARestart(t *testing.T) {
	e := newEnv(t)
	a := newSoftKey(t, testOrigin)
	e.register(a, "phone", "macan", "")
	tok := e.signIn(a)
	e.must(204, "PUT", "/v1/slots/"+b64(a.id), tok, slot(a.id, 1, 1))
	e.must(200, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": []any{entry(tag(1), hlc(1000, devA), "kept")}})
	user := e.store.UserID()

	e.close()
	e.open()
	if !bytes.Equal(e.store.UserID(), user) {
		t.Fatal("user handle changed")
	}
	if e.setupCode() != "" {
		t.Fatal("setup code offered with a phone registered")
	}
	e.must(401, "GET", "/v1/sync", tok, nil) // sessions live in memory only
	tok = e.signIn(a)
	ch := e.must(200, "GET", "/v1/sync?since=0", tok, nil)
	if strings.Join(blobs(ch["records"]), ",") != "kept" || ch["seq"] != 1.0 {
		t.Fatal(ch)
	}
	if s := e.must(200, "GET", "/v1/slots", tok, nil); len(s["slots"].([]any)) != 1 {
		t.Fatal(s)
	}
}

func TestNamesAndKindsAreChecked(t *testing.T) {
	e := newEnv(t)
	code := e.setupCode()
	for _, req := range []map[string]any{
		{"kind": "laptop", "name": "x", "setup_code": code},
		{"kind": "phone", "name": "", "setup_code": code},
		{"kind": "phone", "name": strings.Repeat("x", 65), "setup_code": code},
		{"kind": "phone", "name": "tab\there", "setup_code": code},
	} {
		e.must(400, "POST", "/v1/register/begin", "", req)
	}
	e.must(400, "POST", "/v1/signin/begin", "", map[string]any{"kind": "laptop"})
	e.must(404, "POST", "/v1/signin/begin", "", map[string]any{})
}

func TestRequestBodiesAreBounded(t *testing.T) {
	e := newEnv(t)
	big := make([]byte, smallBody+1)
	rand.Read(big)
	resp, err := http.Post(e.srv.URL+"/v1/signin/begin", "application/json", bytes.NewReader(append([]byte(`{"kind":"`), big...)))
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != 413 && resp.StatusCode != 400 {
		t.Fatal(resp.StatusCode)
	}
}
