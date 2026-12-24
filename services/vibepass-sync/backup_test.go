// SPDX-License-Identifier: GPL-3.0-only

package main

import (
	"context"
	"io"
	"log/slog"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"testing"
	"time"
)

func newBackups(t *testing.T, store *Store, dir string, clock *fakeClock) *Backups {
	return &Backups{dir: dir, every: 24 * time.Hour, keep: 3, store: store, log: slog.New(slog.NewTextHandler(io.Discard, nil)), now: clock.now}
}

func listDir(t *testing.T, dir string) []string {
	entries, err := os.ReadDir(dir)
	if err != nil {
		t.Fatal(err)
	}
	var names []string
	for _, e := range entries {
		names = append(names, e.Name())
	}
	slices.Sort(names)
	return names
}

func TestASnapshotIsAWholeVaultThatRestores(t *testing.T) {
	e := newEnv(t)
	phone := newSoftKey(t, testOrigin)
	e.register(phone, "phone", "macan", "")
	tok := e.signIn(phone)
	e.must(204, "PUT", "/v1/slots/"+b64(phone.id), tok, slot(phone.id, 1, 1))
	e.must(200, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": []any{entry(tag(1), hlc(1000, devA), "in-backup")}})

	dir := filepath.Join(t.TempDir(), "nested", "backups") // made if missing
	b := newBackups(t, e.store, dir, e.clock)
	if b.due() != 0 {
		t.Fatal("first snapshot not due at once")
	}
	path, err := b.Take()
	if err != nil {
		t.Fatal(err)
	}
	if want := "vault-" + e.clock.now().UTC().Format(stampFormat) + ".db"; filepath.Base(path) != want {
		t.Fatal(path, want)
	}
	if fi, _ := os.Stat(path); fi.Mode().Perm() != 0o600 {
		t.Fatal(fi.Mode())
	}
	if fi, _ := os.Stat(dir); fi.Mode().Perm() != 0o700 {
		t.Fatal(fi.Mode())
	}
	if got := listDir(t, dir); len(got) != 1 {
		t.Fatal("temporary file left:", got)
	}

	// Written after the snapshot: not in it.
	e.must(200, "POST", "/v1/sync", tok, map[string]any{"epoch": 1, "records": []any{entry(tag(2), hlc(2000, devA), "after")}})

	// Restore: the snapshot becomes the database.
	e.close()
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(e.path, data, 0o600); err != nil {
		t.Fatal(err)
	}
	e.open()
	tok = e.signIn(phone) // the credential came back with it
	ch := e.must(200, "GET", "/v1/sync?since=0", tok, nil)
	if got := strings.Join(blobs(ch["records"]), ","); got != "in-backup" {
		t.Fatal(got)
	}
	if s := e.must(200, "GET", "/v1/slots", tok, nil); len(s["slots"].([]any)) != 1 {
		t.Fatal(s)
	}
}

func TestOnlyTheNewestSnapshotsAreKeptAndNothingElseIsTouched(t *testing.T) {
	e := newEnv(t)
	dir := t.TempDir()
	for _, name := range []string{"notes.txt", "vault.db", "vault-latest.db", "vault-20260101T000000Z.db.bak"} {
		os.WriteFile(filepath.Join(dir, name), []byte("owner's"), 0o600)
	}
	os.Mkdir(filepath.Join(dir, "vault-20200101T000000Z.db"), 0o700) // a directory with a snapshot's name
	b := newBackups(t, e.store, dir, e.clock)
	var taken []string
	for i := 0; i < 5; i++ {
		p, err := b.Take()
		if err != nil {
			t.Fatal(err)
		}
		taken = append(taken, filepath.Base(p))
		e.clock.add(24 * time.Hour)
	}
	want := append([]string{"notes.txt", "vault-20200101T000000Z.db", "vault-20260101T000000Z.db.bak", "vault-latest.db", "vault.db"}, taken[2:]...)
	slices.Sort(want)
	if got := listDir(t, dir); !slices.Equal(got, want) {
		t.Fatalf("got %v\nwant %v", got, want)
	}
}

func TestTheScheduleSurvivesARestart(t *testing.T) {
	e := newEnv(t)
	dir := t.TempDir()
	b := newBackups(t, e.store, dir, e.clock)
	if _, err := b.Take(); err != nil {
		t.Fatal(err)
	}
	e.clock.add(5 * time.Hour)
	// A new process finds the snapshot from 5 h ago: the next is due in 19 h, not now.
	b2 := newBackups(t, e.store, dir, e.clock)
	// (File names keep whole seconds, so it may come up to a second early.)
	if d := b2.due(); d > 19*time.Hour || d <= 19*time.Hour-time.Second {
		t.Fatal(d)
	}
	e.clock.add(20 * time.Hour)
	if d := b2.due(); d != 0 {
		t.Fatal(d)
	}
}

func TestAFailedSnapshotLeavesNothingBehind(t *testing.T) {
	store, err := OpenStore(filepath.Join(t.TempDir(), "vault.db"))
	if err != nil {
		t.Fatal(err)
	}
	store.Close() // the copy cannot be read
	dir := t.TempDir()
	b := newBackups(t, store, dir, &fakeClock{t: time.Now()})
	if _, err := b.Take(); err == nil {
		t.Fatal("snapshot of a closed database")
	}
	if got := listDir(t, dir); len(got) != 0 {
		t.Fatal(got)
	}
}

func TestACorruptSnapshotIsRefused(t *testing.T) {
	dir := t.TempDir()
	p := filepath.Join(dir, "x.db")
	os.WriteFile(p, []byte(strings.Repeat("not a database ", 1000)), 0o600)
	if err := verifySnapshot(p); err == nil {
		t.Fatal("garbage verified")
	}
}

func TestHealthReportsAFailingBackupUntilOneSucceeds(t *testing.T) {
	e := newEnv(t)
	parent := t.TempDir()
	dir := filepath.Join(parent, "backups")
	os.WriteFile(dir, []byte("a file where the directory should be"), 0o600) // MkdirAll fails
	b := newBackups(t, e.store, dir, e.clock)
	b.every = 50 * time.Millisecond // retries after the same, in this test
	e.srv.Config.Handler = (&API{auth: e.auth, store: e.store, log: b.log, cfg: Config{RPID: testRPID}, backups: b}).Handler()
	if out := e.must(200, "GET", "/healthz", "", nil); out["status"] != "ok" {
		t.Fatal(out)
	}
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan struct{})
	go func() { b.Run(ctx); close(done) }()
	defer func() { cancel(); <-done }()
	waitFor(t, func() bool { return b.Failing() != nil })
	if out := e.must(503, "GET", "/healthz", "", nil); out["status"] != "backup failing" {
		t.Fatal(out)
	}
	// Fixed: the next attempt works and the server is healthy again.
	os.Remove(dir)
	waitFor(t, func() bool { return b.Failing() == nil })
	e.must(200, "GET", "/healthz", "", nil)
	if len(listDir(t, dir)) == 0 {
		t.Fatal("no snapshot after recovery")
	}
}

func waitFor(t *testing.T, cond func() bool) {
	t.Helper()
	deadline := time.Now().Add(5 * time.Second)
	for !cond() {
		if time.Now().After(deadline) {
			t.Fatal("timed out")
		}
		time.Sleep(10 * time.Millisecond)
	}
}

func TestRunTakesASnapshotAndStops(t *testing.T) {
	e := newEnv(t)
	dir := t.TempDir()
	b := newBackups(t, e.store, dir, e.clock)
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan struct{})
	go func() { b.Run(ctx); close(done) }()
	deadline := time.Now().Add(5 * time.Second)
	for len(listDir(t, dir)) == 0 && time.Now().Before(deadline) {
		time.Sleep(10 * time.Millisecond)
	}
	cancel()
	select {
	case <-done:
	case <-time.After(5 * time.Second):
		t.Fatal("Run did not stop")
	}
	if got := listDir(t, dir); len(got) != 1 || !snapshotName.MatchString(got[0]) {
		t.Fatal(got)
	}
}
