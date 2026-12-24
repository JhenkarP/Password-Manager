# Security hardening log

This document records the security work done on Secure Vault so far. The project
is still a **prototype for test credentials only**; see [Remaining work](#remaining-work).

## Phase 0: Review and first fixes (commit `febff91`, "2027 Update 1")

### Review of the existing project
- **Features found:** registration and JWT sign-in with token refresh, a personal vault
  (add, search, view, copy, edit, delete), a password generator, admin tools (manage
  users and remove credentials), light/dark themes, and notification settings.
- **Stack:** React 19 + Vite + Tailwind CSS; Java 21 + Spring Boot; PostgreSQL; Docker
  Compose; GitHub Actions CI.
- **Gaps found:** saved vault passwords were stored as plaintext, the generator used
  `Math.random()`, authentication tokens were written to logs, and the README
  described features (encryption, audit logging) that did not match the code.

### Changes
| Area | Change |
|---|---|
| Password generator | Uses browser Web Crypto with unbiased selection, 8-64 characters, and guarantees every selected character type appears. Covered by unit tests. |
| Vault encryption | Saved passwords are encrypted at rest with server-managed AES-256-GCM (`VAULT_ENCRYPTION_KEY`). A fresh random nonce is used for every encryption and tampering is detected. |
| Migration | An opt-in Flyway migration (`VAULT_MIGRATE_LEGACY=true`) encrypts existing plaintext entries once, without deleting them. Tested on PostgreSQL 15. |
| Logging | Removed access tokens, refresh tokens, and the default admin password from logs. Token error messages no longer include details. |
| Deployment | Compose builds the local code, binds the backend and database ports to `127.0.0.1`, and waits for a healthy database. CI runs the backend tests against PostgreSQL. |
| Documentation | README rewritten to match the real features, setup steps, and limitations. |

## Phase 1: Secrets and account foundations

### Changes
| Area | Change |
|---|---|
| Signing key | The hardcoded JWT key is removed. The backend requires `JWT_SECRET` (at least 32 characters) and refuses to start without it or with the retired key. Changing it signs every user out. |
| Default admin | The built-in `admin` account with a known password is removed. The administrator is created from `ADMIN_USERNAME` and `ADMIN_PASSWORD` (at least 12 characters) on first start. |
| Admin recovery | Setting `ADMIN_RESET_PASSWORD=true` for one start resets an existing administrator's password and signs out its sessions. It cannot promote a regular user. |
| Retired default | The backend refuses to start while any administrator still uses the retired default password. |
| Database password | No longer written in the code or Compose file. `POSTGRES_PASSWORD` is required from `.env`; `.env.example` is a blank template. |
| API responses | User responses no longer include password hashes, refresh tokens, or token timestamps. |
| Registration bug | Registration accepted a client-supplied `id`, which could overwrite another user's account. `id`, `role`, and credentials from the client are now ignored. |
| Ignore rules | `.gitignore` now covers `.env` files, databases, backups, exports, keys, certificates, and logs. |
| Cleanup | Removed a commented-out command that contained a local path and a password. |

### How it was verified
- 15 backend tests pass, covering vault encryption, the migration, the admin bootstrap
  and recovery flow, JWT key checks, and JSON field hiding.
- The packaged application was started on a throwaway in-memory database and checked
  over HTTP: the old default login is rejected, the configured administrator works,
  a regular user cannot use the admin API, an injected `id` no longer affects the
  administrator, and no response or log exposes passwords or tokens.
- Frontend production build and generator tests pass.

## Remaining work

1. **Git history:** earlier commits still contain a retired signing key, default
   credentials, and old local database files. Treat anything that used them as exposed
   and rotate it. Cleaning history means rewriting it and cannot undo past downloads.
2. **Phase 2, sign-in security:** HTTPS and secure cookies, login rate limiting, session
   revocation, and MFA or passkeys.
3. **Phase 3, vault design:** admins limited to metadata, client-side encryption, named
   and shared vaults, auto-lock, audit events that never record secret values, and key
   rotation.
4. **Phase 4, quality:** security tests in CI, dependency and secret scanning, and
   fixing existing lint errors.
5. **Known limits today:** server-managed encryption does not protect against a
   compromised backend, and administrators can still view vault passwords through the
   admin API.
