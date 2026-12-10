package handler;

import com.sun.net.httpserver.HttpExchange;
import dao.AttachmentDAO;
import dao.NoteDAO;
import dao.SessionDAO;
import dao.UserDAO;
import model.Attachment;
import model.Note;
import service.AttachmentStorage;
import service.PasswordService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * REST handler for note file attachments.
 * Supports multipart/form-data uploads, strict file-type/size validation,
 * UUID storage keys, configurable persistent storage, and per-user ownership checks.
 */
public class AttachmentHandler extends BaseHandler {

    private static final long DEFAULT_MAX_BYTES = 10L * 1024 * 1024; // 10 MB

    private static final Map<String, String> ALLOWED_EXTENSIONS = new HashMap<>();
    static {
        ALLOWED_EXTENSIONS.put(".png", "image/png");
        ALLOWED_EXTENSIONS.put(".jpg", "image/jpeg");
        ALLOWED_EXTENSIONS.put(".jpeg", "image/jpeg");
        ALLOWED_EXTENSIONS.put(".webp", "image/webp");
        ALLOWED_EXTENSIONS.put(".gif", "image/gif");
        ALLOWED_EXTENSIONS.put(".pdf", "application/pdf");
        ALLOWED_EXTENSIONS.put(".txt", "text/plain");
        ALLOWED_EXTENSIONS.put(".md", "text/markdown");
        ALLOWED_EXTENSIONS.put(".csv", "text/csv");
        ALLOWED_EXTENSIONS.put(".json", "application/json");
        ALLOWED_EXTENSIONS.put(".doc", "application/msword");
        ALLOWED_EXTENSIONS.put(".docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }

    private static final Set<String> SAFE_INLINE_IMAGES = new HashSet<>(Arrays.asList(
            "image/png", "image/jpeg", "image/webp", "image/gif"
    ));

    private final AttachmentDAO attachmentDAO;
    private final NoteDAO noteDAO;
    private final AttachmentStorage storage;
    private final long maxBytes;

    public AttachmentHandler(AttachmentDAO attachmentDAO, NoteDAO noteDAO, AttachmentStorage storage,
                             SessionDAO sessionDAO, UserDAO userDAO, PasswordService passwordService) {
        super(sessionDAO, userDAO, passwordService);
        this.attachmentDAO = attachmentDAO;
        this.noteDAO = noteDAO;
        this.storage = storage;
        this.maxBytes = resolveMaxBytes();
    }

    public long getMaxBytes() {
        return maxBytes;
    }

    @Override
    protected void processRequest(HttpExchange exchange) throws Exception {
        AuthContext ctx = requireAuth(exchange);
        if (ctx == null) return;

        int userId = ctx.getUser().getId();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String path = exchange.getRequestURI().getPath();

        // /api/attachments/{id}
        if (path.matches(".*/api/attachments/\\d+/?$")) {
            Integer attachmentId = extractIdFromPath(path, "/api/attachments");
            if (attachmentId == null) {
                sendError(exchange, 400, "Invalid attachment ID.");
                return;
            }
            if ("GET".equals(method)) {
                handleDownload(exchange, attachmentId, userId);
                return;
            }
            if ("DELETE".equals(method)) {
                handleDelete(exchange, attachmentId, userId);
                return;
            }
            sendError(exchange, 405, "Method Not Allowed");
            return;
        }

        // /api/notes/{id}/attachments
        if (path.matches(".*/api/notes/\\d+/attachments/?$")) {
            Integer noteId = extractIdFromPath(path, "/api/notes");
            if (noteId == null) {
                sendError(exchange, 400, "Invalid note ID.");
                return;
            }
            if ("GET".equals(method)) {
                handleListForNote(exchange, noteId, userId);
                return;
            }
            if ("POST".equals(method)) {
                handleUploadForNote(exchange, noteId, userId);
                return;
            }
            sendError(exchange, 405, "Method Not Allowed");
            return;
        }

        sendError(exchange, 404, "Attachment endpoint not found.");
    }

    public void handleListForNote(HttpExchange exchange, int noteId, int userId) throws IOException {
        Note note = noteDAO.getNoteById(noteId, userId);
        if (note == null) {
            sendError(exchange, 404, "Note not found.");
            return;
        }
        List<Attachment> list = attachmentDAO.getAttachmentsForNote(noteId, userId);
        sendJson(exchange, 200, list);
    }

    public void handleUploadForNote(HttpExchange exchange, int noteId, int userId) throws IOException {
        if (!storage.isConfigured()) {
            sendError(exchange, 503,
                    "File attachment storage is not configured for this environment. Configure S3 or persistent disk env variables.");
            return;
        }

        Note note = noteDAO.getNoteById(noteId, userId);
        if (note == null) {
            sendError(exchange, 404, "Note not found.");
            return;
        }

        String contentTypeHeader = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentTypeHeader == null || !contentTypeHeader.toLowerCase(Locale.ROOT).contains("multipart/form-data")) {
            sendError(exchange, 400, "Uploads must use multipart/form-data.");
            return;
        }

        String boundary = extractBoundary(contentTypeHeader);
        if (boundary == null || boundary.isEmpty()) {
            sendError(exchange, 400, "Missing multipart boundary.");
            return;
        }

        byte[] rawBody = readRequestBytes(exchange, maxBytes + 65536L);
        UploadedFile file = parseMultipartFile(rawBody, boundary);
        if (file == null || file.data == null) {
            sendError(exchange, 400, "No file part found in upload.");
            return;
        }
        if (file.data.length == 0) {
            sendError(exchange, 400, "Uploaded file cannot be empty.");
            return;
        }
        if (file.data.length > maxBytes) {
            sendError(exchange, 413, "File exceeds maximum allowed size of " + (maxBytes / (1024 * 1024)) + " MB.");
            return;
        }

        String safeDisplayName = sanitizeDisplayFilename(file.filename);
        String ext = extractExtension(safeDisplayName);
        String canonicalContentType = ALLOWED_EXTENSIONS.get(ext);
        if (canonicalContentType == null) {
            sendError(exchange, 400,
                    "Unsupported file type. Allowed types: PNG, JPG, WEBP, GIF, PDF, TXT, MD, CSV, JSON, DOC, DOCX.");
            return;
        }

        if (!matchesMagicBytes(ext, file.data)) {
            sendError(exchange, 400, "File contents do not match the declared file extension.");
            return;
        }

        String storageKey = "users/" + userId + "/notes/" + noteId + "/" + UUID.randomUUID() + ext;
        try {
            storage.put(storageKey, file.data, canonicalContentType);
        } catch (IOException e) {
            System.err.println("Attachment upload storage.put failed: " + e.getMessage());
            sendError(exchange, 502, e.getMessage() != null ? e.getMessage() : "Attachment storage upload failed.");
            return;
        }

        Attachment att = new Attachment();
        att.setNoteId(noteId);
        att.setUserId(userId);
        att.setOriginalFilename(safeDisplayName);
        att.setStorageKey(storageKey);
        att.setContentType(canonicalContentType);
        att.setFileSize(file.data.length);
        att.setStorageProvider(storage.getProviderName());

        Attachment saved = attachmentDAO.createAttachment(att);
        if (saved == null) {
            try {
                storage.delete(storageKey);
            } catch (IOException ignored) {
            }
            sendError(exchange, 500, "Failed to save attachment metadata.");
            return;
        }

        sendJson(exchange, 201, saved);
    }

    private void handleDownload(HttpExchange exchange, int attachmentId, int userId) throws IOException {
        if (!storage.isConfigured()) {
            sendError(exchange, 503, "Attachment storage is not configured.");
            return;
        }

        Attachment att = attachmentDAO.getAttachmentById(attachmentId, userId);
        if (att == null) {
            sendError(exchange, 404, "Attachment not found.");
            return;
        }

        Map<String, String> params = parseQueryParams(exchange);
        boolean requestInline = "1".equals(params.get("inline")) || "true".equalsIgnoreCase(params.get("inline"));
        String dispositionType = (requestInline && SAFE_INLINE_IMAGES.contains(att.getContentType()))
                ? "inline" : "attachment";

        try (InputStream in = storage.open(att.getStorageKey())) {
            setPrivateCacheHeaders(exchange);
            exchange.getResponseHeaders().set("Content-Type", att.getContentType());
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.getResponseHeaders().set("Content-Disposition",
                    dispositionType + "; filename=\"" + att.getOriginalFilename() + "\"");

            exchange.sendResponseHeaders(200, att.getFileSize() > 0 ? att.getFileSize() : 0);
            try (OutputStream os = exchange.getResponseBody()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    os.write(buf, 0, n);
                }
            }
        } catch (IOException e) {
            sendError(exchange, 404, "Attachment file could not be retrieved from storage.");
        }
    }

