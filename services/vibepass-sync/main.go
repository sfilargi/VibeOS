// SPDX-License-Identifier: GPL-3.0-only

// vibepass-sync: the VibePass sync server (PROTOCOL.md). It stores only sealed data, orders records by their HLC,
// and signs phones and security keys in with WebAuthn. Configuration is by environment (README.md).
package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strconv"
	"strings"
	"syscall"
	"time"
)

var version = "dev" // set with -ldflags "-X main.version=…"

type Config struct {
	RPID        string
	RPOrigin    string
	AppOrigins  []string
	Listen      string
	DB          string
	SessionTTL  time.Duration
	BackupDir   string
	BackupEvery time.Duration
	BackupKeep  int
}

func configFromEnv() (Config, error) {
	c := Config{
		RPID:     os.Getenv("VAULT_RP_ID"),
		RPOrigin: os.Getenv("VAULT_RP_ORIGIN"),
		Listen:   envOr("VAULT_LISTEN", ":8080"),
		DB:       envOr("VAULT_DB", "/data/vault.db"),
	}
	if c.RPID == "" {
		return c, errors.New("VAULT_RP_ID is required (the server's host name, e.g. vault.lan.stavros.fi)")
	}
	if c.RPOrigin == "" {
		c.RPOrigin = "https://" + c.RPID
	}
	for _, o := range strings.Split(os.Getenv("VAULT_APP_ORIGINS"), ",") {
		if o = strings.TrimSpace(o); o != "" {
			c.AppOrigins = append(c.AppOrigins, o)
		}
	}
	if len(c.AppOrigins) == 0 {
		return c, errors.New("VAULT_APP_ORIGINS is required: android:apk-key-hash:<…> of VibePass on each phone")
	}
	ttl, err := time.ParseDuration(envOr("VAULT_SESSION_TTL", "1h"))
	if err != nil || ttl <= 0 {
		return c, fmt.Errorf("VAULT_SESSION_TTL: %q is not a positive duration", os.Getenv("VAULT_SESSION_TTL"))
	}
	c.SessionTTL = ttl
	c.BackupDir = envOr("VAULT_BACKUP_DIR", "/data/backups")
	if !filepath.IsAbs(c.BackupDir) {
		return c, fmt.Errorf("VAULT_BACKUP_DIR: %q is not an absolute path", c.BackupDir)
	}
	every, err := time.ParseDuration(envOr("VAULT_BACKUP_INTERVAL", "24h"))
	if err != nil || every < time.Minute {
		return c, fmt.Errorf("VAULT_BACKUP_INTERVAL: %q is not a duration of at least 1m", os.Getenv("VAULT_BACKUP_INTERVAL"))
	}
	c.BackupEvery = every
	keep, err := strconv.Atoi(envOr("VAULT_BACKUP_KEEP", "7"))
	if err != nil || keep < 1 {
		return c, fmt.Errorf("VAULT_BACKUP_KEEP: %q is not a number of at least 1", os.Getenv("VAULT_BACKUP_KEEP"))
	}
	c.BackupKeep = keep
	return c, nil
}

func envOr(k, def string) string {
	if v := os.Getenv(k); v != "" {
		return v
	}
	return def
}

// healthcheck is the container's HEALTHCHECK (the image has no shell or curl).
func healthcheck() int {
	addr := envOr("VAULT_LISTEN", ":8080")
	if strings.HasPrefix(addr, ":") {
		addr = "127.0.0.1" + addr
	}
	client := &http.Client{Timeout: 3 * time.Second}
	resp, err := client.Get("http://" + addr + "/healthz")
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		return 1
	}
	resp.Body.Close()
	if resp.StatusCode != 200 {
		return 1
	}
	return 0
}

func main() {
	if len(os.Args) > 1 {
		switch os.Args[1] {
		case "healthcheck":
			os.Exit(healthcheck())
		case "version":
			fmt.Println(version)
			return
		default:
			fmt.Fprintln(os.Stderr, "usage: vibepass-sync [healthcheck|version]")
			os.Exit(2)
		}
	}
	log := slog.New(slog.NewTextHandler(os.Stderr, nil))
	if err := run(log); err != nil {
		log.Error("stopped", "err", err)
		os.Exit(1)
	}
}

func run(log *slog.Logger) error {
	cfg, err := configFromEnv()
	if err != nil {
		return err
	}
	store, err := OpenStore(cfg.DB)
	if err != nil {
		return fmt.Errorf("open %s: %w", cfg.DB, err)
	}
	defer store.Close()
	auth, err := NewAuth(cfg, store, log)
	if err != nil {
		return err
	}
	backups := &Backups{dir: cfg.BackupDir, every: cfg.BackupEvery, keep: cfg.BackupKeep, store: store, log: log, now: time.Now}
	api := &API{auth: auth, store: store, log: log, cfg: cfg, backups: backups}
	srv := &http.Server{
		Addr:              cfg.Listen,
		Handler:           api.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       2 * time.Minute,
		WriteTimeout:      2 * time.Minute,
		IdleTimeout:       2 * time.Minute,
		MaxHeaderBytes:    16 << 10,
	}
	epoch, seq, _ := store.State()
	log.Info("vibepass-sync", "version", version, "rp_id", cfg.RPID, "listen", cfg.Listen, "epoch", epoch, "seq", seq,
		"credentials", store.CredentialCount())
	auth.AnnounceSetup()

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()
	log.Info("backups", "dir", cfg.BackupDir, "every", cfg.BackupEvery.String(), "keep", cfg.BackupKeep, "next_in", backups.due().Round(time.Second).String())
	backupsDone := make(chan struct{})
	go func() { backups.Run(ctx); close(backupsDone) }()
	defer func() { stop(); <-backupsDone }()
	errc := make(chan error, 1)
	go func() { errc <- srv.ListenAndServe() }()
	select {
	case err := <-errc:
		return err
	case <-ctx.Done():
	}
	shutdown, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	return srv.Shutdown(shutdown)
}
