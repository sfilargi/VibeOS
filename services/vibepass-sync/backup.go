// SPDX-License-Identifier: GPL-3.0-only

package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"os"
	"path/filepath"
	"regexp"
	"slices"
	"sync"
	"time"

	bolt "go.etcd.io/bbolt"
)

// Scheduled snapshots of the database (owner 2026-12-23: "let's add 1 to the server. the backup path should be
// configurable"). bbolt holds the file under an exclusive lock, so only this process can copy it; the copy is taken
// in a read transaction (Tx.WriteTo, the live backup bbolt's README describes), so it is one consistent point in time
// while requests go on. Each snapshot is written to a temporary file, synced, opened read-only and checked with
// Tx.Check, then renamed into place; only then are the oldest snapshots beyond the kept number removed. Files are
// named vault-<UTC time>.db, and only files of exactly that form are ever removed.

const stampFormat = "20060102T150405Z"

var snapshotName = regexp.MustCompile(`^vault-(\d{8}T\d{6}Z)\.db$`)

type Backups struct {
	dir   string
	every time.Duration
	keep  int
	store *Store
	log   *slog.Logger
	now   func() time.Time

	mu      sync.Mutex
	failing error // the latest attempt's error; nil once one succeeds
}

// Failing returns the error of the latest backup attempt, or nil if it succeeded (or none was made yet). /healthz
// reports it, so a failing backup shows in the container health and the monitoring watching it.
func (b *Backups) Failing() error {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.failing
}

func (b *Backups) setFailing(err error) {
	b.mu.Lock()
	b.failing = err
	b.mu.Unlock()
}

// snapshots lists the snapshot files, oldest first, with their times.
func (b *Backups) snapshots() (names []string, times []time.Time, err error) {
	entries, err := os.ReadDir(b.dir)
	if errors.Is(err, os.ErrNotExist) {
		return nil, nil, nil
	}
	if err != nil {
		return nil, nil, err
	}
	for _, e := range entries {
		m := snapshotName.FindStringSubmatch(e.Name())
		if m == nil || !e.Type().IsRegular() {
			continue
		}
		t, err := time.Parse(stampFormat, m[1])
		if err != nil {
			continue
		}
		names = append(names, e.Name())
		times = append(times, t)
	}
	idx := make([]int, len(names))
	for i := range idx {
		idx[i] = i
	}
	slices.SortFunc(idx, func(x, y int) int { return times[x].Compare(times[y]) })
	sn, st := make([]string, len(idx)), make([]time.Time, len(idx))
	for i, j := range idx {
		sn[i], st[i] = names[j], times[j]
	}
	return sn, st, nil
}

// due returns how long until the next snapshot: none yet, or the newest older than the interval, means now.
func (b *Backups) due() time.Duration {
	_, times, err := b.snapshots()
	if err != nil || len(times) == 0 {
		return 0
	}
	return max(0, times[len(times)-1].Add(b.every).Sub(b.now()))
}

// Take writes one snapshot and removes the oldest beyond the kept number (a failure to remove one is logged; the
// snapshot still counts). Returns the snapshot's path.
func (b *Backups) Take() (string, error) {
	if err := os.MkdirAll(b.dir, 0o700); err != nil {
		return "", err
	}
	final := filepath.Join(b.dir, "vault-"+b.now().UTC().Format(stampFormat)+".db")
	tmp, err := os.CreateTemp(b.dir, ".vault-*.db.tmp") // mode 0600
	if err != nil {
		return "", err
	}
	defer os.Remove(tmp.Name()) // gone after the rename; cleans up after a failure
	_, err = b.store.Snapshot(tmp)
	if err == nil {
		err = tmp.Sync()
	}
	if cerr := tmp.Close(); err == nil {
		err = cerr
	}
	if err == nil {
		err = verifySnapshot(tmp.Name())
	}
	if err == nil {
		err = os.Rename(tmp.Name(), final)
	}
	if err == nil {
		err = syncDir(b.dir)
	}
	if err != nil {
		return "", err
	}
	if err := b.prune(); err != nil {
		b.log.Warn("old backups not removed", "dir", b.dir, "err", err)
	}
	return final, nil
}

func (b *Backups) prune() error {
	names, _, err := b.snapshots()
	if err != nil {
		return err
	}
	var errs []error
	for len(names) > b.keep {
		if err := os.Remove(filepath.Join(b.dir, names[0])); err != nil {
			errs = append(errs, err)
		}
		names = names[1:]
	}
	return errors.Join(errs...)
}

// verifySnapshot opens a snapshot read-only and checks every page, and that it is a vault.
func verifySnapshot(path string) error {
	db, err := bolt.Open(path, 0o600, &bolt.Options{ReadOnly: true, Timeout: time.Second})
	if err != nil {
		return fmt.Errorf("snapshot does not open: %w", err)
	}
	defer db.Close()
	return db.View(func(tx *bolt.Tx) error {
		for err := range tx.Check() {
			return fmt.Errorf("snapshot check: %w", err)
		}
		m := tx.Bucket(bMeta)
		if m == nil || len(m.Get(kUser)) == 0 {
			return errors.New("snapshot has no vault")
		}
		return nil
	})
}

func syncDir(dir string) error {
	d, err := os.Open(dir)
	if err != nil {
		return err
	}
	defer d.Close()
	return d.Sync()
}

// Run takes snapshots on schedule until ctx ends. A failed snapshot is logged and tried again within the hour.
func (b *Backups) Run(ctx context.Context) {
	retry := min(b.every, time.Hour)
	wait := b.due()
	for {
		t := time.NewTimer(wait)
		select {
		case <-ctx.Done():
			t.Stop()
			return
		case <-t.C:
		}
		start := time.Now()
		path, err := b.Take()
		if err != nil {
			b.log.Error("backup failed", "dir", b.dir, "err", err)
			b.setFailing(err)
			wait = retry
			continue
		}
		b.setFailing(nil)
		size := int64(-1)
		if fi, err := os.Stat(path); err == nil {
			size = fi.Size()
		}
		b.log.Info("backup written", "path", path, "bytes", size, "ms", time.Since(start).Milliseconds(), "keep", b.keep)
		wait = b.every
	}
}
