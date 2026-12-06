package model;

import java.sql.Timestamp;

/**
 * Persistent server-side user session entity.
 * Stores hashed session token (never raw token) and CSRF token.
 */
public class UserSession {
    private long id;
    private String tokenHash;
    private int userId;
    private String csrfToken;
    private Timestamp expiresAt;
    private Timestamp createdAt;

    public UserSession() {
    }

    public UserSession(long id, String tokenHash, int userId, String csrfToken,
                       Timestamp expiresAt, Timestamp createdAt) {
        this.id = id;
        this.tokenHash = tokenHash;
        this.userId = userId;
        this.csrfToken = csrfToken;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public void setTokenHash(String tokenHash) {
        this.tokenHash = tokenHash;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public String getCsrfToken() {
        return csrfToken;
    }

    public void setCsrfToken(String csrfToken) {
        this.csrfToken = csrfToken;
    }

    public Timestamp getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Timestamp expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt;
    }
}
