# 🔐 Password Manager

A full-stack password manager prototype built with **Spring Boot** and **React**.
**Use test credentials only.** Vault passwords are encrypted at rest, but the
default administrator and deployment settings are not safe for production.

---

## 📌 Features
- **Accounts**: Registration, JWT-based sign-in and token refresh, sign-out, and username/password changes.
- **Passkeys (two-step sign-in)**: Add a passkey (fingerprint, face, screen lock or security key) in Settings. Once you have one, signing in needs your password **and** the passkey. One-time recovery codes cover a lost device.
- **Credential Management**:
  - Add, view, copy, update, and delete saved credentials.
  - Search by service name or username and see saved password strength.
  - Saved passwords are encrypted in PostgreSQL with server-managed AES-256-GCM.
- **Password Generator**:
  - Generate 8–64 characters using browser Web Crypto.
  - Each generated password contains at least one character from every selected character type.
- **Admin Tools**: List, add, and delete users, and remove saved credentials.
- **Preferences**: Light/dark theme and notification settings.
- **Credential Timestamps**: Records when a credential was created or updated; not a full activity log.

---

## 🛠 Tech Stack

### Backend
- **Java 21** + **Spring Boot**
- **Spring Security** with JWT
- **PostgreSQL** (Docker Compose provides PostgreSQL 15)
- **Maven**

### Frontend
- **React 19** + Vite + Tailwind CSS
- **Context API** for theme & toast notifications
- **Custom Hooks** for clipboard and local storage

---

## 📂 Project Structure
```
Password-Manager/
├── Backend/             # Spring Boot API, entities, and tests
├── Frontend/            # React pages, components, and API clients
├── docker-compose.yml   # Backend and PostgreSQL
└── README.md
```

---

## ⚙️ Setup & Run

### 1️⃣ Clone the repository
```bash
git clone https://github.com/JhenkarP/Password-Manager.git
cd Password-Manager
```

### 2️⃣ Backend Setup

Use a local Docker installation with the Compose plugin. Keep this prototype on
a trusted development machine and use test credentials only. For an existing
database, read the upgrade section below **before** starting the new backend.

1. Copy `.env.example` to `.env` (it is ignored by Git) and fill in each value.
   Generate every secret in PowerShell with:

   ```powershell
   $b = New-Object byte[] 32
   $r = [System.Security.Cryptography.RandomNumberGenerator]::Create()
   try { $r.GetBytes($b) } finally { $r.Dispose() }
   [Convert]::ToBase64String($b)
   ```

   Use separate values for `POSTGRES_PASSWORD`, `VAULT_ENCRYPTION_KEY`, and
   `JWT_SECRET`. Choose your own `ADMIN_USERNAME` and an `ADMIN_PASSWORD` of at
   least 12 characters.
2. Start the stack:

   ```bash
   docker compose up --build -d
   docker compose ps
   ```
3. Open **https://localhost**. The first time, your browser warns about the
   certificate because it comes from a local certificate authority that Caddy
   creates for you. Either accept the warning for this test site, or trust that
   authority once (Windows PowerShell, from the project folder):

   ```powershell
   docker compose cp web:/data/caddy/pki/authorities/local/root.crt caddy-root.crt
   certutil -addstore -user Root caddy-root.crt
   ```

   Only trust this certificate on your own machine; it is ignored by Git.
4. After the first successful start, **delete `ADMIN_PASSWORD` from `.env`**.
   The administrator already exists, and the password is stored only as a hash.

If ports 80 or 443 are already used on your PC, stop the other program first.
To use a real domain, set `SITE_ADDRESS` to it and point its DNS at your server;
Caddy then obtains a public certificate. For a real domain also enable the HSTS
line in `Frontend/Caddyfile`.

Store the three secrets in a password manager or secret manager, separate from
your database backups. Do not regenerate `VAULT_ENCRYPTION_KEY` for an existing
vault. Changing `JWT_SECRET` signs everyone out, which is the intended way to
revoke all sessions.

