# Personal Knowledge Base and Smart Notes

A full-stack personal knowledge management web application built with a **React 18 + Vite** SPA frontend (installable as a PWA) and a **Core Java 17 + JDBC** REST API (`com.sun.net.httpserver.HttpServer`) backed by **MySQL 8 / TiDB Cloud**.

---

## Key Capabilities

* **Secure Multi-User Accounts & Sessions**: Signup, login, and logout backed by salted `PBKDF2WithHmacSHA256` password hashing (with automatic transparent upgrade of legacy SHA-256 hashes on login), persistent `user_sessions` tokens stored hashed in MySQL, `HttpOnly; SameSite=Lax` cookies, CSRF protection (`X-CSRF-Token`), and `Bearer` token support for future mobile clients.
* **Strict Per-User Isolation**: Every note, folder, tag query, attachment download/delete, and AI summary is scoped to the authenticated `user_id`.
* **Rich Text & Plain-Text Notes**: Accessible rich-text editor (`RichTextEditor.jsx`) plus plain-text mode. All HTML content is sanitized server-side using an explicit tag/attribute allowlist (`HtmlSanitizerService`) before persistence.
* **File Attachments**: Attach, preview, download, and delete files on notes with server-side extension, MIME, magic-byte, and file-size validation, UUID storage keys, and pluggable storage (`S3AttachmentStorage` for S3/R2/B2/MinIO or `LocalAttachmentStorage` for local/mounted persistent disks).
* **Context-Aware Suggestions**: Deterministic, explainable keyword extraction and related-note recommendations scoring shared tags, folder context, title tokens, and plain-text body content (excluding the current note).
* **Optional AI Summaries**: User-triggered **Summarize** action behind `SummaryProvider` (`OpenAiCompatibleSummaryProvider`), configured strictly via server environment variables. Gracefully stays usable if no API key is configured.
* **Cross-Device Cloud Sync & Conflict Detection**: Optimistic concurrency `version` tracking detects concurrent edits and presents `409 VERSION_CONFLICT` recovery choices (load server version or overwrite intentionally). Private API data is excluded from public and service-worker caches.
* **Responsive Web & Installable PWA**: Mobile, tablet, and desktop responsive layout with web app manifest and app-shell-only service worker.

---

## Repository Layout

* `smart-notes/frontend/` — Active React 18 + Vite application (`src/`, `public/manifest.webmanifest`, `public/sw.js`)
* `smart-notes/backend/` — Target Core Java 17 REST API (`src/`, `migrations/`, `lib/`)
* `Dockerfile` & `docker-compose.yml` — Single-service production container building both React and Java API
* `.env.example` — Template for all environment variables (keep real secrets out of Git)

---

## How the Application Communicates

The React frontend does not access the database directly. It sends JSON HTTP requests to `/api` endpoints using the shared `fetch` API in `smart-notes/frontend/src/api.js`.

For local development, Vite runs on port `5173` and proxies `/api` requests to the Java server on port `8080`. The Java server is built with `com.sun.net.httpserver` and exposes routes such as `/api/auth`, `/api/notes`, `/api/folders`, `/api/tags`, `/api/attachments`, and `/api/sync`.

In the same-origin production layout, the Java server first serves the built React files and then handles `/api/*` requests through the same HTTP server. Java handlers validate requests and use DAO classes for JDBC database operations. The DAOs read and write MySQL/TiDB through `DBConnection`; database migrations are applied by `MigrationRunner` unless automatic migration is disabled.

The usual request flow is:

```text
React page -> fetch /api endpoint -> Java HttpHandler -> DAO -> JDBC -> MySQL/TiDB
```

Successful and error responses use JSON. The frontend includes HTTP-only session credentials and sends the CSRF token for write requests when one is available.

---

## Database Setup & Non-Destructive Migrations

> **Warning:** Legacy `schema.sql` files contain `DROP TABLE IF EXISTS` statements. Do **not** run them on a database with existing data.

Instead, use the versioned, non-destructive migrations in `smart-notes/backend/migrations/`:

1. `V1__baseline_schema.sql` — Safe `CREATE TABLE IF NOT EXISTS` baseline tables.
2. `V2__auth_and_user_ownership.sql` — Widens `users.password_hash` to `VARCHAR(255)` for PBKDF2, creates `user_sessions`, and adds `user_id` ownership columns.
3. `V3__attachments_rich_text_ai_sync.sql` — Creates `note_attachments` and adds `content_format`, `content_html`, `ai_summary`, `ai_summary_updated_at`, and `version` columns to `notes`.

When `AUTO_MIGRATE=true` (the default), `MigrationRunner` applies missing tables/columns non-destructively at startup and records applied versions in `schema_migrations`.

### Assigning Legacy Single-User Notes to an Account

If you migrated an existing single-user database where `notes.user_id` or `folders.user_id` is `NULL`:
1. Start the app and create/sign into your account in the UI.
2. Find your user ID and assign legacy rows:
   ```sql
   SELECT id, username FROM users;
   UPDATE folders SET user_id = <YOUR_USER_ID> WHERE user_id IS NULL;
   UPDATE notes   SET user_id = <YOUR_USER_ID> WHERE user_id IS NULL;
   ```

---

## Environment Variables

Configure credentials via environment variables (see `.env.example`):

