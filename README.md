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
database, read the migration section below **before** starting the new backend.

In PowerShell, generate a key **once** for a new vault:

```powershell
$keyBytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($keyBytes) } finally { $rng.Dispose() }
$env:VAULT_ENCRYPTION_KEY = [Convert]::ToBase64String($keyBytes)
docker compose up --build -d
docker compose ps
```

Store this key in a password manager or secret manager separate from your database.
Load the same key into `VAULT_ENCRYPTION_KEY` for future starts. Do not regenerate it
for an existing encrypted database or commit it to Git.

#### Upgrade an existing vault

1. Stop all instances of the old backend before migrating. Make and verify a
   database backup, then test the upgrade on a restored copy first. Past backups
   and database history can still contain plaintext; protect them accordingly.
2. Set and securely back up `VAULT_ENCRYPTION_KEY`. Set
   `$env:VAULT_MIGRATE_LEGACY = "true"` for the first upgrade start, then start
   the new backend using the same Compose project and PostgreSQL volume. Do
   not delete the volume. Flyway encrypts existing passwords once, in a
   PostgreSQL transaction, before the backend serves the vault. Remove
   `VAULT_MIGRATE_LEGACY` from your environment after the upgrade.
3. Check that existing entries can still be opened and that the app can save a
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

Docker Compose configures PostgreSQL for local development. If running Spring Boot
outside Docker, set `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and
`SPRING_DATASOURCE_PASSWORD` for your PostgreSQL instance. The backend requires
`VAULT_ENCRYPTION_KEY`: exactly 32 random bytes encoded as Base64.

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
- Development defaults include a seeded administrator and database credentials.
  Do not expose this configuration to an untrusted network. Before production,
  remove those defaults, limit admin access to metadata, and require HTTPS.
- If a previous build was used, treat authentication tokens in old logs as exposed. Invalidate affected sessions and restrict access to or remove those logs according to your retention policy.

### Password generator tests

From the `Frontend` directory, run `node --test src/components/credential/generatePassword.test.js`.

---

## 📜 License
MIT License. Free to use and modify.

---
