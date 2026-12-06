package dao;

import model.Attachment;
import model.Folder;
import model.Note;
import model.Tag;
import util.DBConnection;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Data Access Object for Note entity.
 * All operations are scoped to the authenticated userId and use transactions
 * for multi-table writes (note + note_tags) plus optimistic version checks.
 */
public class NoteDAO {

    public enum UpdateStatus {
        UPDATED,
        NOT_FOUND,
        CONFLICT,
        ERROR
    }

    public static class UpdateResult {
        private final UpdateStatus status;
        private final Note note;

        public UpdateResult(UpdateStatus status, Note note) {
            this.status = status;
            this.note = note;
        }

        public UpdateStatus getStatus() {
            return status;
        }

        public Note getNote() {
            return note;
        }
    }

    private final TagDAO tagDAO = new TagDAO();
    private final AttachmentDAO attachmentDAO = new AttachmentDAO();

    private static final String SELECT_BASE =
            "SELECT n.id, n.user_id, n.title, n.content, n.content_format, n.content_html, " +
            "n.folder_id, n.is_pinned, n.ai_summary, n.ai_summary_updated_at, n.version, " +
            "n.created_at, n.updated_at, f.name AS folder_name " +
            "FROM notes n " +
            "LEFT JOIN folders f ON n.folder_id = f.id AND f.user_id = n.user_id ";

    private Note mapRow(Connection conn, ResultSet rs, int userId) throws SQLException {
        Note note = new Note();
        note.setId(rs.getInt("id"));
        note.setUserId(rs.getInt("user_id"));
        note.setTitle(rs.getString("title"));
        note.setContent(rs.getString("content"));
        note.setContentFormat(rs.getString("content_format"));
        note.setContentHtml(rs.getString("content_html"));
        note.setPinned(rs.getBoolean("is_pinned"));
        note.setAiSummary(rs.getString("ai_summary"));
        note.setAiSummaryUpdatedAt(rs.getTimestamp("ai_summary_updated_at"));
        note.setVersion(rs.getInt("version"));
        note.setCreatedAt(rs.getTimestamp("created_at"));
        note.setUpdatedAt(rs.getTimestamp("updated_at"));

        int folderId = rs.getInt("folder_id");
        if (!rs.wasNull() && rs.getString("folder_name") != null) {
            note.setFolder(new Folder(folderId, rs.getString("folder_name"), userId));
        } else {
            note.setFolder(null);
        }

        Set<Tag> tags = tagDAO.getTagsForNote(conn, note.getId());
        note.setTags(tags);

        List<Attachment> attachments = attachmentDAO.getAttachmentsForNote(conn, note.getId(), userId);
        note.setAttachments(attachments);

        return note;
    }

