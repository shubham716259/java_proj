package handler;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import dao.SessionDAO;
import dao.UserDAO;
import model.User;
import model.UserSession;
import service.PasswordService;
import util.JsonUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Base HTTP handler providing origin-aware CORS, private caching headers,
 * session + Bearer authentication, CSRF validation, and safe error handling.
 */
public abstract class BaseHandler implements HttpHandler {

    public static final String SESSION_COOKIE_NAME = "sn_session";
    protected static final int DEFAULT_MAX_JSON_BYTES = 2 * 1024 * 1024; // 2 MB

    protected final SessionDAO sessionDAO;
    protected final UserDAO userDAO;
    protected final PasswordService passwordService;

    protected BaseHandler() {
        this(null, null, null);
    }

    protected BaseHandler(SessionDAO sessionDAO, UserDAO userDAO, PasswordService passwordService) {
        this.sessionDAO = sessionDAO;
        this.userDAO = userDAO;
        this.passwordService = passwordService;
    }

    public static class AuthContext {
        private final User user;
        private final UserSession session;
        private final boolean bearerAuth;

        public AuthContext(User user, UserSession session, boolean bearerAuth) {
            this.user = user;
            this.session = session;
            this.bearerAuth = bearerAuth;
        }

        public User getUser() {
            return user;
        }

        public UserSession getSession() {
            return session;
        }