    private void handleDelete(HttpExchange exchange, int attachmentId, int userId) throws IOException {
        Attachment att = attachmentDAO.getAttachmentById(attachmentId, userId);
        if (att == null) {
            sendError(exchange, 404, "Attachment not found.");
            return;
        }

        boolean deleted = attachmentDAO.deleteAttachment(attachmentId, userId);
        if (!deleted) {
            sendError(exchange, 500, "Failed to delete attachment.");
            return;
        }

        try {
            storage.delete(att.getStorageKey());
        } catch (IOException e) {
            System.err.println("Warning: Failed to remove stored object " + att.getStorageKey() + ": " + e.getMessage());
        }

        Map<String, Object> resp = new HashMap<>();
        resp.put("success", true);
        resp.put("message", "Attachment deleted.");
        sendJson(exchange, 200, resp);
    }

    private static class UploadedFile {
        String filename;
        byte[] data;
    }

    private String extractBoundary(String contentType) {
        for (String part : contentType.split(";")) {
            String trimmed = part.trim();
            if (trimmed.toLowerCase(Locale.ROOT).startsWith("boundary=")) {
                String b = trimmed.substring(9).trim();
                if (b.startsWith("\"") && b.endsWith("\"") && b.length() >= 2) {
                    b = b.substring(1, b.length() - 1);
                }
                return b;
            }
        }
        return null;
    }

