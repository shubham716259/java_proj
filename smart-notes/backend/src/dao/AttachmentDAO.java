package dao;

import model.Attachment;
import util.DBConnection;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Data Access Object for note file attachment metadata.
 * Enforces ownership checks via user_id and note ownership join.
 */
public class AttachmentDAO {

    public Attachment createAttachment(Attachment att) {
        String sql = "INSERT INTO note_attachments " +
                     "(note_id, user_id, original_filename, storage_key, content_type, file_size, storage_provider) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setInt(1, att.getNoteId());
            ps.setInt(2, att.getUserId());
            ps.setString(3, att.getOriginalFilename());
            ps.setString(4, att.getStorageKey());
            ps.setString(5, att.getContentType());
            ps.setLong(6, att.getFileSize());
            ps.setString(7, att.getStorageProvider());
            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return getAttachmentById(rs.getInt(1), att.getUserId());
                }
            }
        } catch (SQLException e) {
            System.err.println("AttachmentDAO.createAttachment: " + e.getMessage());
        }
        return null;
    }

    public List<Attachment> getAttachmentsForNote(int noteId, int userId) {
        try (Connection conn = DBConnection.getConnection()) {
            return getAttachmentsForNote(conn, noteId, userId);
        } catch (SQLException e) {
            System.err.println("AttachmentDAO.getAttachmentsForNote: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    public List<Attachment> getAttachmentsForNote(Connection conn, int noteId, int userId) throws SQLException {
        List<Attachment> list = new ArrayList<>();
        String sql = "SELECT a.id, a.note_id, a.user_id, a.original_filename, a.storage_key, " +
                     "a.content_type, a.file_size, a.storage_provider, a.created_at " +
                     "FROM note_attachments a " +
                     "JOIN notes n ON a.note_id = n.id " +
                     "WHERE a.note_id = ? AND a.user_id = ? AND n.user_id = ? " +
                     "ORDER BY a.created_at DESC, a.id DESC";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, noteId);
            ps.setInt(2, userId);
            ps.setInt(3, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public Attachment getAttachmentById(int id, int userId) {
        String sql = "SELECT a.id, a.note_id, a.user_id, a.original_filename, a.storage_key, " +
                     "a.content_type, a.file_size, a.storage_provider, a.created_at " +
                     "FROM note_attachments a " +
                     "JOIN notes n ON a.note_id = n.id " +
                     "WHERE a.id = ? AND a.user_id = ? AND n.user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            ps.setInt(2, userId);
            ps.setInt(3, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        } catch (SQLException e) {
            System.err.println("AttachmentDAO.getAttachmentById: " + e.getMessage());
        }
        return null;
    }

    public boolean deleteAttachment(int id, int userId) {
        String sql = "DELETE FROM note_attachments WHERE id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("AttachmentDAO.deleteAttachment: " + e.getMessage());
            return false;
        }
    }

    private Attachment mapRow(ResultSet rs) throws SQLException {
        Attachment att = new Attachment();
        att.setId(rs.getInt("id"));
        att.setNoteId(rs.getInt("note_id"));
        att.setUserId(rs.getInt("user_id"));
        att.setOriginalFilename(rs.getString("original_filename"));
        att.setStorageKey(rs.getString("storage_key"));
        att.setContentType(rs.getString("content_type"));
        att.setFileSize(rs.getLong("file_size"));
        att.setStorageProvider(rs.getString("storage_provider"));
        att.setCreatedAt(rs.getTimestamp("created_at"));
        return att;
    }
}
