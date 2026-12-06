package dao;

import model.Folder;
import util.DBConnection;

import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Data Access Object for user-scoped Folder entity.
 */
public class FolderDAO {

    public List<Folder> getAllFolders(int userId) {
        List<Folder> list = new ArrayList<>();
        String sql = "SELECT id, name, user_id FROM folders WHERE user_id = ? ORDER BY name ASC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Folder(rs.getInt("id"), rs.getString("name"), rs.getInt("user_id")));
                }
            }
        } catch (SQLException e) {
            System.err.println("FolderDAO.getAllFolders: " + e.getMessage());
        }
        return list;
    }

    public Folder getFolderById(int id, int userId) {
        String sql = "SELECT id, name, user_id FROM folders WHERE id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new Folder(rs.getInt("id"), rs.getString("name"), rs.getInt("user_id"));
                }
            }
        } catch (SQLException e) {
            System.err.println("FolderDAO.getFolderById: " + e.getMessage());
        }
        return null;
    }

    public Folder createFolder(String name, int userId) {
        if (name == null || name.trim().isEmpty()) return null;
        String cleanName = name.trim();
        if (folderNameExists(cleanName, userId, -1)) {
            return null;
        }
        String sql = "INSERT INTO folders (name, user_id) VALUES (?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, cleanName);
            ps.setInt(2, userId);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return new Folder(rs.getInt(1), cleanName, userId);
                }
            }
        } catch (SQLException e) {
            System.err.println("FolderDAO.createFolder: " + e.getMessage());
        }
        return null;
    }

    public boolean updateFolder(int id, String name, int userId) {
        if (name == null || name.trim().isEmpty()) return false;
        String cleanName = name.trim();
        if (folderNameExists(cleanName, userId, id)) {
            return false;
        }
        String sql = "UPDATE folders SET name = ? WHERE id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, cleanName);
            ps.setInt(2, id);
            ps.setInt(3, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("FolderDAO.updateFolder: " + e.getMessage());
            return false;
        }
    }

    public boolean deleteFolder(int id, int userId) {
        String sql = "DELETE FROM folders WHERE id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("FolderDAO.deleteFolder: " + e.getMessage());
            return false;
        }
    }

    public Map<Integer, Integer> getFolderNoteCounts(int userId) {
        Map<Integer, Integer> counts = new HashMap<>();
        String sql = "SELECT folder_id, COUNT(*) AS count FROM notes WHERE user_id = ? AND folder_id IS NOT NULL GROUP BY folder_id";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    counts.put(rs.getInt("folder_id"), rs.getInt("count"));
                }
            }
        } catch (SQLException e) {
            System.err.println("FolderDAO.getFolderNoteCounts: " + e.getMessage());
        }
        return counts;
    }

    private boolean folderNameExists(String name, int userId, int excludeId) {
        String sql = "SELECT id FROM folders WHERE user_id = ? AND LOWER(name) = LOWER(?) AND id <> ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            ps.setString(2, name);
            ps.setInt(3, excludeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            return false;
        }
    }
}
