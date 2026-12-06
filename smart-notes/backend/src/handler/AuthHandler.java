package handler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import dao.SessionDAO;
import dao.UserDAO;
import model.User;
import model.UserSession;
import service.PasswordService;

import java.io.IOException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * REST authentication handler integrating with the existing `users` table.
 * Upgrades legacy SHA-256 hashes transparently on login to salted PBKDF2-HMAC-SHA256,
 * issues HttpOnly persistent session cookies + CSRF tokens, and also supports
 * Bearer tokens for native mobile clients.
 */
public class AuthHandler extends BaseHandler {

    private static final long SESSION_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000; // 7 days
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public AuthHandler(UserDAO userDAO, SessionDAO sessionDAO, PasswordService passwordService) {
        super(sessionDAO, userDAO, passwordService);
    }

    @Override
    protected void processRequest(HttpExchange exchange) throws Exception {
        String method = exchange.getRequestMethod().toUpperCase();
        String path = exchange.getRequestURI().getPath();

        if ("GET".equals(method) && "/api/auth/me".equals(path)) {
            handleMe(exchange);
            return;
        }
        if ("POST".equals(method) && "/api/auth/signup".equals(path)) {
            handleSignup(exchange);
            return;
        }
        if ("POST".equals(method) && "/api/auth/login".equals(path)) {
            handleLogin(exchange);
            return;
        }
        if ("POST".equals(method) && "/api/auth/logout".equals(path)) {
            handleLogout(exchange);
            return;
        }

        sendError(exchange, 404, "Auth endpoint not found.");
    }

    private void handleMe(HttpExchange exchange) throws IOException {
        AuthContext ctx = authenticate(exchange);
        if (ctx == null) {
            sendError(exchange, 401, "Not authenticated.");
            return;
        }

        Map<String, Object> resp = new HashMap<>();
        resp.put("user", safeUserMap(ctx.getUser()));
        resp.put("csrfToken", ctx.getSession().getCsrfToken());
        sendJson(exchange, 200, resp);
    }

    private void handleSignup(HttpExchange exchange) throws IOException {
        JsonObject json = parseJsonBody(exchange);
        if (json == null) return;

        String username = json.has("username") && !json.get("username").isJsonNull()
                ? json.get("username").getAsString().trim() : "";
        String password = json.has("password") && !json.get("password").isJsonNull()
                ? json.get("password").getAsString() : "";
        String confirmPassword = json.has("confirmPassword") && !json.get("confirmPassword").isJsonNull()
                ? json.get("confirmPassword").getAsString() : password;

        if (username.isEmpty() || password.isEmpty()) {
            sendError(exchange, 400, "Username and password are required.");
            return;
        }
        if (username.length() < 3 || username.length() > 30) {
            sendError(exchange, 400, "Username must be between 3 and 30 characters.");
            return;
        }
        if (!username.matches("^[a-zA-Z0-9_]+$")) {
            sendError(exchange, 400, "Username may only contain letters, numbers, and underscores.");
            return;
        }
        if (password.length() < 8) {
            sendError(exchange, 400, "Password must be at least 8 characters long.");
            return;
        }
        if (password.length() > 128) {
            sendError(exchange, 400, "Password cannot exceed 128 characters.");
            return;
        }
        if (!password.equals(confirmPassword)) {
            sendError(exchange, 400, "Passwords do not match.");
            return;
        }
        if (userDAO.usernameExists(username)) {
            sendError(exchange, 409, "That username is already taken.");
            return;
        }

        String hash = passwordService.hashPassword(password);
        User created = userDAO.createUser(username, hash);
        if (created == null) {
            sendError(exchange, 500, "Could not create account. Please try again.");
            return;
        }

        boolean returnBearer = json.has("clientType")
                && "mobile".equalsIgnoreCase(json.get("clientType").getAsString());
        issueSessionResponse(exchange, 201, created, returnBearer);
    }

