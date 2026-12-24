// SPDX-License-Identifier: GPL-3.0-only

package main

import (
	"bytes"
	"crypto/rand"
	"encoding/base64"
	"encoding/binary"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"regexp"
	"time"

	"github.com/go-webauthn/webauthn/webauthn"
	bolt "go.etcd.io/bbolt"
)

// The server keeps only what PROTOCOL.md lists: sealed records, sealed history entries, key slots and the
// WebAuthn credentials that may sign in. It cannot open any of it; it only orders records by their HLC.
//
// One bbolt file (etcd's single-file transactional store). Buckets:
//
//	meta         user (WebAuthn user handle), epoch, seq, rotate
//	credentials  credential id -> Credential (JSON)
//	slots        credential id -> Slot (JSON)
//	records      tag -> seq(8) | len(hlc)(1) | hlc | blob
//	history      tag | hlc -> seq(8) | blob
//	seq          seq(8) -> 'r' | tag   or   'h' | tag | hlc
//
// Every stored change takes the next sequence number, so a client asks for "everything after N" (the sync token
// of Etebase and Standard Notes); a replaced record drops its old sequence entry.

var (
	bMeta        = []byte("meta")
	bCredentials = []byte("credentials")
	bSlots       = []byte("slots")
	bRecords     = []byte("records")
	bHistory     = []byte("history")
	bSeq         = []byte("seq")

	kUser   = []byte("user")
	kEpoch  = []byte("epoch")
	kSeq    = []byte("seq")
	kRotate = []byte("rotate")
)

const (
	TagSize     = 32
	MaxBlob     = 64 << 10
	MaxSlotPart = 16 << 10
	MaxName     = 64
	KindPhone   = "phone"
	KindKey     = "key"
)

// An HLC as VibePass writes it (vault/Hlc.kt encode()): 13 hex digits of milliseconds, 6 of counter, the 16-hex-digit
// device id. Fixed width and lower case, so comparing the strings orders them as Hlc.compareTo does.
var hlcPattern = regexp.MustCompile(`^[0-9a-f]{13}-[0-9a-f]{6}-[0-9a-f]{16}$`)

// B64 is binary data carried in JSON as unpadded base64url, as WebAuthn's JSON forms carry it.
type B64 []byte

func (b B64) MarshalJSON() ([]byte, error) {
	return json.Marshal(base64.RawURLEncoding.EncodeToString(b))
}

func (b *B64) UnmarshalJSON(d []byte) error {
	var s string
	if err := json.Unmarshal(d, &s); err != nil {
		return err
	}
	v, err := base64.RawURLEncoding.Strict().DecodeString(s)
	if err != nil {
		return fmt.Errorf("not unpadded base64url: %w", err)
	}
	*b = v
	return nil
}

// Entry is one sealed record or history entry: an opaque tag naming the field, its HLC, and the sealed envelope.
type Entry struct {
	Tag  B64    `json:"t"`
	HLC  string `json:"h"`
	Blob B64    `json:"b"`
}

func (e Entry) check() error {
	switch {
	case len(e.Tag) != TagSize:
		return invalid("tag must be %d bytes", TagSize)
	case !hlcPattern.MatchString(e.HLC):
		return invalid("bad hlc")
	case len(e.Blob) == 0 || len(e.Blob) > MaxBlob:
		return invalid("blob must be 1 to %d bytes", MaxBlob)
	}
	return nil
}

// Slot is one credential's copy of the vault key, in the rotateable form of Bitwarden's RotateableKeySet
// (bitwarden-crypto keys/rotateable_key_set.rs): the vault key encapsulated to a public key, that public key sealed
// with the vault key, and the private key sealed with the credential's own key. All three are opaque here.
type Slot struct {
	Credential          B64    `json:"credential"`
	Epoch               uint64 `json:"epoch"`
	EncapsulatedKey     B64    `json:"encapsulated_key"`
	EncryptedPublicKey  B64    `json:"encrypted_public_key"`
	EncryptedPrivateKey B64    `json:"encrypted_private_key"`
}

