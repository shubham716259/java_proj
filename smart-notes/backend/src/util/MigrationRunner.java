package util;

import java.sql.*;
import java.util.HashSet;
import java.util.Set;

/**
 * Idempotent, non-destructive database migration runner.
 * Never drops tables or deletes user records. Preserves legacy accounts and notes,
 * and logs explicit guidance if unowned legacy rows need account assignment.
 */
public class MigrationRunner {

    public static void runMigrations() {
        String autoMigrate = System.getenv("AUTO_MIGRATE");
        if ("false".equalsIgnoreCase(autoMigrate)) {
            System.out.println("AUTO_MIGRATE=false; skipping automatic schema check.");
            return;
        }

        try (Connection conn = DBConnection.getConnection()) {
            ensureMigrationsTable(conn);
            applyV1Baseline(conn);
            applyV2AuthAndOwnership(conn);
            applyV3AttachmentsRichTextSync(conn);
            checkLegacyUnownedRows(conn);
        } catch (SQLException e) {
            System.err.println("Warning: Schema migration check failed: " + e.getMessage());
        }
    }

    private static void ensureMigrationsTable(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS schema_migrations (" +
                "  version VARCHAR(64) PRIMARY KEY," +
                "  description VARCHAR(255) NOT NULL," +
                "  applied_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci"
            );
        }
    }

    private static void recordMigration(Connection conn, String version, String description) throws SQLException {
        String sql = "INSERT IGNORE INTO schema_migrations (version, description) VALUES (?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, version);
            ps.setString(2, description);
            ps.executeUpdate();
        }
    }

    private static void applyV1Baseline(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS users (" +
                "  id INT AUTO_INCREMENT PRIMARY KEY," +
                "  username VARCHAR(50) NOT NULL UNIQUE," +
                "  password_hash VARCHAR(255) NOT NULL," +
                "  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci"
            );
            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS folders (" +
                "  id INT AUTO_INCREMENT PRIMARY KEY," +
                "  name VARCHAR(100) NOT NULL," +
                "  user_id INT NULL," +
                "  INDEX idx_folders_user (user_id)" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci"
            );
            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS notes (" +
                "  id INT AUTO_INCREMENT PRIMARY KEY," +
                "  title VARCHAR(255) NOT NULL," +
                "  content TEXT," +
                "  folder_id INT NULL," +
                "  user_id INT NULL," +
                "  is_pinned BOOLEAN DEFAULT FALSE," +
                "  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
                "  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP," +
                "  INDEX idx_notes_user (user_id)," +
                "  INDEX idx_notes_folder (folder_id)," +
                "  CONSTRAINT fk_note_folder FOREIGN KEY (folder_id) REFERENCES folders(id) ON DELETE SET NULL" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci"
            );
            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS tags (" +
                "  id INT AUTO_INCREMENT PRIMARY KEY," +
                "  name VARCHAR(50) NOT NULL UNIQUE" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci"
            );
            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS note_tags (" +
                "  note_id INT NOT NULL," +
                "  tag_id INT NOT NULL," +
                "  PRIMARY KEY (note_id, tag_id)," +
                "  CONSTRAINT fk_nt_note FOREIGN KEY (note_id) REFERENCES notes(id) ON DELETE CASCADE," +
                "  CONSTRAINT fk_nt_tag FOREIGN KEY (tag_id) REFERENCES tags(id) ON DELETE CASCADE" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci"
            );
        }
        recordMigration(conn, "V1", "Non-destructive baseline schema");
    }

    private static void applyV2AuthAndOwnership(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("ALTER TABLE users MODIFY COLUMN password_hash VARCHAR(255) NOT NULL");
            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS user_sessions (" +
                "  id BIGINT AUTO_INCREMENT PRIMARY KEY," +
                "  token_hash VARCHAR(64) NOT NULL UNIQUE," +
                "  user_id INT NOT NULL," +
                "  csrf_token VARCHAR(64) NOT NULL," +
                "  expires_at TIMESTAMP NOT NULL," +
                "  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
                "  INDEX idx_sessions_user (user_id)," +
                "  INDEX idx_sessions_expires (expires_at)," +
                "  CONSTRAINT fk_session_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci"
            );
        }

        if (!columnExists(conn, "folders", "user_id")) {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("ALTER TABLE folders ADD COLUMN user_id INT NULL");
                st.executeUpdate("CREATE INDEX idx_folders_user ON folders (user_id)");
            }
        }

        // Migrate legacy global unique index on folders.name to per-user (user_id, name)
        dropSingleColumnUniqueIndexIfPresent(conn, "folders", "name");
        if (!indexExists(conn, "folders", "uq_folder_user")) {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("CREATE UNIQUE INDEX uq_folder_user ON folders (user_id, name)");
            } catch (SQLException ignored) {
                // Skip safely if legacy NULL user_id rows contain duplicate folder names
            }
        }

        if (!columnExists(conn, "notes", "user_id")) {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("ALTER TABLE notes ADD COLUMN user_id INT NULL");
                st.executeUpdate("CREATE INDEX idx_notes_user ON notes (user_id)");
            }
        }

        recordMigration(conn, "V2", "PBKDF2 password column, DB sessions, and user ownership columns");
    }

    private static void applyV3AttachmentsRichTextSync(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate(
                "CREATE TABLE IF NOT EXISTS note_attachments (" +
                "  id INT AUTO_INCREMENT PRIMARY KEY," +
                "  note_id INT NOT NULL," +
                "  user_id INT NOT NULL," +
                "  original_filename VARCHAR(255) NOT NULL," +
                "  storage_key VARCHAR(512) NOT NULL UNIQUE," +
                "  content_type VARCHAR(120) NOT NULL," +
                "  file_size BIGINT NOT NULL," +
                "  storage_provider VARCHAR(32) NOT NULL," +
                "  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
                "  INDEX idx_att_note (note_id)," +
                "  INDEX idx_att_user (user_id)," +
                "  CONSTRAINT fk_att_note FOREIGN KEY (note_id) REFERENCES notes(id) ON DELETE CASCADE," +
                "  CONSTRAINT fk_att_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci"
            );
        }

        addColumnIfMissing(conn, "notes", "content_format", "VARCHAR(20) NOT NULL DEFAULT 'plain'");
        addColumnIfMissing(conn, "notes", "content_html", "MEDIUMTEXT NULL");
        addColumnIfMissing(conn, "notes", "ai_summary", "TEXT NULL");
        addColumnIfMissing(conn, "notes", "ai_summary_updated_at", "TIMESTAMP NULL");
        addColumnIfMissing(conn, "notes", "version", "INT NOT NULL DEFAULT 1");

        recordMigration(conn, "V3", "Note attachments, rich text content, AI summaries, and sync version");
    }

    private static void checkLegacyUnownedRows(Connection conn) {
        try (Statement st = conn.createStatement()) {
            long unownedNotes = 0;
            long unownedFolders = 0;
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM notes WHERE user_id IS NULL")) {
                if (rs.next()) unownedNotes = rs.getLong(1);
            }
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM folders WHERE user_id IS NULL")) {
                if (rs.next()) unownedFolders = rs.getLong(1);
            }
            if (unownedNotes > 0 || unownedFolders > 0) {
                System.out.println("Notice: Found legacy unowned records (" + unownedNotes + " notes, " +
                    unownedFolders + " folders with user_id IS NULL).");
                System.out.println("Assign them manually to a user account as documented in migrations/V2__auth_and_user_ownership.sql.");
            }
        } catch (SQLException ignored) {
        }
    }

    private static void addColumnIfMissing(Connection conn, String table, String column, String definition) throws SQLException {
        if (!columnExists(conn, table, column)) {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            }
        }
    }

    private static boolean columnExists(Connection conn, String table, String column) throws SQLException {
        String sql = "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private static boolean indexExists(Connection conn, String table, String indexName) throws SQLException {
        String sql = "SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, table);
            ps.setString(2, indexName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private static void dropSingleColumnUniqueIndexIfPresent(Connection conn, String table, String colName) {
        String sql = "SELECT INDEX_NAME, COUNT(*) AS col_cnt FROM information_schema.STATISTICS " +
                     "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND NON_UNIQUE = 0 AND INDEX_NAME <> 'PRIMARY' " +
                     "GROUP BY INDEX_NAME";
        Set<String> candidateIndexes = new HashSet<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (rs.getInt("col_cnt") == 1) {
                        candidateIndexes.add(rs.getString("INDEX_NAME"));
                    }
                }
            }
            for (String idx : candidateIndexes) {
                String checkColSql = "SELECT COLUMN_NAME FROM information_schema.STATISTICS " +
                                     "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ?";
                try (PreparedStatement cps = conn.prepareStatement(checkColSql)) {
                    cps.setString(1, table);
                    cps.setString(2, idx);
                    try (ResultSet crs = cps.executeQuery()) {
                        if (crs.next() && colName.equalsIgnoreCase(crs.getString("COLUMN_NAME"))) {
                            try (Statement st = conn.createStatement()) {
                                st.executeUpdate("ALTER TABLE " + table + " DROP INDEX `" + idx + "`");
                            }
                        }
                    }
                }
            }
        } catch (SQLException ignored) {
        }
    }
}