#### Forgot the administrator password?

You control the server, so recover from the configuration instead of a built-in
login. In `.env`, set `ADMIN_USERNAME` to the existing admin, `ADMIN_PASSWORD` to a
new password, and `ADMIN_RESET_PASSWORD=true`, then run
`docker compose up -d`. The backend resets that account's password and signs out
its sessions. **Afterwards remove `ADMIN_PASSWORD` and set
`ADMIN_RESET_PASSWORD=false`**, otherwise the reset repeats at every start.
Resetting only works for an existing administrator account, so it can't promote a
regular user. The reset also removes that administrator's passkeys and recovery
codes, so it works even if the passkey device is lost.

#### Lost a passkey device?

Sign in with one of your recovery codes on the sign-in screen, then add a new
passkey and create fresh recovery codes in Settings. If you have no recovery codes
left, an administrator can remove your passkeys from the Admin page (the shield
button), after which you can sign in with your password and set up a new passkey.
Verify the person's identity first: this removes the second step.

#### Forgot a user's password?

Sign in as the administrator, open the Admin page, and use the key button next to
the user to set a new password. The user is signed out everywhere, any lock on
the account is cleared, and their saved vault entries are not affected.

#### Upgrade an existing vault

1. Stop all instances of the old backend before migrating. Make and verify a
   database backup, then test the upgrade on a restored copy first. Past backups
   and database history can still contain plaintext; protect them accordingly.
2. Set and securely back up `VAULT_ENCRYPTION_KEY`. Set `VAULT_MIGRATE_LEGACY=true`
   in `.env` for the first upgrade start, then start the new backend using the
   same Compose project and PostgreSQL volume. Do not delete the volume. Flyway
   encrypts existing passwords once, in a PostgreSQL transaction, before the
   backend serves the vault. Set it back to `false` after the upgrade.
3. Your existing database was created with the old default database password.
   Put that same value in `POSTGRES_PASSWORD` so the backend can connect, then
   change it: run `docker compose exec -it db psql -U admin -d passwordmanagerdb`,
   enter `\password admin`, and update `.env` to the new value.
4. The old default administrator account (`admin`) is no longer accepted: the
   backend refuses to start until you reset it using the recovery steps above.
5. Everyone has to sign in once more: refresh tokens are now stored as hashes,
   so older sessions stop working. The two new lockout columns are added to the
   `users` table automatically.
6. Check that existing entries can still be opened and that the app can save a
   new test entry. If you need to revert to the old backend, first restore the
   pre-upgrade database backup. Do not point the old backend at the migrated DB.

### 3️⃣ Frontend development (optional)

The Docker stack above already serves the built frontend. To work on the frontend
with hot reload, publish the backend and database on localhost with the
development override, then run Vite:

```bash
docker compose -f docker-compose.yml -f docker-compose.dev.yml up --build -d backend db
cd Frontend
npm ci
npm run dev
```
The frontend will start at **`http://localhost:5173`** (Vite default) and proxies
`/api` to the backend on `http://localhost:8080`. Use the development override
only on your own machine: it turns off the secure-cookie requirement.

---

## 🔑 Environment Variables