func (s Slot) check() error {
	if len(s.Credential) == 0 {
		return invalid("slot without credential")
	}
	for _, p := range [][]byte{s.EncapsulatedKey, s.EncryptedPublicKey, s.EncryptedPrivateKey} {
		if len(p) == 0 || len(p) > MaxSlotPart {
			return invalid("slot parts must be 1 to %d bytes", MaxSlotPart)
		}
	}
	return nil
}

// Credential is a phone or security key that may sign in.
type Credential struct {
	ID       B64                 `json:"id"`
	Kind     string              `json:"kind"`
	Name     string              `json:"name"`
	Created  time.Time           `json:"created"`
	LastUsed time.Time           `json:"last_used,omitzero"`
	WebAuthn webauthn.Credential `json:"webauthn"`
}

// Changes is one page of a pull.
type Changes struct {
	Epoch   uint64  `json:"epoch"`
	Seq     uint64  `json:"seq"`
	More    bool    `json:"more"`
	Rotate  bool    `json:"rotate"`
	Records []Entry `json:"records"`
	History []Entry `json:"history"`
}

// EpochError: the request names an epoch that is not the current one (the vault key was replaced).
type EpochError struct{ Current uint64 }

func (e *EpochError) Error() string { return fmt.Sprintf("epoch is %d", e.Current) }

var (
	ErrNotFound       = errors.New("not found")
	ErrLastCredential = errors.New("the last phone or key cannot be removed")
	ErrSinceAhead     = errors.New("since is ahead of the server")
	ErrNotEmpty       = errors.New("a phone or key is already registered")
	ErrExists         = errors.New("credential already registered")
	ErrStale          = errors.New("the vault changed since your last pull")
)

// InvalidError: a value that breaks the rules of PROTOCOL.md (sizes, formats, epochs of new slots).
type InvalidError struct{ Msg string }

func (e *InvalidError) Error() string { return e.Msg }

func invalid(format string, args ...any) error { return &InvalidError{fmt.Sprintf(format, args...)} }

// SlotSetError: a rotation does not carry a new slot for every credential that has one.
type SlotSetError struct{ Msg string }

func (e *SlotSetError) Error() string { return e.Msg }

type Store struct{ db *bolt.DB }

func OpenStore(path string) (*Store, error) {
	db, err := bolt.Open(path, 0o600, &bolt.Options{Timeout: 5 * time.Second})
	if err != nil {
		return nil, err
	}
	err = db.Update(func(tx *bolt.Tx) error {
		for _, b := range [][]byte{bMeta, bCredentials, bSlots, bRecords, bHistory, bSeq} {
			if _, err := tx.CreateBucketIfNotExists(b); err != nil {
				return err
			}
		}
		m := tx.Bucket(bMeta)
		if m.Get(kUser) != nil {
			return nil
		}
		user := make([]byte, 32)
		if _, err := rand.Read(user); err != nil {
			return err
		}
		if err := m.Put(kUser, user); err != nil {
			return err
		}
		if err := putU64(m, kEpoch, 1); err != nil {
			return err
		}
		return putU64(m, kSeq, 0)
	})
	if err != nil {
		db.Close()
		return nil, err
	}
	return &Store{db: db}, nil
}

func (s *Store) Close() error { return s.db.Close() }

// Snapshot writes a consistent copy of the whole database (a read transaction; writes go on meanwhile).
func (s *Store) Snapshot(w io.Writer) (n int64, err error) {
	err = s.db.View(func(tx *bolt.Tx) error {
		n, err = tx.WriteTo(w)
		return err
	})
	return n, err
}

func u64(n uint64) []byte { return binary.BigEndian.AppendUint64(nil, n) }

func getU64(b *bolt.Bucket, k []byte) uint64 {
	v := b.Get(k)
	if len(v) != 8 {
		return 0
	}
	return binary.BigEndian.Uint64(v)
}

func putU64(b *bolt.Bucket, k []byte, n uint64) error { return b.Put(k, u64(n)) }

