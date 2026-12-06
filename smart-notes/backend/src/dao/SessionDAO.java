package dao;

import model.UserSession;
import util.DBConnection;

import java.sql.*;

/**
 * Data Access Object for persistent database-backed user sessions.
 * Stores SHA-256 hash of session tokens so database compromise does not leak raw tokens.
 */
public class SessionDAO {

    public UserSession createSession(String tokenHash, int userId, String csrfToken, Timestamp expiresAt) {
        String sql = "INSERT INTO user_sessions (token_hash, user_id, csrf_token, expires_at) VALUES (?, ?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, tokenHash);
            ps.setInt(2, userId);
            ps.setString(3, csrfToken);
            ps.setTimestamp(4, expiresAt);
            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return new UserSession(
                            rs.getLong(1),
                            tokenHash,
                            userId,
                            csrfToken,
                            expiresAt,
                            new Timestamp(System.currentTimeMillis())
                    );
                }
            }
        } catch (SQLException e) {
            System.err.println("SessionDAO.createSession: " + e.getMessage());
        }
        return null;
    }

    public UserSession findValidSessionByTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.isEmpty()) return null;
        String sql = "SELECT id, token_hash, user_id, csrf_token, expires_at, created_at " +
                     "FROM user_sessions WHERE token_hash = ? AND expires_at > CURRENT_TIMESTAMP";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, tokenHash);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new UserSession(
                            rs.getLong("id"),
                            rs.getString("token_hash"),
                            rs.getInt("user_id"),
                            rs.getString("csrf_token"),
                            rs.getTimestamp("expires_at"),
                            rs.getTimestamp("created_at")
                    );
                }
            }
        } catch (SQLException e) {
            System.err.println("SessionDAO.findValidSessionByTokenHash: " + e.getMessage());
        }
        return null;
    }

    public void deleteByTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.isEmpty()) return;
        String sql = "DELETE FROM user_sessions WHERE token_hash = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, tokenHash);
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("SessionDAO.deleteByTokenHash: " + e.getMessage());
        }
    }

    public void deleteExpiredSessions() {
        String sql = "DELETE FROM user_sessions WHERE expires_at <= CURRENT_TIMESTAMP";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }
}
