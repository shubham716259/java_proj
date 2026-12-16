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

## API Reference

The local API base URL is `http://localhost:8080/api`. In Vite development mode, use the same paths relative to the frontend origin (for example, `/api/notes`); Vite proxies them to the Java server.

### Authentication and response conventions

`/api/health` and `/api/capabilities` are public. Signup and login are public; `/api/auth/me` and the notes, folders, tags, sync, and attachment endpoints require an authenticated user. Signup and login set an HTTP-only `sn_session` cookie and include a `csrfToken` in the JSON response. Cookie-authenticated `POST`, `PUT`, `PATCH`, and `DELETE` requests must send that value in the `X-CSRF-Token` header. The frontend API client includes credentials and handles this token. The backend also accepts bearer authentication; signup or login with `"clientType": "mobile"` additionally returns a bearer `token`.

Unless noted otherwise, request and response bodies use JSON. Errors have this shape:

```json
{
  "error": "Explanation of the error",
  "status": 400
}
```

Version conflicts also include `"code": "VERSION_CONFLICT"` and a `"latestNote"` object. Timestamps in JSON are ISO-8601 UTC strings. CORS preflight `OPTIONS` requests are handled automatically and return `204`.

### Health and sync

| Method and path | Purpose and response |
|---|---|
| `GET /api/health` | Public capability/status response; it does not check database connectivity. |
| `GET /api/capabilities` | Public capability summary; same response as `/api/health`. |
| `GET /api/sync?since=<timestamp>` | Authenticated workspace sync. `since` may be an ISO-8601 timestamp or epoch milliseconds; omit it for a full sync. |

Both health paths return a JSON object like:

```json
{
  "status": "ok",
  "aiSummaryEnabled": false,
  "attachmentStorageEnabled": true,
  "attachmentProvider": "local",
  "maxAttachmentBytes": 10485760
}
```

The capability booleans and attachment provider vary with the running configuration.

The sync response contains the changed notes, all of the user's folders and tags, the server timestamp, and whether the request was incremental:

```json
{
  "serverTime": "2026-01-15T12:00:00Z",
  "notes": [],
  "folders": [],
  "tags": [],
  "incremental": true
}
```

### Authentication

| Method and path | Request | Purpose and response |
|---|---|---|
| `GET /api/auth/me` | Session cookie or bearer token | Return the current user and CSRF token. |
| `POST /api/auth/signup` | `{"username":"<username>","password":"<password>","confirmPassword":"<password>"}` | Create an account and start a session (`201`). `confirmPassword` is optional and defaults to `password`. |
| `POST /api/auth/login` | `{"username":"<username>","password":"<password>"}` | Start a session (`200`). |
| `POST /api/auth/logout` | Authenticated cookie session requires `X-CSRF-Token` | End the current session and clear the session cookie. |

Signup and login return the same JSON shape (and set `sn_session` as a response cookie):

```json
{
  "user": {
    "id": 7,
    "username": "<username>",
    "createdAt": "2026-01-15T12:00:00Z"
  },
  "csrfToken": "<csrf-token>"
}
```

Logout returns `{"success":true}`. With `"clientType":"mobile"` in the signup or login body, the response also contains `"token":"<bearer-token>"`.

### Notes

| Method and path | Purpose and request/response |
|---|---|
| `GET /api/notes?q=&folderId=&tag=&sort=&order=` | List and filter the current user's notes. `folderId` and `tag` are IDs; `sort` accepts `date` (default) or `title`; `order` accepts `asc` or `desc` (default). Returns `{"notes":[...],"total":1}` and adds `relatedSearches` when `q` is non-empty. |
| `GET /api/notes/recent` | Return up to 10 recently updated notes as an array. |
| `GET /api/notes/{id}` | Return `{"note":...,"keywords":[...],"relatedNotes":[...],"relatedMatches":[...]}`. |
| `POST /api/notes` | Create a note (`201`). Body accepts `title` (required), `content`, `contentFormat` (`plain` by default or `html`), `contentHtml`, `folderId`, `tags` (array of names or delimited string), and `isPinned`. Returns the created note. |
| `PUT /api/notes/{id}` | Update a note. Accepts the same note fields; omitted fields retain their current values. Include `expectedVersion` (or `version`) to detect concurrent edits. Returns the updated note or `409` with the latest note on conflict. |
| `DELETE /api/notes/{id}` | Delete a note. Returns `{"success":true,"message":"Note deleted successfully."}`. |
| `PATCH /api/notes/{id}/pin` | Toggle the pinned state. An optional `{"expectedVersion":1}` body enables conflict detection. Returns the updated note or `409` on conflict. `POST` is also accepted by the handler. |
| `POST /api/notes/{id}/summarize` | Request an AI summary. Returns `{"summary":"...","provider":"...","note":{...}}`; returns `503` if summary service is not configured and `502` if the provider request fails. |

