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

### 1. Start the Java Backend

```powershell
cd smart-notes/backend
javac --release 17 -encoding UTF-8 -cp "lib/mysql-connector-j.jar;lib/gson.jar;src" -d bin src/model/*.java src/util/*.java src/dao/*.java src/service/*.java src/handler/*.java src/Main.java
$env:DB_PASSWORD="your_mysql_password"
java -cp "bin;lib/mysql-connector-j.jar;lib/gson.jar" Main
```

### 2. Start the React Dev Server

In another terminal:

```powershell
cd smart-notes/frontend
npm install
npm run dev
```

Open `http://localhost:5173/`. Vite proxies `/api/*` directly to `http://localhost:8080`, or you can build the frontend (`npm run build`) and access the combined app directly at `http://localhost:8080/`.

---

## Deploying to Render (Single Docker Service)

The root `Dockerfile` builds `smart-notes/frontend` (`npm run build`), compiles `smart-notes/backend` (JDK 17), and serves both the React app and `/api/*` endpoints from one container on `$PORT`.

1. Connect this repository to a **Render Web Service** (Environment: **Docker**).
2. Add your database environment variables (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `COOKIE_SECURE=true`, `RENDER=true`).
3. For persistent attachments on Render, either:
   * Configure an S3-compatible bucket (`ATTACHMENT_STORAGE_PROVIDER=s3` + `ATTACHMENT_S3_*` vars), **or**
   * Attach a Render Persistent Disk and set `ATTACHMENT_STORAGE_PROVIDER=local` and `ATTACHMENT_STORAGE_DIR=/var/data/attachments`.
4. Optionally set `AI_SUMMARY_API_KEY` (and `AI_SUMMARY_API_URL` / `AI_SUMMARY_MODEL`) to enable note summaries.