| Variable | Purpose | Default / Example |
| :--- | :--- | :--- |
| `PORT` | HTTP server port | `8080` |
| `DB_URL` | MySQL / TiDB JDBC URL | `jdbc:mysql://127.0.0.1:3306/notes_db?...` |
| `DB_USER` | Database username | `root` |
| `DB_PASSWORD` | Database password | *(required)* |
| `AUTO_MIGRATE` | Run non-destructive migrations on startup | `true` |
| `FRONTEND_DIST_DIR` | Directory containing built React SPA | `/app/frontend-dist` (Docker) / `../frontend/dist` |
| `CORS_ALLOWED_ORIGIN` | Allowed frontend origin(s), comma-separated | `http://localhost:5173` |
| `COOKIE_SECURE` | Set `Secure` attribute on session cookies | `true` in HTTPS production |
| `ATTACHMENT_STORAGE_PROVIDER` | `local`, `s3`, or `disabled` | `local` locally; `s3` or persistent disk in containers |
| `ATTACHMENT_STORAGE_DIR` | Persistent directory when using `local` provider | `./data/attachments` or Render disk mount `/var/data/attachments` |
| `ATTACHMENT_MAX_BYTES` | Max upload size per attachment | `10485760` (10 MB) |
| `ATTACHMENT_S3_ENDPOINT` | S3-compatible endpoint URL (AWS S3 / R2 / MinIO / B2) | *(required for `s3`)* |
| `ATTACHMENT_S3_REGION` | S3 region | `us-east-1` |
| `ATTACHMENT_S3_BUCKET` | S3 bucket name | *(required for `s3`)* |
| `ATTACHMENT_S3_ACCESS_KEY` | S3 access key ID | *(required for `s3`)* |
| `ATTACHMENT_S3_SECRET_KEY` | S3 secret access key | *(required for `s3`)* |
| `AI_SUMMARY_PROVIDER` | `gemini` or `openai` (auto-detected if omitted) | `gemini` |
| `AI_SUMMARY_API_KEY` | API key for Gemini (`GEMINI_API_KEY` also supported) or OpenAI-compatible provider | *(optional; disables AI button error gracefully when unset)* |
| `AI_SUMMARY_API_URL` | Provider endpoint URL | `https://generativelanguage.googleapis.com/v1beta` |
| `AI_SUMMARY_MODEL` | Model name | `gemini-3.5-flash-lite` |
| `VITE_API_BASE_URL` | Optional frontend build-time API origin | Unset/empty uses same-origin `/api` |

---

## Running Locally

### Prerequisites

* Java Development Kit (JDK) 17, with `java` and `javac` available in your terminal
* Node.js and npm
* MySQL 8 running locally (and the MySQL command-line client available as `mysql`)

The standard development setup runs the Java API on port `8080` and the Vite frontend on port `5173`. Run each server in its own terminal. The Vite development server proxies `/api` requests to `http://localhost:8080`.

### 1. Create the local database and configure credentials

From the repository root, create the database if it does not already exist:

```powershell
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS notes_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
```

Create or update a `.env` file in the repository root with your local database settings:

```dotenv
DB_URL=jdbc:mysql://127.0.0.1:3306/notes_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=UTF-8
DB_USER=root
DB_PASSWORD=your_local_mysql_password
AUTO_MIGRATE=true
```

Replace the example password with your local MySQL password (leave it empty if your local account has no password). The root `.env` file is ignored by Git, and `smart-notes/backend/run.bat` loads it when starting the API. Do not commit credentials. On startup, the backend applies its non-destructive database migrations automatically; you do not need to run `schema.sql` for a fresh local setup.

### 2. Build and start the Java backend

In a terminal opened at the repository root, run:

```powershell
cd smart-notes\backend
.\build.bat
.\run.bat
```

The scripts compile the Java sources with the checked-in MySQL and Gson JARs, then start the API at `http://localhost:8080`. Keep this terminal open.

### 3. Install and start the React frontend

Open a second terminal at the repository root and run:

```powershell
cd smart-notes\frontend
npm ci
npm run dev
```

Open the Vite URL shown in the terminal (by default, `http://localhost:5173/`). Leave both servers running while using the app. If the API is running on another host or port, set `VITE_DEV_PROXY_TARGET` before starting Vite; its default is `http://localhost:8080`.

---

## Deploying to Render (Single Docker Service)

The root `Dockerfile` builds `smart-notes/frontend` (`npm run build`), compiles `smart-notes/backend` (JDK 17), and serves both the React app and `/api/*` endpoints from one container on `$PORT`.

1. Connect this repository to a **Render Web Service** (Environment: **Docker**).
2. Add your database environment variables (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `COOKIE_SECURE=true`, `RENDER=true`).
3. For persistent attachments on Render, either:
   * Configure an S3-compatible bucket (`ATTACHMENT_STORAGE_PROVIDER=s3` + `ATTACHMENT_S3_*` vars), **or**
   * Attach a Render Persistent Disk and set `ATTACHMENT_STORAGE_PROVIDER=local` and `ATTACHMENT_STORAGE_DIR=/var/data/attachments`.
4. Optionally set `AI_SUMMARY_API_KEY` (and `AI_SUMMARY_API_URL` / `AI_SUMMARY_MODEL`) to enable note summaries.