func (s *Store) UserID() (id []byte) {
	_ = s.db.View(func(tx *bolt.Tx) error {
		id = bytes.Clone(tx.Bucket(bMeta).Get(kUser))
		return nil
	})
	return id
}

// State returns the current epoch, the last sequence number and whether a key rotation is due.
func (s *Store) State() (epoch, seq uint64, rotate bool) {
	_ = s.db.View(func(tx *bolt.Tx) error {
		m := tx.Bucket(bMeta)
		epoch, seq, rotate = getU64(m, kEpoch), getU64(m, kSeq), getU64(m, kRotate) == 1
		return nil
	})
	return
}

func (s *Store) Credentials() (out []Credential, err error) {
	err = s.db.View(func(tx *bolt.Tx) error {
		return tx.Bucket(bCredentials).ForEach(func(_, v []byte) error {
			var c Credential
			if err := json.Unmarshal(v, &c); err != nil {
				return err
			}
			out = append(out, c)
			return nil
		})
	})
	return out, err
}

func (s *Store) CredentialCount() (n int) {
	_ = s.db.View(func(tx *bolt.Tx) error {
		n = tx.Bucket(bCredentials).Stats().KeyN
		return nil
	})
	return n
}

// AddCredential stores a new credential. With onlyIfEmpty it is refused once any credential exists (the first
// registration, made with the setup code).
func (s *Store) AddCredential(c Credential, onlyIfEmpty bool) error {
	v, err := json.Marshal(c)
	if err != nil {
		return err
	}
	return s.db.Update(func(tx *bolt.Tx) error {
		b := tx.Bucket(bCredentials)
		if onlyIfEmpty && b.Stats().KeyN > 0 {
			return ErrNotEmpty
		}
		if b.Get(c.ID) != nil {
			return ErrExists
		}
		return b.Put(c.ID, v)
	})
}

// UpdateCredential stores the credential state after a sign-in (signature counter, flags, last use).
func (s *Store) UpdateCredential(id []byte, wa webauthn.Credential, at time.Time) error {
	return s.db.Update(func(tx *bolt.Tx) error {
		b := tx.Bucket(bCredentials)
		old := b.Get(id)
		if old == nil {
			return ErrNotFound
		}
		var c Credential
		if err := json.Unmarshal(old, &c); err != nil {
			return err
		}
		c.WebAuthn, c.LastUsed = wa, at
		v, err := json.Marshal(c)
		if err != nil {
			return err
		}
		return b.Put(id, v)
	})
}

// DeleteCredential removes a credential and its slot, and marks the vault key for rotation: whoever held that
// credential may have the current key. The last credential cannot go (nothing could open the vault afterwards).
func (s *Store) DeleteCredential(id []byte) error {
	return s.db.Update(func(tx *bolt.Tx) error {
		b := tx.Bucket(bCredentials)
		if b.Get(id) == nil {
			return ErrNotFound
		}
		if b.Stats().KeyN <= 1 {
			return ErrLastCredential
		}
		if err := b.Delete(id); err != nil {
			return err
		}
		if err := tx.Bucket(bSlots).Delete(id); err != nil {
			return err
		}
		return putU64(tx.Bucket(bMeta), kRotate, 1)
	})
}

// RenameCredential changes the name the owner gave a credential; nothing else about it changes.
func (s *Store) RenameCredential(id []byte, name string) error {
	return s.db.Update(func(tx *bolt.Tx) error {
		b := tx.Bucket(bCredentials)
		v := b.Get(id)
		if v == nil {
			return ErrNotFound
		}
		var c Credential
		if err := json.Unmarshal(v, &c); err != nil {
			return err
		}
		c.Name = name
		out, err := json.Marshal(c)
		if err != nil {
			return err
		}
		return b.Put(id, out)
	})
}

func (s *Store) Slots() (epoch uint64, out []Slot, err error) {
	err = s.db.View(func(tx *bolt.Tx) error {
		epoch = getU64(tx.Bucket(bMeta), kEpoch)
		return tx.Bucket(bSlots).ForEach(func(_, v []byte) error {
			var sl Slot
			if err := json.Unmarshal(v, &sl); err != nil {
				return err
			}
			out = append(out, sl)
			return nil
		})
	})
	return epoch, out, err
}

