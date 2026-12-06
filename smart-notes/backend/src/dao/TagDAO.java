package dao;

import model.Tag;
import util.DBConnection;

import java.sql.*;
import java.util.*;

/**
 * Data Access Object for Tag entity and note_tags junction table.
 * All user queries strictly scope tags to notes owned by that user.
 */
public class TagDAO {

    public List<Tag> getAllTagsForUser(int userId) {
        List<Tag> list = new ArrayList<>();
        String sql = "SELECT DISTINCT t.id, t.name FROM tags t " +
                     "JOIN note_tags nt ON t.id = nt.tag_id " +
                     "JOIN notes n ON nt.note_id = n.id " +
                     "WHERE n.user_id = ? ORDER BY t.name ASC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Tag(rs.getInt("id"), rs.getString("name")));
                }
            }
        } catch (SQLException e) {
            System.err.println("TagDAO.getAllTagsForUser: " + e.getMessage());
        }
        return list;
    }

    public Map<Integer, Integer> getTagCountsForUser(int userId) {
        Map<Integer, Integer> counts = new HashMap<>();
        String sql = "SELECT nt.tag_id, COUNT(*) AS count FROM note_tags nt " +
                     "JOIN notes n ON nt.note_id = n.id " +
                     "WHERE n.user_id = ? GROUP BY nt.tag_id";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    counts.put(rs.getInt("tag_id"), rs.getInt("count"));
                }
            }
        } catch (SQLException e) {
            System.err.println("TagDAO.getTagCountsForUser: " + e.getMessage());
        }
        return counts;
    }

    public Tag findOrCreateTag(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) return null;
        String name = rawName.trim().toLowerCase(Locale.ROOT);
        if (name.length() > 50) {
            name = name.substring(0, 50);
        }

        Tag existing = findByName(name);
        if (existing != null) return existing;

        String insertSql = "INSERT INTO tags (name) VALUES (?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, name);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return new Tag(rs.getInt(1), name);
                }
            }
        } catch (SQLException e) {
            return findByName(name);
        }
        return null;
    }

    private Tag findByName(String name) {
        String sql = "SELECT id, name FROM tags WHERE LOWER(name) = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, name.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new Tag(rs.getInt("id"), rs.getString("name"));
                }
            }
        } catch (SQLException ignored) {
        }
        return null;
    }

    public Set<Tag> getTagsForNote(int noteId) {
        try (Connection conn = DBConnection.getConnection()) {
            return getTagsForNote(conn, noteId);
        } catch (SQLException e) {
            System.err.println("TagDAO.getTagsForNote: " + e.getMessage());
            return new HashSet<>();
        }
    }

    public Set<Tag> getTagsForNote(Connection conn, int noteId) throws SQLException {
        Set<Tag> tags = new HashSet<>();
        String sql = "SELECT t.id, t.name FROM tags t " +
                     "JOIN note_tags nt ON t.id = nt.tag_id " +
                     "WHERE nt.note_id = ? ORDER BY t.name ASC";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, noteId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tags.add(new Tag(rs.getInt("id"), rs.getString("name")));
                }
            }
        }
        return tags;
    }

    /**
     * Synchronizes tags for a note inside the caller's database transaction.
     */
    public void syncNoteTags(Connection conn, int noteId, Set<Tag> tags) throws SQLException {
        String deleteSql = "DELETE FROM note_tags WHERE note_id = ?";
        String insertSql = "INSERT IGNORE INTO note_tags (note_id, tag_id) VALUES (?, ?)";

        try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
            del.setInt(1, noteId);
            del.executeUpdate();
        }

        if (tags != null && !tags.isEmpty()) {
            try (PreparedStatement ins = conn.prepareStatement(insertSql)) {
                for (Tag t : tags) {
                    ins.setInt(1, noteId);
                    ins.setInt(2, t.getId());
                    ins.addBatch();
                }
                ins.executeBatch();
            }
        }
    }
}
