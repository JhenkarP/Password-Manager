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

## Dependency update

Checked every dependency against its latest release and the OSV vulnerability database,
then applied the safe updates.

| Area | Before | After |
|---|---|---|
| Spring Boot | 3.5.3 (Tomcat 10.1.42 with 8 critical and 12 high advisories, plus Spring and Jackson advisories) | 3.5.16, with Tomcat 10.1.63, Jackson 2.21.10 and the PostgreSQL driver 42.7.15 pinned in `pom.xml` |
| JWT library (jjwt) | 0.11.5, using deprecated methods | 0.13.0, code ported to the current API with the same behavior |
| Password strength (zxcvbn) | 1.4.0 | 1.9.0 |
| Frontend packages | 23 vulnerable packages (4 critical, 13 high) | 0 vulnerabilities; version floors raised for axios, react-router-dom, postcss and vite |
| GitHub Actions | checkout v3, setup-java v3, upload-artifact v4 | v7, v6 and v7 |
| Docker build images | Maven 3.9.6, full JDK at runtime | current Maven 3.9 and a smaller JRE runtime image |

### Verification
- 29 backend tests pass on the updated libraries; the frontend builds, passes its tests,
  and `npm audit` reports 0 vulnerabilities.
- The packaged backend was rescanned: Tomcat, Jackson, Hibernate, PostgreSQL driver,
  Flyway, H2, Logback and the strength library have no known advisories.
- The updated stack was run behind Caddy over HTTPS and passed the same checks as before.
- Not tested here: Docker itself, so the Docker image changes are unverified.

### Advisories that remain, and why
- **Spring MVC, Spring Web and Spring Security (6.2.19 / 6.5.11):** the fixes exist only
  in Spring 7, which needs Spring Boot 4. The reported problems concern server-sent
  events, XSLT views, the Jetty reactive adapter, an expression-based request matcher
  and error-message escaping; this app uses none of those. One moderate advisory
  (non-constant-time comparison of security-sensitive values) is not mitigated.
- **jjwt 0.13.0 (JWE decompression memory exhaustion):** no fixed release exists. The app
  only reads signed tokens and never configures decryption, so it does not accept
  encrypted tokens.

### Not changed on purpose
- **Major frontend upgrades:** vite 8, eslint 10, lucide-react 1.x, the React plugin 6.x
  and the React hooks lint plugin 7. They are optional and can change behavior.
- **PostgreSQL 15 image:** still supported, but moving to a newer major version needs a
  dump and restore of the data volume, so it should be planned separately.
- **Backend container user:** the container still runs as root; running it as a
  non-root user is a worthwhile hardening step.

## Phase 2, Step B: Passkeys as a second sign-in factor

Passkeys (WebAuthn) add a second step after the password. Accounts without a passkey
sign in exactly as before.

### Changes
| Area | Change |
|---|---|
| Sign-in | If the account has a passkey, the password step returns a short-lived, single-use "second step" token instead of a session. No access token or cookie is issued until the passkey (or a recovery code) is verified. |
| Library | Yubico's `java-webauthn-server` 2.10.1 (BSD license, no known advisories). The server stores only each passkey's public key, signature counter, name and dates. Its HTTP client libraries (used only to fetch authenticator-vendor metadata, which this app never does) had 4 advisories, so they are pinned to patched releases. |
| Passkey checks | Challenges are random and single use, the origin and site name are checked, signatures and the signature counter are verified, and a stolen or replayed answer is rejected. |
| Lockout | A wrong passkey or recovery code counts toward the same 5-strike account lock as a wrong password. Each second-step token allows at most 5 tries and expires after 5 minutes. |
| Recovery codes | 10 random 80-bit codes per account, stored as SHA-256 hashes, shown once, each usable once. Using one is claimed atomically, so two simultaneous requests cannot both succeed. |
| Management | Settings has a Passkeys section to add (with a name), list and remove passkeys and to create new recovery codes. Each of those actions asks for the password again. Removing the last passkey turns the second step off and deletes the recovery codes. |
| Admin | The Admin page shows who has a passkey and offers a button to remove a user's passkeys and recovery codes when they lost every device. It cannot be used on administrator accounts. |
| Server recovery | `ADMIN_RESET_PASSWORD=true` also removes that administrator's passkeys, so a lost administrator device can be recovered from the server. |
| Deployment | `WEBAUTHN_RP_ID` and `WEBAUTHN_ORIGINS` are derived from `SITE_ADDRESS` in Compose. The development override allows the Vite address. |
| Frontend fix | The 401 refresh interceptor no longer fires for sign-in requests, so a wrong password or recovery code shows its message instead of reloading the page. |

### How it was verified
- 36 backend tests pass, on both the in-memory test database and a real PostgreSQL 15.
  7 new ones drive the full flow over HTTP with a software
  authenticator that signs real challenges: enrollment, sign-in, replay rejection,
  forged-key rejection with lockout, recovery codes (single use, case and dash
  insensitive), the per-token attempt limit, removing the last passkey, the admin
  reset, and a user trying to finish another user's registration.
- A real Chromium browser with a virtual authenticator walked through the actual app:
  register, sign in, add a passkey and see the recovery codes, sign out, be stopped at
  the second step after the password, sign in with the passkey, sign in with a recovery
  code (wrong code rejected, right code accepted, reuse rejected), and the admin
  removing a user's passkeys.
- Frontend production build passes. Lint shows no new problems.

### Known limits
- A passkey is only as safe as its device, and anyone with the password plus an open
  session can still remove a passkey after re-entering the password.
- Passkeys are bound to the site name, so changing `SITE_ADDRESS` makes existing
  passkeys unusable until recovery codes or an admin reset are used.
- The pending second-step state is kept in memory, so a backend restart makes people
  sign in again.
- Not tested: a physical security key or phone, and Safari or Firefox.

## Remaining work

1. **Spring Boot 4 migration:** needed to clear the last Spring advisories. It is a major
   upgrade (Spring Framework 7, Spring Security 7) and should be its own step.
2. **Git history:** earlier commits still contain a retired signing key, default
   credentials, and old local database files. Treat anything that used them as exposed
   and rotate it. Cleaning history means rewriting it and cannot undo past downloads.
3. **Phase 3, vault design:** admins limited to metadata, client-side encryption, named
   and shared vaults, auto-lock, audit events that never record secret values, and key
   rotation.
4. **Phase 4, quality:** security tests in CI, dependency and secret scanning, and
   fixing existing lint errors.
5. **Known limits today:** server-managed encryption does not protect against a
   compromised backend, and administrators can still view vault passwords through the
   admin API.