Note objects use fields like the following; null fields are included in JSON:

```json
{
  "id": 42,
  "title": "Example note",
  "content": "A short note.",
  "contentFormat": "plain",
  "contentHtml": null,
  "folder": {"id": 3, "name": "Research"},
  "tags": [{"id": 2, "name": "java"}],
  "attachments": [],
  "aiSummary": null,
  "aiSummaryUpdatedAt": null,
  "isPinned": false,
  "version": 1,
  "createdAt": "2026-01-15T12:00:00Z",
  "updatedAt": "2026-01-15T12:00:00Z"
}
```

For example, a create request can be:

```json
{
  "title": "Example note",
  "content": "A short note.",
  "contentFormat": "plain",
  "folderId": 3,
  "tags": ["java", "study"],
  "isPinned": false
}
```

### Folders and tags

| Method and path | Purpose and request/response |
|---|---|
| `GET /api/folders` | List the current user's folders with note counts: `[{"id":3,"name":"Research","noteCount":2}]`. |
| `GET /api/folders/{id}` | Return one folder as `{"id":3,"name":"Research"}`. |
| `POST /api/folders` | Create a folder from `{"name":"Research"}`; returns the folder (`201`). |
| `PUT /api/folders/{id}` | Rename a folder using `{"name":"New name"}`; returns the updated folder. |
| `DELETE /api/folders/{id}` | Delete a folder. Returns `{"success":true,"message":"Folder deleted. Notes have been moved to unfiled."}`. |
| `GET /api/tags` | List the current user's tags with usage counts: `[{"id":2,"name":"java","count":4}]`. |

### Attachments

| Method and path | Purpose and request/response |
|---|---|
| `GET /api/notes/{id}/attachments` | List attachment metadata for a note as an array. |
| `POST /api/notes/{id}/attachments` | Upload one file part as `multipart/form-data` (the frontend names the part `file`); returns attachment metadata (`201`). |
| `GET /api/attachments/{id}` | Download the attachment bytes. `?inline=1` requests inline display for supported images; other downloads use attachment disposition. |
| `DELETE /api/attachments/{id}` | Delete attachment metadata and attempt stored-file cleanup. Returns `{"success":true,"message":"Attachment deleted."}` when the record is deleted. |

Attachment metadata includes `id`, `noteId`, `originalFilename`, `contentType`, `fileSize`, `storageProvider`, and `createdAt`. The download response is binary, not JSON.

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

---

## Contributors

Thanks to everyone who has contributed to this project! See [CONTRIBUTORS.md](CONTRIBUTORS.md).

The contributor list below is generated automatically from the
repository's GitHub contribution history.

[![Contributors](https://contrib.rocks/image?repo=OWNER/REPOSITORY)](https://github.com/OWNER/REPOSITORY/graphs/contributors)

### Core Contributors

-   [shubham716259](https://github.com/shubham716259)
-   [shivamsingla115](https://github.com/shivamsingla115)
-   [Dhawal0809](https://github.com/Dhawal0809)

> The contributor image updates automatically as GitHub recognizes new
> contributions. Replace `OWNER/REPOSITORY` in the image and link above
> with your GitHub repository's owner and repository name.

## Acknowledgements

Thank you to all contributors for their time, effort, and support in
improving this project.
