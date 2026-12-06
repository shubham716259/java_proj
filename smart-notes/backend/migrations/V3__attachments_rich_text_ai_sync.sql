-- V3: File attachments, rich text content, AI summaries, and optimistic sync version
-- Non-destructive additive migration.

CREATE TABLE IF NOT EXISTS note_attachments (
    id INT AUTO_INCREMENT PRIMARY KEY,
    note_id INT NOT NULL,
    user_id INT NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    storage_key VARCHAR(512) NOT NULL UNIQUE,
    content_type VARCHAR(120) NOT NULL,
    file_size BIGINT NOT NULL,
    storage_provider VARCHAR(32) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_att_note (note_id),
    INDEX idx_att_user (user_id),
    CONSTRAINT fk_att_note FOREIGN KEY (note_id)
        REFERENCES notes(id) ON DELETE CASCADE,
    CONSTRAINT fk_att_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Added conditionally by MigrationRunner if absent on `notes`:
-- ALTER TABLE notes ADD COLUMN content_format VARCHAR(20) NOT NULL DEFAULT 'plain';
-- ALTER TABLE notes ADD COLUMN content_html MEDIUMTEXT NULL;
-- ALTER TABLE notes ADD COLUMN ai_summary TEXT NULL;
-- ALTER TABLE notes ADD COLUMN ai_summary_updated_at TIMESTAMP NULL;
-- ALTER TABLE notes ADD COLUMN version INT NOT NULL DEFAULT 1;
