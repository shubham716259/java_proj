-- V2: Salted password support, persistent database sessions, and per-user ownership
-- Non-destructive migration: preserves existing users, folders, and notes.
--
-- IMPORTANT MANUAL STEP FOR LEGACY SINGLE-USER DATABASES:
-- If you previously used smart-notes/backend/schema.sql without user accounts,
-- existing rows in `folders` and `notes` will have `user_id IS NULL`.
-- After creating your target user account (for example via Signup), assign
-- legacy records before enforcing NOT NULL:
--
--   SELECT id, username FROM users;
--   UPDATE folders SET user_id = <YOUR_USER_ID> WHERE user_id IS NULL;
--   UPDATE notes   SET user_id = <YOUR_USER_ID> WHERE user_id IS NULL;
--
-- Application queries always filter by `WHERE user_id = ?`, so unassigned rows
-- remain safely hidden and untouched until assigned.

CREATE TABLE IF NOT EXISTS schema_migrations (
    version VARCHAR(64) PRIMARY KEY,
    description VARCHAR(255) NOT NULL,
    applied_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Widen password_hash to hold PBKDF2-HMAC-SHA256 salted hashes (120k iterations)
ALTER TABLE users MODIFY COLUMN password_hash VARCHAR(255) NOT NULL;

CREATE TABLE IF NOT EXISTS user_sessions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    user_id INT NOT NULL,
    csrf_token VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_sessions_user (user_id),
    INDEX idx_sessions_expires (expires_at),
    CONSTRAINT fk_session_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Ensure user_id exists on folders & notes (executed conditionally by MigrationRunner)
-- ALTER TABLE folders ADD COLUMN user_id INT NULL;
-- ALTER TABLE notes ADD COLUMN user_id INT NULL;
-- CREATE UNIQUE INDEX uq_folder_user ON folders (user_id, name);