// PutSlot stores a credential's slot for the current epoch.
func (s *Store) PutSlot(sl Slot) error {
	if err := sl.check(); err != nil {
		return err
	}
	v, err := json.Marshal(sl)
	if err != nil {
		return err
	}
	return s.db.Update(func(tx *bolt.Tx) error {
		if cur := getU64(tx.Bucket(bMeta), kEpoch); sl.Epoch != cur {
			return &EpochError{cur}
		}
		if tx.Bucket(bCredentials).Get(sl.Credential) == nil {
			return ErrNotFound
		}
		return tx.Bucket(bSlots).Put(sl.Credential, v)
	})
}

// Push stores records that are newer than what the server has (by HLC; an equal HLC is the same write sent again)
// and history entries it does not have yet. Returns how many changed and the last sequence number.
func (s *Store) Push(epoch uint64, records, history []Entry) (stored int, seq uint64, err error) {
	for _, e := range append(append([]Entry(nil), records...), history...) {
		if err := e.check(); err != nil {
			return 0, 0, err
		}
	}
	err = s.db.Update(func(tx *bolt.Tx) error {
		m := tx.Bucket(bMeta)
		if cur := getU64(m, kEpoch); cur != epoch {
			return &EpochError{cur}
		}
		seq = getU64(m, kSeq)
		n, err := putEntries(tx, &seq, records, history)
		if err != nil {
			return err
		}
		stored = n
		return putU64(m, kSeq, seq)
	})
	return stored, seq, err
}

func putEntries(tx *bolt.Tx, seq *uint64, records, history []Entry) (int, error) {
	rb, hb, sb := tx.Bucket(bRecords), tx.Bucket(bHistory), tx.Bucket(bSeq)
	n := 0
	for _, e := range records {
		if old := rb.Get(e.Tag); old != nil {
			oldSeq, oldHLC, _ := decodeRecord(old)
			if e.HLC <= oldHLC {
				continue
			}
			if err := sb.Delete(u64(oldSeq)); err != nil {
				return n, err
			}
		}
		*seq++
		if err := rb.Put(bytes.Clone(e.Tag), encodeRecord(*seq, e.HLC, e.Blob)); err != nil {
			return n, err
		}
		if err := sb.Put(u64(*seq), append([]byte{'r'}, e.Tag...)); err != nil {
			return n, err
		}
		n++
	}
	for _, e := range history {
		k := append(bytes.Clone(e.Tag), e.HLC...)
		if hb.Get(k) != nil {
			continue
		}
		*seq++
		if err := hb.Put(k, append(u64(*seq), e.Blob...)); err != nil {
			return n, err
		}
		if err := sb.Put(u64(*seq), append([]byte{'h'}, k...)); err != nil {
			return n, err
		}
		n++
	}
	return n, nil
}

func encodeRecord(seq uint64, hlc string, blob []byte) []byte {
	v := make([]byte, 0, 9+len(hlc)+len(blob))
	v = binary.BigEndian.AppendUint64(v, seq)
	v = append(v, byte(len(hlc)))
	v = append(v, hlc...)
	return append(v, blob...)
}

func decodeRecord(v []byte) (seq uint64, hlc string, blob []byte) {
	seq = binary.BigEndian.Uint64(v[:8])
	n := int(v[8])
	return seq, string(v[9 : 9+n]), bytes.Clone(v[9+n:])
}

// maxPullBytes bounds the sealed data in one page of a pull (a page always holds at least one change).
var maxPullBytes = 16 << 20