Docker Compose reads these from `.env` (see `.env.example`). If running Spring
Boot outside Docker, set the same names in your environment, plus
`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and
`SPRING_DATASOURCE_PASSWORD` for your PostgreSQL instance.

| Variable | Purpose |
|---|---|
| `POSTGRES_PASSWORD` | Database password (required). |
| `VAULT_ENCRYPTION_KEY` | 32 random bytes, Base64-encoded; encrypts saved passwords (required). |
| `JWT_SECRET` | Unique signing secret of at least 32 characters (required). |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD` | Creates the administrator on first start. |
| `ADMIN_RESET_PASSWORD` | `true` for one start to reset that administrator's password. |
| `SITE_ADDRESS` | Host name served over HTTPS, without a port. Defaults to `localhost`. Passkeys are tied to it. |
| `WEBAUTHN_RP_ID`, `WEBAUTHN_ORIGINS` | Backend only. The passkey site name and the exact browser origins allowed. Compose sets them from `SITE_ADDRESS`. |
| `COOKIE_SECURE` | Backend only. Defaults to `true`; the development override sets `false`. |
| `CORS_ALLOWED_ORIGINS` | Backend only. Comma-separated browser origins allowed to call the API. |
| `LOGIN_RATE_LIMIT_ATTEMPTS`, `LOGIN_RATE_LIMIT_WINDOW_SECONDS` | Backend only. Attempts allowed per client address in the window. Defaults to 20 per 300 seconds. |

**Frontend (`Frontend/.env`, optional)** — by default the frontend calls the API on
its own address. Set this only to point it at a different server:
```env
VITE_BACKEND_URL=http://localhost:8080
```

---

## 📸 Screenshots
*(You can add screenshots here later)*

---

## 🛡 Security Notes
- Account sign-in passwords are hashed with BCrypt. Vault passwords are
  reversibly encrypted; service names and usernames are not encrypted.
- Server-managed encryption protects against a database-only leak when the key
  is kept separately. It does not protect against a compromised backend or an
  administrator who can view vault passwords through the current admin API.
  Key rotation is not yet supported. If the key is lost, migrated and new
  passwords cannot be recovered from the database alone.
- No default administrator or signing key exists. Secrets come from your `.env`,
  which Git ignores. API responses never include password hashes or refresh
  tokens, and registration ignores client-supplied `id`, `role`, and credentials.
- Sign-in is protected by HTTPS (through the Caddy proxy), a secure, HttpOnly,
  SameSite=Strict refresh cookie, a per-address rate limit, and a 15-minute
  account lock after 5 failed attempts. A locked account answers exactly like a
  wrong password. Refresh tokens are stored as hashes. Changing or resetting a
  password signs the user out everywhere.
- Trade-offs: someone can deliberately lock another person's account by failing
  sign-ins, until the lock expires or an admin resets the password. Rate-limit
  counters are in memory and reset when the backend restarts. Each user has one
  active session, so signing in on a second device signs out the first.
- New passwords must be 12-128 characters, must not contain the username, and
  must be hard to guess. Existing passwords are not rechecked.
- Passkeys use the WebAuthn standard (Yubico's java-webauthn-server): the server stores
  only the public key, and every sign-in challenge is single use. A wrong passkey or
  recovery code counts toward the same account lock as a wrong password, and each
  second-step attempt window allows only 5 tries. Recovery codes are random 80-bit
  values stored as hashes, shown once, and each works once. Adding or removing a
  passkey and creating new recovery codes require your password again.
- Passkey limits: a passkey is only as safe as the device that holds it. Anyone who has
  your password and an open session can still remove a passkey after confirming the
  password. Passkeys are bound to the site name, so changing `SITE_ADDRESS` locks
  everyone out of their passkeys (recovery codes or an admin reset still work). The
  pending second-step state is in memory, so a backend restart makes people sign in again.
- Before production, limit admin access to metadata.
- Earlier commits in this repository's history contain a retired signing key,
  default credentials, and old local database files. Treat anything that ever
  used them as exposed and rotate it; this update does not rewrite history.
- If a previous build was used, treat authentication tokens in old logs as exposed. Invalidate affected sessions and restrict access to or remove those logs according to your retention policy.
- A full record of the hardening work and what remains is in [docs/SECURITY-HARDENING.md](./docs/SECURITY-HARDENING.md).

### Password generator tests

From the `Frontend` directory, run `node --test src/components/credential/generatePassword.test.js`.

---

## 📜 License
MIT License. Free to use and modify.

---
