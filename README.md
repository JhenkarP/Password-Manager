# 🔐 Password Manager

A full-stack password manager prototype built with **Spring Boot** and **React**.
**Use test credentials only.** Vault passwords are encrypted at rest, but the
default administrator and deployment settings are not safe for production.

---

## 📌 Features
- **Accounts**: Registration, JWT-based sign-in and token refresh, sign-out, and username/password changes.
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
3. After the first successful start, **delete `ADMIN_PASSWORD` from `.env`**.
   The administrator already exists, and the password is stored only as a hash.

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
regular user.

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
5. Check that existing entries can still be opened and that the app can save a
   new test entry. If you need to revert to the old backend, first restore the
   pre-upgrade database backup. Do not point the old backend at the migrated DB.

The backend will start at **`http://localhost:8080`**.

### 3️⃣ Frontend Setup
```bash
cd Frontend
npm ci
npm run dev
```
The frontend will start at **`http://localhost:5173`** (Vite default).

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

**Frontend (`Frontend/.env`, optional)**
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
- Before production, limit admin access to metadata, require HTTPS, and add
  login rate limiting and MFA.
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