    private UploadedFile parseMultipartFile(byte[] body, String boundary) {
        byte[] delimiter = ("--" + boundary).getBytes(StandardCharsets.ISO_8859_1);
        int pos = indexOfBytes(body, delimiter, 0);
        while (pos >= 0) {
            int partStart = pos + delimiter.length;
            if (partStart + 2 <= body.length && body[partStart] == '-' && body[partStart + 1] == '-') {
                break; // Closing boundary
            }
            if (partStart + 2 <= body.length && body[partStart] == '\r' && body[partStart + 1] == '\n') {
                partStart += 2;
            } else if (partStart < body.length && body[partStart] == '\n') {
                partStart += 1;
            }

            int nextBoundary = indexOfBytes(body, delimiter, partStart);
            if (nextBoundary < 0) break;

            int headerEnd = indexOfHeaderSeparator(body, partStart, nextBoundary);
            if (headerEnd >= 0) {
                int sepLen = (headerEnd + 4 <= nextBoundary && body[headerEnd] == '\r') ? 4 : 2;
                String headers = new String(body, partStart, headerEnd - partStart, StandardCharsets.UTF_8);
                String filename = extractFilenameFromHeaders(headers);
                if (filename != null) {
                    int dataStart = headerEnd + sepLen;
                    int dataEnd = nextBoundary;
                    if (dataEnd >= 2 && body[dataEnd - 2] == '\r' && body[dataEnd - 1] == '\n') {
                        dataEnd -= 2;
                    } else if (dataEnd >= 1 && body[dataEnd - 1] == '\n') {
                        dataEnd -= 1;
                    }
                    UploadedFile uf = new UploadedFile();
                    uf.filename = filename;
                    uf.data = Arrays.copyOfRange(body, dataStart, Math.max(dataStart, dataEnd));
                    return uf;
                }
            }
            pos = nextBoundary;
        }
        return null;
    }

    private int indexOfHeaderSeparator(byte[] data, int from, int to) {
        for (int i = from; i <= to - 2; i++) {
            if (i <= to - 4 && data[i] == '\r' && data[i + 1] == '\n' && data[i + 2] == '\r' && data[i + 3] == '\n') {
                return i;
            }
            if (data[i] == '\n' && data[i + 1] == '\n') {
                return i;
            }
        }
        return -1;
    }

    private int indexOfBytes(byte[] haystack, byte[] needle, int start) {
        outer:
        for (int i = start; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private String extractFilenameFromHeaders(String headers) {
        for (String line : headers.split("\\r?\\n")) {
            if (line.toLowerCase(Locale.ROOT).startsWith("content-disposition:")) {
                int idx = line.indexOf("filename=\"");
                if (idx >= 0) {
                    int start = idx + 10;
                    int end = line.indexOf('"', start);
                    if (end > start) {
                        return line.substring(start, end);
                    }
                }
            }
        }
        return null;
    }

    private String sanitizeDisplayFilename(String rawName) {
        if (rawName == null) return "attachment";
        String base = rawName.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        String cleaned = base.replaceAll("[^a-zA-Z0-9._ -]", "_").trim();
        if (cleaned.isEmpty()) cleaned = "attachment";
        if (cleaned.length() > 180) cleaned = cleaned.substring(cleaned.length() - 180);
        return cleaned;
    }

    private String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0) return "";
        return filename.substring(dot).toLowerCase(Locale.ROOT);
    }

    private boolean matchesMagicBytes(String ext, byte[] data) {
        if (data.length < 4) {
            return ".txt".equals(ext) || ".md".equals(ext) || ".csv".equals(ext) || ".json".equals(ext);
        }
        switch (ext) {
            case ".png":
            case ".jpg":
            case ".jpeg":
            case ".gif":
            case ".webp":
                return isAnySupportedRasterImage(data);
            case ".pdf":
                return data[0] == '%' && data[1] == 'P' && data[2] == 'D' && data[3] == 'F';
            default:
                return true;
        }
    }

    private boolean isAnySupportedRasterImage(byte[] data) {
        boolean isPng = (data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G';
        boolean isJpg = (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF;
        boolean isGif = data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8';
        boolean isWebp = data.length >= 12 && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P';
        return isPng || isJpg || isGif || isWebp;
    }

    private long resolveMaxBytes() {
        String env = System.getenv("ATTACHMENT_MAX_BYTES");
        if (env != null && !env.trim().isEmpty()) {
            try {
                long parsed = Long.parseLong(env.trim());
                if (parsed > 0) return parsed;
            } catch (NumberFormatException ignored) {
            }
        }
        return DEFAULT_MAX_BYTES;
    }
}