        public boolean isBearerAuth() {
            return bearerAuth;
        }
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);

        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        try {
            processRequest(exchange);
        } catch (PayloadTooLargeException e) {
            sendError(exchange, 413, e.getMessage());
        } catch (Exception e) {
            System.err.println("Unhandled error in " + getClass().getSimpleName() + ": " + e.getMessage());
            sendError(exchange, 500, "An internal server error occurred.");
        }
    }

    protected abstract void processRequest(HttpExchange exchange) throws Exception;

    protected void addCorsHeaders(HttpExchange exchange) {
        String requestOrigin = exchange.getRequestHeaders().getFirst("Origin");
        String allowed = resolveAllowedOrigin(requestOrigin);
        if (allowed != null) {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", allowed);
            exchange.getResponseHeaders().set("Vary", "Origin");
            exchange.getResponseHeaders().set("Access-Control-Allow-Credentials", "true");
        }
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, PATCH, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization, X-CSRF-Token");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
    }

    private String resolveAllowedOrigin(String origin) {
        if (origin == null || origin.trim().isEmpty()) {
            return null;
        }
        String envAllowed = System.getenv("CORS_ALLOWED_ORIGIN");
        if (envAllowed != null && !envAllowed.trim().isEmpty()) {
            for (String item : envAllowed.split(",")) {
                if (item.trim().equalsIgnoreCase(origin.trim())) {
                    return origin.trim();
                }
            }
            return null;
        }
        // Development local origins allowed by default when CORS_ALLOWED_ORIGIN is unset
        if (origin.equals("http://localhost:5173") || origin.equals("http://127.0.0.1:5173")
                || origin.equals("http://localhost:8080") || origin.equals("http://127.0.0.1:8080")) {
            return origin;
        }
        return null;
    }

    protected AuthContext authenticate(HttpExchange exchange) {
        if (sessionDAO == null || userDAO == null || passwordService == null) {
            return null;
        }

        String rawToken = null;
        boolean bearerAuth = false;

        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        if (authHeader != null && authHeader.toLowerCase(Locale.ROOT).startsWith("bearer ")) {
            rawToken = authHeader.substring(7).trim();
            bearerAuth = true;
        } else {
            rawToken = extractCookie(exchange, SESSION_COOKIE_NAME);
        }

        if (rawToken == null || rawToken.isEmpty()) {
            return null;
        }

        String tokenHash = passwordService.sha256Hex(rawToken);
        UserSession session = sessionDAO.findValidSessionByTokenHash(tokenHash);
        if (session == null) {
            return null;
        }

        User user = userDAO.findById(session.getUserId());
        if (user == null) {
            return null;
        }
        return new AuthContext(user, session, bearerAuth);
    }

    /**
     * Authenticates the current request and enforces CSRF checks on state-changing
     * requests using cookie-based sessions.
     */
    protected AuthContext requireAuth(HttpExchange exchange) throws IOException {
        AuthContext ctx = authenticate(exchange);
        if (ctx == null) {
            sendError(exchange, 401, "Authentication required. Please log in.");
            return null;
        }

        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        boolean isWrite = "POST".equals(method) || "PUT".equals(method)
                || "PATCH".equals(method) || "DELETE".equals(method);

        if (isWrite && !ctx.isBearerAuth()) {
            String suppliedCsrf = exchange.getRequestHeaders().getFirst("X-CSRF-Token");
            String expectedCsrf = ctx.getSession().getCsrfToken();
            if (suppliedCsrf == null || expectedCsrf == null || !constantTimeEquals(suppliedCsrf, expectedCsrf)) {
                sendError(exchange, 403, "Invalid or missing CSRF token. Refresh and try again.");
                return null;
            }
        }

        return ctx;
    }

    protected boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }

    protected String extractCookie(HttpExchange exchange, String name) {
        String cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookieHeader == null || cookieHeader.isEmpty()) return null;

        for (String part : cookieHeader.split(";")) {
            String trimmed = part.trim();
            int eq = trimmed.indexOf('=');
            if (eq > 0 && trimmed.substring(0, eq).trim().equals(name)) {
                return trimmed.substring(eq + 1).trim();
            }
        }
        return null;
    }

    protected boolean isSecureCookie(HttpExchange exchange) {
        String envSecure = System.getenv("COOKIE_SECURE");
        if ("true".equalsIgnoreCase(envSecure)) return true;
        if ("false".equalsIgnoreCase(envSecure)) return false;

        String proto = exchange.getRequestHeaders().getFirst("X-Forwarded-Proto");
        return "https".equalsIgnoreCase(proto);
    }

    protected void setPrivateCacheHeaders(HttpExchange exchange) {
        exchange.getResponseHeaders().set("Cache-Control", "no-store, private, max-age=0");
        exchange.getResponseHeaders().set("Pragma", "no-cache");
    }

    protected void sendJson(HttpExchange exchange, int statusCode, Object data) throws IOException {
        setPrivateCacheHeaders(exchange);
        String json = JsonUtil.toJson(data);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    protected void sendError(HttpExchange exchange, int statusCode, String errorMessage) throws IOException {
        Map<String, Object> errorMap = new HashMap<>();
        errorMap.put("error", errorMessage);
        errorMap.put("status", statusCode);
        sendJson(exchange, statusCode, errorMap);
    }

    protected String readRequestBody(HttpExchange exchange) throws IOException {
        byte[] bytes = readRequestBytes(exchange, DEFAULT_MAX_JSON_BYTES);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    protected byte[] readRequestBytes(HttpExchange exchange, long maxBytes) throws IOException {
        InputStream in = exchange.getRequestBody();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        long total = 0;
        int read;
        while ((read = in.read(chunk)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new PayloadTooLargeException("Request payload exceeds the maximum allowed limit of " + (maxBytes / (1024 * 1024)) + " MB.");
            }
            buffer.write(chunk, 0, read);
        }
        return buffer.toByteArray();
    }

    protected Map<String, String> parseQueryParams(HttpExchange exchange) {
        Map<String, String> params = new HashMap<>();
        String rawQuery = exchange.getRequestURI().getRawQuery();
        if (rawQuery == null || rawQuery.isEmpty()) return params;

        String[] pairs = rawQuery.split("&");
        for (String pair : pairs) {
            int idx = pair.indexOf("=");
            if (idx > 0) {
                String key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String val = (idx < pair.length() - 1)
                        ? URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8)
                        : "";
                params.put(key, val);
            } else if (idx < 0 && !pair.isEmpty()) {
                params.put(URLDecoder.decode(pair, StandardCharsets.UTF_8), "");
            }
        }
        return params;
    }

    protected Integer extractIdFromPath(String path, String prefix) {
        try {
            String sub = path.substring(prefix.length());
            if (sub.startsWith("/")) sub = sub.substring(1);
            int slashIdx = sub.indexOf("/");
            String idStr = (slashIdx > 0) ? sub.substring(0, slashIdx) : sub;
            return Integer.parseInt(idStr);
        } catch (Exception e) {
            return null;
        }
    }

    public static class PayloadTooLargeException extends IOException {
        public PayloadTooLargeException(String message) {
            super(message);
        }
    }
}