    private void handleLogin(HttpExchange exchange) throws IOException {
        JsonObject json = parseJsonBody(exchange);
        if (json == null) return;

        String username = json.has("username") && !json.get("username").isJsonNull()
                ? json.get("username").getAsString().trim() : "";
        String password = json.has("password") && !json.get("password").isJsonNull()
                ? json.get("password").getAsString() : "";

        if (username.isEmpty() || password.isEmpty()) {
            sendError(exchange, 400, "Please enter both username and password.");
            return;
        }

        User user = userDAO.findByUsername(username);
        if (user == null) {
            sendError(exchange, 401, "Invalid username or password.");
            return;
        }

        PasswordService.VerificationResult result = passwordService.verify(password, user.getPasswordHash());
        if (!result.isValid()) {
            sendError(exchange, 401, "Invalid username or password.");
            return;
        }

        // Transparently upgrade legacy SHA-256 hashes (from the earlier root Java app) to salted PBKDF2.
        if (result.needsRehash()) {
            String upgradedHash = passwordService.hashPassword(password);
            userDAO.updatePasswordHash(user.getId(), upgradedHash);
        }

        boolean returnBearer = json.has("clientType")
                && "mobile".equalsIgnoreCase(json.get("clientType").getAsString());
        issueSessionResponse(exchange, 200, user, returnBearer);
    }

    private void handleLogout(HttpExchange exchange) throws IOException {
        AuthContext ctx = authenticate(exchange);
        if (ctx != null) {
            if (!ctx.isBearerAuth()) {
                String suppliedCsrf = exchange.getRequestHeaders().getFirst("X-CSRF-Token");
                String expectedCsrf = ctx.getSession().getCsrfToken();
                if (suppliedCsrf == null || expectedCsrf == null || !constantTimeEquals(suppliedCsrf, expectedCsrf)) {
                    sendError(exchange, 403, "Invalid CSRF token.");
                    return;
                }
            }
            sessionDAO.deleteByTokenHash(ctx.getSession().getTokenHash());
        }

        String secureAttr = isSecureCookie(exchange) ? "; Secure" : "";
        exchange.getResponseHeaders().add(
                "Set-Cookie",
                SESSION_COOKIE_NAME + "=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax" + secureAttr
        );

        Map<String, Object> resp = new HashMap<>();
        resp.put("success", true);
        sendJson(exchange, 200, resp);
    }

    private void issueSessionResponse(HttpExchange exchange, int status, User user, boolean includeBearerToken)
            throws IOException {
        sessionDAO.deleteExpiredSessions();

        String rawToken = randomToken(32);
        String tokenHash = passwordService.sha256Hex(rawToken);
        String csrfToken = randomToken(24);
        Timestamp expiresAt = new Timestamp(System.currentTimeMillis() + SESSION_TTL_MILLIS);

        UserSession session = sessionDAO.createSession(tokenHash, user.getId(), csrfToken, expiresAt);
        if (session == null) {
            sendError(exchange, 500, "Could not start session. Please try again.");
            return;
        }

        long maxAgeSeconds = SESSION_TTL_MILLIS / 1000L;
        String secureAttr = isSecureCookie(exchange) ? "; Secure" : "";
        exchange.getResponseHeaders().add(
                "Set-Cookie",
                SESSION_COOKIE_NAME + "=" + rawToken + "; Path=/; Max-Age=" + maxAgeSeconds
                        + "; HttpOnly; SameSite=Lax" + secureAttr
        );

        Map<String, Object> resp = new HashMap<>();
        resp.put("user", safeUserMap(user));
        resp.put("csrfToken", csrfToken);
        if (includeBearerToken) {
            resp.put("token", rawToken);
        }
        sendJson(exchange, status, resp);
    }

    private JsonObject parseJsonBody(HttpExchange exchange) throws IOException {
        String body = readRequestBody(exchange);
        if (body.trim().isEmpty()) {
            sendError(exchange, 400, "Request body cannot be empty.");
            return null;
        }
        try {
            return JsonParser.parseString(body).getAsJsonObject();
        } catch (Exception e) {
            sendError(exchange, 400, "Invalid JSON request body.");
            return null;
        }
    }

    private Map<String, Object> safeUserMap(User user) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", user.getId());
        map.put("username", user.getUsername());
        map.put("createdAt", user.getCreatedAt());
        return map;
    }

    private String randomToken(int numBytes) {
        byte[] bytes = new byte[numBytes];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
