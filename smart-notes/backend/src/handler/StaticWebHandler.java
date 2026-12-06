package handler;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Serves the built React SPA static assets from FRONTEND_DIST_DIR (same-origin deployment)
 * with directory-traversal protection, proper MIME types, and SPA fallback to index.html.
 */
public class StaticWebHandler implements HttpHandler {

    private static final Map<String, String> MIME_TYPES = new HashMap<>();
    static {
        MIME_TYPES.put(".html", "text/html; charset=UTF-8");
        MIME_TYPES.put(".js", "application/javascript; charset=UTF-8");
        MIME_TYPES.put(".mjs", "application/javascript; charset=UTF-8");
        MIME_TYPES.put(".css", "text/css; charset=UTF-8");
        MIME_TYPES.put(".svg", "image/svg+xml");
        MIME_TYPES.put(".png", "image/png");
        MIME_TYPES.put(".jpg", "image/jpeg");
        MIME_TYPES.put(".jpeg", "image/jpeg");
        MIME_TYPES.put(".webp", "image/webp");
        MIME_TYPES.put(".ico", "image/x-icon");
        MIME_TYPES.put(".json", "application/json; charset=UTF-8");
        MIME_TYPES.put(".webmanifest", "application/manifest+json; charset=UTF-8");
    }

    private final Path distRoot;

    public StaticWebHandler(Path distRoot) {
        this.distRoot = distRoot != null ? distRoot.toAbsolutePath().normalize() : null;
    }

    public static Path resolveDistDirectory() {
        String envDir = System.getenv("FRONTEND_DIST_DIR");
        if (envDir != null && !envDir.trim().isEmpty()) {
            Path p = Paths.get(envDir.trim()).toAbsolutePath().normalize();
            if (Files.isDirectory(p)) return p;
        }
        Path[] candidates = {
                Paths.get("frontend-dist"),
                Paths.get("../frontend/dist"),
                Paths.get("smart-notes/frontend/dist")
        };
        for (Path c : candidates) {
            Path norm = c.toAbsolutePath().normalize();
            if (Files.isDirectory(norm) && Files.exists(norm.resolve("index.html"))) {
                return norm;
            }
        }
        return null;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (path != null && path.startsWith("/api/")) {
            byte[] err = "{\"error\":\"API endpoint not found\",\"status\":404}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            exchange.sendResponseHeaders(404, err.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(err);
            }
            return;
        }

        if (distRoot == null || !Files.isDirectory(distRoot)) {
            byte[] msg = "Smart Notes API is running. React frontend dist directory was not found.".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(200, msg.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(msg);
            }
            return;
        }

        String relPath = (path == null || "/".equals(path)) ? "index.html" : path.replaceFirst("^/+", "");
        Path resolved = distRoot.resolve(relPath).normalize();

        if (!resolved.startsWith(distRoot)) {
            exchange.sendResponseHeaders(403, -1);
            exchange.close();
            return;
        }

        // SPA fallback for React Router paths (e.g. /login, /notes/123, /folders)
        if (!Files.exists(resolved) || Files.isDirectory(resolved)) {
            resolved = distRoot.resolve("index.html");
            relPath = "index.html";
        }

        if (!Files.exists(resolved)) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }

        byte[] content = Files.readAllBytes(resolved);
        String contentType = detectMimeType(resolved.getFileName().toString());
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");

        if ("index.html".equals(relPath) || "sw.js".equals(relPath) || "manifest.webmanifest".equals(relPath)) {
            exchange.getResponseHeaders().set("Cache-Control", "no-store, must-revalidate");
        } else if (relPath.startsWith("assets/")) {
            exchange.getResponseHeaders().set("Cache-Control", "public, max-age=31536000, immutable");
        }

        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(content);
        }
    }

    private String detectMimeType(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : MIME_TYPES.entrySet()) {
            if (lower.endsWith(entry.getKey())) {
                return entry.getValue();
            }
        }
        return "application/octet-stream";
    }
}
