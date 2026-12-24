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

## Phase 2, Step A: Sign-in protection

### Changes
| Area | Change |
|---|---|
| HTTPS | A Caddy reverse proxy (`web` service) serves the built frontend and proxies `/api` over HTTPS on `https://localhost`, with a locally issued certificate. A real domain gets a public certificate automatically. Backend and database ports are no longer published by default. |
| Cookies | The refresh cookie is `HttpOnly`, `Secure` and `SameSite=Strict`. `COOKIE_SECURE=false` is available for the explicit development override only. |
| Browser headers | The proxy sets a Content-Security-Policy, `X-Frame-Options`, `X-Content-Type-Options`, `Referrer-Policy` and `Permissions-Policy`. HSTS is left off for `localhost` because it would also pin plain-HTTP dev servers; enable it for a real domain. |
| Rate limiting | Sign-in and registration are limited per client address (20 per 5 minutes by default) and return `429` with `Retry-After`. Password changes are limited per user. |
| Account lockout | 5 consecutive failures lock an account for 15 minutes. A locked account answers exactly like a wrong password or an unknown user. Success clears the counter. |
| Session control | Refresh tokens are stored as SHA-256 hashes. Changing or admin-resetting a password revokes sessions and clears the cookie. Expired or malformed tokens now return `401` instead of a server error. |
| Password rules | New passwords must be 12-128 characters, must not contain the username, and must reach a "good" strength score. Applies to registration, password change and admin-created users. |
| Admin reset | Admins can reset a regular user's password from the Admin page. This signs the user out everywhere, clears any lock, and cannot be used on administrator accounts. |
| Bug fixes | Admin "add user" now rejects duplicates (`409`) instead of failing with a server error. Validation errors reach clients as `400` rather than a false `401`. |

### How it was verified
- 29 backend tests pass, including HTTP-level tests of the cookie attributes, lockout,
  rate limiting, expired tokens, password change, and admin reset.
- The packaged backend was run behind the official Caddy binary using the repository's
  `Caddyfile`: HTTPS served the site and API, security headers were present, the cookie
  carried `Secure; HttpOnly; SameSite=Strict`, weak passwords and malformed requests
  returned `400`, and lockout worked through the proxy.
- Frontend production build passes and the bundle no longer contains a hardcoded
  backend address.
- Not tested here: Docker itself (not installed on the test machine), so the Compose
  files and the frontend Dockerfile are unverified end to end.

### Known trade-offs
- Someone can deliberately lock another person's account until the lock expires or an
  admin resets the password.
- Rate-limit counters are in memory and reset when the backend restarts.
- Each user has one active session; signing in on a second device signs out the first.

## Remaining work

1. **Git history:** earlier commits still contain a retired signing key, default
   credentials, and old local database files. Treat anything that used them as exposed
   and rotate it. Cleaning history means rewriting it and cannot undo past downloads.
2. **Phase 2, Step B:** passkeys (WebAuthn) as multi-factor authentication, with
   recovery.
3. **Phase 3, vault design:** admins limited to metadata, client-side encryption, named
   and shared vaults, auto-lock, audit events that never record secret values, and key
   rotation.
4. **Phase 4, quality:** security tests in CI, dependency and secret scanning, and
   fixing existing lint errors.
5. **Known limits today:** server-managed encryption does not protect against a
   compromised backend, and administrators can still view vault passwords through the
   admin API.