    public List<Note> getAllNotes(int userId) {
        List<Note> list = new ArrayList<>();
        String sql = SELECT_BASE + "WHERE n.user_id = ? ORDER BY n.is_pinned DESC, n.updated_at DESC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(conn, rs, userId));
                }
            }
        } catch (SQLException e) {
            System.err.println("NoteDAO.getAllNotes: " + e.getMessage());
        }
        return list;
    }

    public Note getNoteById(int id, int userId) {
        String sql = SELECT_BASE + "WHERE n.id = ? AND n.user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(conn, rs, userId);
                }
            }
        } catch (SQLException e) {
            System.err.println("NoteDAO.getNoteById: " + e.getMessage());
        }
        return null;
    }

    public List<Note> getRecentNotes(int userId, int limit) {
        List<Note> list = new ArrayList<>();
        String sql = SELECT_BASE + "WHERE n.user_id = ? ORDER BY n.updated_at DESC LIMIT ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(conn, rs, userId));
                }
            }
        } catch (SQLException e) {
            System.err.println("NoteDAO.getRecentNotes: " + e.getMessage());
        }
        return list;
    }

    public List<Note> getNotesUpdatedSince(int userId, Timestamp since) {
        if (since == null) {
            return getAllNotes(userId);
        }
        List<Note> list = new ArrayList<>();
        String sql = SELECT_BASE + "WHERE n.user_id = ? AND n.updated_at >= ? ORDER BY n.updated_at DESC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.setTimestamp(2, since);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(conn, rs, userId));
                }
            }
        } catch (SQLException e) {
            System.err.println("NoteDAO.getNotesUpdatedSince: " + e.getMessage());
        }
        return list;
    }

    public Note createNote(Note note, int userId) {
        String sql = "INSERT INTO notes (title, content, content_format, content_html, folder_id, user_id, is_pinned, version) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?, 1)";
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, note.getTitle());
                    ps.setString(2, note.getContent());
                    ps.setString(3, note.getContentFormat());
                    if (note.getContentHtml() != null) {
                        ps.setString(4, note.getContentHtml());
                    } else {
                        ps.setNull(4, Types.LONGVARCHAR);
                    }
                    if (note.getFolder() != null && note.getFolder().getId() > 0) {
                        ps.setInt(5, note.getFolder().getId());
                    } else {
                        ps.setNull(5, Types.INTEGER);
                    }
                    ps.setInt(6, userId);
                    ps.setBoolean(7, note.isPinned());
                    ps.executeUpdate();

                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        if (rs.next()) {
                            note.setId(rs.getInt(1));
                        }
                    }
                }

                if (note.getTags() != null) {
                    tagDAO.syncNoteTags(conn, note.getId(), note.getTags());
                }

                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
            return getNoteById(note.getId(), userId);
        } catch (SQLException e) {
            System.err.println("NoteDAO.createNote: " + e.getMessage());
            return null;
        }
    }

    public UpdateResult updateNoteWithVersion(Note note, int userId, Integer expectedVersion) {
        String sqlWithVersion =
                "UPDATE notes SET title = ?, content = ?, content_format = ?, content_html = ?, " +
                "folder_id = ?, is_pinned = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP " +
                "WHERE id = ? AND user_id = ? AND version = ?";
        String sqlUnchecked =
                "UPDATE notes SET title = ?, content = ?, content_format = ?, content_html = ?, " +
                "folder_id = ?, is_pinned = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP " +
                "WHERE id = ? AND user_id = ?";

        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String sql = (expectedVersion != null) ? sqlWithVersion : sqlUnchecked;
                int affected;
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, note.getTitle());
                    ps.setString(2, note.getContent());
                    ps.setString(3, note.getContentFormat());
                    if (note.getContentHtml() != null) {
                        ps.setString(4, note.getContentHtml());
                    } else {
                        ps.setNull(4, Types.LONGVARCHAR);
                    }
                    if (note.getFolder() != null && note.getFolder().getId() > 0) {
                        ps.setInt(5, note.getFolder().getId());
                    } else {
                        ps.setNull(5, Types.INTEGER);
                    }
                    ps.setBoolean(6, note.isPinned());
                    ps.setInt(7, note.getId());
                    ps.setInt(8, userId);
                    if (expectedVersion != null) {
                        ps.setInt(9, expectedVersion);
                    }
                    affected = ps.executeUpdate();
                }

                if (affected == 0) {
                    conn.rollback();
                    Note latest = getNoteById(note.getId(), userId);
                    if (latest == null) {
                        return new UpdateResult(UpdateStatus.NOT_FOUND, null);
                    }
                    return new UpdateResult(UpdateStatus.CONFLICT, latest);
                }

                tagDAO.syncNoteTags(conn, note.getId(), note.getTags());
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }

            return new UpdateResult(UpdateStatus.UPDATED, getNoteById(note.getId(), userId));
        } catch (SQLException e) {
            System.err.println("NoteDAO.updateNoteWithVersion: " + e.getMessage());
            return new UpdateResult(UpdateStatus.ERROR, null);
        }
    }

    public boolean saveAiSummary(int noteId, int userId, String summary) {
        String sql = "UPDATE notes SET ai_summary = ?, ai_summary_updated_at = CURRENT_TIMESTAMP, version = version + 1 " +
                     "WHERE id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, summary);
            ps.setInt(2, noteId);
            ps.setInt(3, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("NoteDAO.saveAiSummary: " + e.getMessage());
            return false;
        }
    }

    public boolean deleteNote(int id, int userId) {
        String sql = "DELETE FROM notes WHERE id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("NoteDAO.deleteNote: " + e.getMessage());
            return false;
        }
    }

    public UpdateResult togglePin(int id, int userId, Integer expectedVersion) {
        String sqlVersioned = "UPDATE notes SET is_pinned = NOT is_pinned, version = version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND version = ?";
        String sqlUnchecked = "UPDATE notes SET is_pinned = NOT is_pinned, version = version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ?";

        String sql = (expectedVersion != null) ? sqlVersioned : sqlUnchecked;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            ps.setInt(2, userId);
            if (expectedVersion != null) {
                ps.setInt(3, expectedVersion);
            }
            int affected = ps.executeUpdate();
            Note latest = getNoteById(id, userId);
            if (affected == 0) {
                if (latest == null) return new UpdateResult(UpdateStatus.NOT_FOUND, null);
                return new UpdateResult(UpdateStatus.CONFLICT, latest);
            }
            return new UpdateResult(UpdateStatus.UPDATED, latest);
        } catch (SQLException e) {
            System.err.println("NoteDAO.togglePin: " + e.getMessage());
            return new UpdateResult(UpdateStatus.ERROR, null);
        }
    }
}