// Pull returns up to limit changes with sequence numbers after since, oldest first.
func (s *Store) Pull(since uint64, limit int) (*Changes, error) {
	ch := &Changes{Records: []Entry{}, History: []Entry{}}
	err := s.db.View(func(tx *bolt.Tx) error {
		m := tx.Bucket(bMeta)
		cur := getU64(m, kSeq)
		ch.Epoch, ch.Rotate = getU64(m, kEpoch), getU64(m, kRotate) == 1
		if since > cur {
			return ErrSinceAhead
		}
		rb, hb := tx.Bucket(bRecords), tx.Bucket(bHistory)
		c := tx.Bucket(bSeq).Cursor()
		count, size := 0, 0
		k, v := c.Seek(u64(since + 1))
		for ; k != nil && count < limit && size < maxPullBytes; k, v = c.Next() {
			switch v[0] {
			case 'r':
				tag := v[1:]
				_, hlc, blob := decodeRecord(rb.Get(tag))
				ch.Records = append(ch.Records, Entry{Tag: bytes.Clone(tag), HLC: hlc, Blob: blob})
				size += len(blob)
			case 'h':
				tag, hlc := v[1:1+TagSize], string(v[1+TagSize:])
				blob := bytes.Clone(hb.Get(v[1:])[8:])
				ch.History = append(ch.History, Entry{Tag: bytes.Clone(tag), HLC: hlc, Blob: blob})
				size += len(blob)
			}
			ch.Seq = binary.BigEndian.Uint64(k)
			count++
		}
		if k != nil {
			ch.More = true
		} else {
			ch.Seq = cur
		}
		return nil
	})
	if err != nil {
		return nil, err
	}
	return ch, nil
}

// Rotate replaces the whole vault with one sealed under a new vault key: every record, every history entry and a
// new slot for every credential that has one, in one transaction. The epoch moves on and the rotation mark clears.
// seen is the last sequence number the rotating client merged: if anything arrived after it, the rotation would drop
// it, so it is refused (compare-and-swap, as Etebase's stoken and Standard Notes' sync token guard their writes).
func (s *Store) Rotate(from, seen uint64, records, history []Entry, slots []Slot) (epoch, seq uint64, err error) {
	for _, e := range append(append([]Entry(nil), records...), history...) {
		if err := e.check(); err != nil {
			return 0, 0, err
		}
	}
	for _, sl := range slots {
		if err := sl.check(); err != nil {
			return 0, 0, err
		}
		if sl.Epoch != from+1 {
			return 0, 0, invalid("new slots must be for epoch %d", from+1)
		}
	}
	err = s.db.Update(func(tx *bolt.Tx) error {
		m := tx.Bucket(bMeta)
		if cur := getU64(m, kEpoch); cur != from {
			return &EpochError{cur}
		}
		if getU64(m, kSeq) != seen {
			return ErrStale
		}
		creds := tx.Bucket(bCredentials)
		given := map[string]bool{}
		for _, sl := range slots {
			id := string(sl.Credential)
			if given[id] {
				return &SlotSetError{"two slots for one credential"}
			}
			if creds.Get(sl.Credential) == nil {
				return &SlotSetError{"slot for a credential that is not registered"}
			}
			given[id] = true
		}
		if err := tx.Bucket(bSlots).ForEach(func(k, _ []byte) error {
			if !given[string(k)] {
				return &SlotSetError{"every credential with a slot needs a new slot"}
			}
			return nil
		}); err != nil {
			return err
		}
		for _, b := range [][]byte{bRecords, bHistory, bSeq, bSlots} {
			if err := tx.DeleteBucket(b); err != nil {
				return err
			}
			if _, err := tx.CreateBucket(b); err != nil {
				return err
			}
		}
		seq = getU64(m, kSeq)
		if _, err := putEntries(tx, &seq, records, history); err != nil {
			return err
		}
		sb := tx.Bucket(bSlots)
		for _, sl := range slots {
			v, err := json.Marshal(sl)
			if err != nil {
				return err
			}
			if err := sb.Put(bytes.Clone(sl.Credential), v); err != nil {
				return err
			}
		}
		epoch = from + 1
		if err := putU64(m, kEpoch, epoch); err != nil {
			return err
		}
		if err := putU64(m, kRotate, 0); err != nil {
			return err
		}
		return putU64(m, kSeq, seq)
	})
	return epoch, seq, err
}
