package handler;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import dao.FolderDAO;
import dao.NoteDAO;
import dao.SessionDAO;
import dao.TagDAO;
import dao.UserDAO;
import model.Attachment;
import model.Folder;
import model.Note;
import model.Tag;
import service.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * Authenticated, user-scoped REST Handler for Note CRUD, pin toggling,
 * context-aware suggestions, server-side HTML sanitization, optimistic
 * version conflict checking, note attachment routing, and AI summaries.
 */
public class NoteHandler extends BaseHandler {

    private final NoteDAO noteDAO;
    private final FolderDAO folderDAO;
    private final TagDAO tagDAO;
    private final SearchService searchService;
    private final SuggestionService suggestionService;
    private final HtmlSanitizerService sanitizer;
    private final SummaryProvider summaryProvider;
    private final AttachmentStorage attachmentStorage;
    private final AttachmentHandler attachmentHandler;

    public NoteHandler(NoteDAO noteDAO, FolderDAO folderDAO, TagDAO tagDAO,
                       SearchService searchService, SuggestionService suggestionService,
                       HtmlSanitizerService sanitizer, SummaryProvider summaryProvider,
                       AttachmentStorage attachmentStorage, AttachmentHandler attachmentHandler,
                       SessionDAO sessionDAO, UserDAO userDAO, PasswordService passwordService) {
        super(sessionDAO, userDAO, passwordService);
        this.noteDAO = noteDAO;
        this.folderDAO = folderDAO;
        this.tagDAO = tagDAO;
        this.searchService = searchService;
        this.suggestionService = suggestionService;
        this.sanitizer = sanitizer;
        this.summaryProvider = summaryProvider;
        this.attachmentStorage = attachmentStorage;
        this.attachmentHandler = attachmentHandler;
    }

    @Override
    protected void processRequest(HttpExchange exchange) throws Exception {
        AuthContext ctx = requireAuth(exchange);
        if (ctx == null) return;

        int userId = ctx.getUser().getId();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String path = exchange.getRequestURI().getPath();

        // 1. /api/notes/{id}/attachments
        if (path.matches(".*/api/notes/\\d+/attachments/?$")) {
            Integer noteId = extractIdFromPath(path, "/api/notes");
            if (noteId == null) {
                sendError(exchange, 400, "Invalid note ID.");
                return;
            }
            if ("GET".equals(method)) {
                attachmentHandler.handleListForNote(exchange, noteId, userId);
                return;
            }
            if ("POST".equals(method)) {
                attachmentHandler.handleUploadForNote(exchange, noteId, userId);
                return;
            }
            sendError(exchange, 405, "Method Not Allowed");
            return;
        }

        // 2. POST /api/notes/{id}/summarize
        if ("POST".equals(method) && path.matches(".*/api/notes/\\d+/summarize/?$")) {
            Integer id = extractIdFromPath(path, "/api/notes");
            if (id == null) {
                sendError(exchange, 400, "Invalid note ID.");
                return;
            }
            handleSummarize(exchange, id, userId);
            return;
        }

        // 3. GET /api/notes/recent
        if ("GET".equals(method) && "/api/notes/recent".equals(path)) {
            handleGetRecent(exchange, userId);
            return;
        }

        // 4. PATCH /api/notes/{id}/pin
        if (("PATCH".equals(method) || "POST".equals(method)) && path.matches(".*/api/notes/\\d+/pin/?$")) {
            Integer id = extractIdFromPath(path, "/api/notes");
            if (id == null) {
                sendError(exchange, 400, "Invalid note ID.");
                return;
            }
            handleTogglePin(exchange, id, userId);
            return;
        }

        // 5. /api/notes/{id} (GET, PUT, DELETE)
        if (path.matches(".*/api/notes/\\d+/?$")) {
            Integer id = extractIdFromPath(path, "/api/notes");
            if (id == null) {
                sendError(exchange, 400, "Invalid note ID.");
                return;
            }

            switch (method) {
                case "GET":
                    handleGetOne(exchange, id, userId);
                    break;
                case "PUT":
                    handleUpdate(exchange, id, userId);
                    break;
                case "DELETE":
                    handleDelete(exchange, id, userId);
                    break;
                default:
                    sendError(exchange, 405, "Method Not Allowed");
            }
            return;
        }

        // 6. /api/notes (GET list/search, POST create)
        if ("/api/notes".equals(path) || "/api/notes/".equals(path)) {
            switch (method) {
                case "GET":
                    handleList(exchange, userId);
                    break;
                case "POST":
                    handleCreate(exchange, userId);
                    break;
                default:
                    sendError(exchange, 405, "Method Not Allowed");
            }
            return;
        }

        sendError(exchange, 404, "Endpoint not found.");
    }

    private void handleList(HttpExchange exchange, int userId) throws IOException {
        Map<String, String> params = parseQueryParams(exchange);
        String q = params.getOrDefault("q", "").trim();
        String folderParam = params.getOrDefault("folderId", "").trim();
        String tagParam = params.getOrDefault("tag", "").trim();
        String sortBy = params.getOrDefault("sort", "date").trim();
        String order = params.getOrDefault("order", "desc").trim();

        int folderId = -1;
        if (!folderParam.isEmpty()) {
            try { folderId = Integer.parseInt(folderParam); } catch (NumberFormatException ignored) {}
        }

        int tagId = -1;
        if (!tagParam.isEmpty()) {
            try { tagId = Integer.parseInt(tagParam); } catch (NumberFormatException ignored) {}
        }

        List<Note> userNotes = noteDAO.getAllNotes(userId);
        List<Note> result = searchService.searchAndFilter(userNotes, q, folderId, tagId, sortBy, order);

        Map<String, Object> response = new HashMap<>();
        response.put("notes", result);
        response.put("total", result.size());

        if (!q.isEmpty()) {
            List<String> relatedSearches = searchService.getRelatedSearches(result, q);
            response.put("relatedSearches", relatedSearches);
        }

        sendJson(exchange, 200, response);
    }

    private void handleGetRecent(HttpExchange exchange, int userId) throws IOException {
        List<Note> recent = noteDAO.getRecentNotes(userId, 10);
        sendJson(exchange, 200, recent);
    }

    private void handleGetOne(HttpExchange exchange, int id, int userId) throws IOException {
        Note note = noteDAO.getNoteById(id, userId);
        if (note == null) {
            sendError(exchange, 404, "Note not found.");
            return;
        }

        List<String> keywords = suggestionService.extractKeywords(note);
        List<Note> userNotes = noteDAO.getAllNotes(userId);
        List<SuggestionService.RelatedNoteMatch> relatedMatches =
                suggestionService.getRelatedNoteMatches(note, userNotes, keywords);

        List<Note> relatedNotes = new ArrayList<>();
        List<Map<String, Object>> relatedDetails = new ArrayList<>();
        for (SuggestionService.RelatedNoteMatch m : relatedMatches) {
            relatedNotes.add(m.getNote());
            Map<String, Object> item = new HashMap<>();
            item.put("note", m.getNote());
            item.put("score", m.getScore());
            item.put("reasons", m.getReasons());
            relatedDetails.add(item);
        }

        Map<String, Object> response = new HashMap<>();
        response.put("note", note);
        response.put("keywords", keywords);
        response.put("relatedNotes", relatedNotes);
        response.put("relatedMatches", relatedDetails);

        sendJson(exchange, 200, response);
    }

    private void handleCreate(HttpExchange exchange, int userId) throws IOException {
        String body = readRequestBody(exchange);
        if (body.trim().isEmpty()) {
            sendError(exchange, 400, "Request body cannot be empty.");
            return;
        }

        JsonObject json;
        try {
            json = JsonParser.parseString(body).getAsJsonObject();
        } catch (Exception e) {
            sendError(exchange, 400, "Malformed JSON payload.");
            return;
        }

        String title = getString(json, "title", "").trim();
        if (title.isEmpty()) {
            sendError(exchange, 400, "Note title is required.");
            return;
        }
        if (title.length() > 255) {
            sendError(exchange, 400, "Title cannot exceed 255 characters.");
            return;
        }

        String requestedFormat = getString(json, "contentFormat", "plain").trim().toLowerCase(Locale.ROOT);
        boolean isHtml = "html".equals(requestedFormat);
        String rawPlain = getString(json, "content", "").trim();
        String rawHtml = json.has("contentHtml") && !json.get("contentHtml").isJsonNull()
                ? json.get("contentHtml").getAsString() : null;

        String sanitizedHtml = null;
        String storedPlain = rawPlain;
        if (isHtml) {
            String candidateHtml = (rawHtml != null) ? rawHtml : rawPlain;
            sanitizedHtml = sanitizer.sanitize(candidateHtml);
            storedPlain = sanitizer.stripHtmlToText(sanitizedHtml);
        }

        boolean isPinned = json.has("isPinned") && !json.get("isPinned").isJsonNull() && json.get("isPinned").getAsBoolean();

        Folder folder = null;
        if (json.has("folderId") && !json.get("folderId").isJsonNull()) {
            int folderId = json.get("folderId").getAsInt();
            if (folderId > 0) {
                folder = folderDAO.getFolderById(folderId, userId);
                if (folder == null) {
                    sendError(exchange, 400, "Selected folder does not exist or belongs to another account.");
                    return;
                }
            }
        }

        Set<Tag> tags = parseTagsFromJson(json);

        Note note = new Note();
        note.setUserId(userId);
        note.setTitle(title);
        note.setContent(storedPlain);
        note.setContentFormat(isHtml ? "html" : "plain");
        note.setContentHtml(sanitizedHtml);
        note.setFolder(folder);
        note.setTags(tags);
        note.setPinned(isPinned);

        Note created = noteDAO.createNote(note, userId);
        if (created != null) {
            sendJson(exchange, 201, created);
        } else {
            sendError(exchange, 500, "Failed to create note.");
        }
    }

    private void handleUpdate(HttpExchange exchange, int id, int userId) throws IOException {
        Note existing = noteDAO.getNoteById(id, userId);
        if (existing == null) {
            sendError(exchange, 404, "Note not found.");
            return;
        }

        String body = readRequestBody(exchange);
        JsonObject json;
        try {
            json = JsonParser.parseString(body).getAsJsonObject();
        } catch (Exception e) {
            sendError(exchange, 400, "Malformed JSON payload.");
            return;
        }

        Integer expectedVersion = null;
        if (json.has("expectedVersion") && !json.get("expectedVersion").isJsonNull()) {
            expectedVersion = json.get("expectedVersion").getAsInt();
        } else if (json.has("version") && !json.get("version").isJsonNull()) {
            expectedVersion = json.get("version").getAsInt();
        }

        String title = json.has("title") && !json.get("title").isJsonNull()
                ? json.get("title").getAsString().trim() : existing.getTitle();
        if (title.isEmpty()) {
            sendError(exchange, 400, "Note title cannot be empty.");
            return;
        }
        if (title.length() > 255) {
            sendError(exchange, 400, "Title cannot exceed 255 characters.");
            return;
        }

        String format = json.has("contentFormat") && !json.get("contentFormat").isJsonNull()
                ? json.get("contentFormat").getAsString().trim().toLowerCase(Locale.ROOT)
                : existing.getContentFormat();
        boolean isHtml = "html".equals(format);

        String storedPlain = existing.getContent();
        String sanitizedHtml = existing.getContentHtml();
        if (isHtml) {
            String candidateHtml = json.has("contentHtml") && !json.get("contentHtml").isJsonNull()
                    ? json.get("contentHtml").getAsString()
                    : (json.has("content") && !json.get("content").isJsonNull() ? json.get("content").getAsString() : sanitizedHtml);
            sanitizedHtml = sanitizer.sanitize(candidateHtml != null ? candidateHtml : "");
            storedPlain = sanitizer.stripHtmlToText(sanitizedHtml);
        } else {
            storedPlain = json.has("content") && !json.get("content").isJsonNull()
                    ? json.get("content").getAsString().trim() : existing.getContent();
            sanitizedHtml = null;
        }

        boolean isPinned = json.has("isPinned") && !json.get("isPinned").isJsonNull()
                ? json.get("isPinned").getAsBoolean() : existing.isPinned();

        Folder folder = null;
        if (json.has("folderId")) {
            if (!json.get("folderId").isJsonNull()) {
                int folderId = json.get("folderId").getAsInt();
                if (folderId > 0) {
                    folder = folderDAO.getFolderById(folderId, userId);
                    if (folder == null) {
                        sendError(exchange, 400, "Selected folder does not exist.");
                        return;
                    }
                }
            }
        } else {
            folder = existing.getFolder();
        }

        Set<Tag> tags = json.has("tags") ? parseTagsFromJson(json) : existing.getTags();

        existing.setTitle(title);
        existing.setContent(storedPlain);
        existing.setContentFormat(isHtml ? "html" : "plain");
        existing.setContentHtml(sanitizedHtml);
        existing.setFolder(folder);
        existing.setTags(tags);
        existing.setPinned(isPinned);

        NoteDAO.UpdateResult result = noteDAO.updateNoteWithVersion(existing, userId, expectedVersion);
        switch (result.getStatus()) {
            case UPDATED:
                sendJson(exchange, 200, result.getNote());
                break;
            case NOT_FOUND:
                sendError(exchange, 404, "Note not found.");
                break;
            case CONFLICT:
                Map<String, Object> conflict = new HashMap<>();
                conflict.put("error", "This note was modified on another device or tab. Review the latest version before overwriting.");
                conflict.put("code", "VERSION_CONFLICT");
                conflict.put("status", 409);
                conflict.put("latestNote", result.getNote());
                sendJson(exchange, 409, conflict);
                break;
            default:
                sendError(exchange, 500, "Failed to update note.");
        }
    }

    private void handleDelete(HttpExchange exchange, int id, int userId) throws IOException {
        Note existing = noteDAO.getNoteById(id, userId);
        if (existing == null) {
            sendError(exchange, 404, "Note not found.");
            return;
        }

        List<Attachment> toDelete = existing.getAttachments() != null ? existing.getAttachments() : Collections.emptyList();
        boolean deleted = noteDAO.deleteNote(id, userId);
        if (deleted) {
            for (Attachment att : toDelete) {
                try {
                    attachmentStorage.delete(att.getStorageKey());
                } catch (IOException ignored) {
                }
            }
            Map<String, Object> resp = new HashMap<>();
            resp.put("success", true);
            resp.put("message", "Note deleted successfully.");
            sendJson(exchange, 200, resp);
        } else {
            sendError(exchange, 500, "Failed to delete note.");
        }
    }

    private void handleTogglePin(HttpExchange exchange, int id, int userId) throws IOException {
        Integer expectedVersion = null;
        String body = readRequestBody(exchange);
        if (body != null && !body.trim().isEmpty()) {
            try {
                JsonObject json = JsonParser.parseString(body).getAsJsonObject();
                if (json.has("expectedVersion") && !json.get("expectedVersion").isJsonNull()) {
                    expectedVersion = json.get("expectedVersion").getAsInt();
                }
            } catch (Exception ignored) {
            }
        }

        NoteDAO.UpdateResult result = noteDAO.togglePin(id, userId, expectedVersion);
        switch (result.getStatus()) {
            case UPDATED:
                sendJson(exchange, 200, result.getNote());
                break;
            case NOT_FOUND:
                sendError(exchange, 404, "Note not found.");
                break;
            case CONFLICT:
                Map<String, Object> conflict = new HashMap<>();
                conflict.put("error", "This note was modified on another device.");
                conflict.put("code", "VERSION_CONFLICT");
                conflict.put("status", 409);
                conflict.put("latestNote", result.getNote());
                sendJson(exchange, 409, conflict);
                break;
            default:
                sendError(exchange, 500, "Failed to toggle pin state.");
        }
    }

    private void handleSummarize(HttpExchange exchange, int id, int userId) throws IOException {
        Note note = noteDAO.getNoteById(id, userId);
        if (note == null) {
            sendError(exchange, 404, "Note not found.");
            return;
        }

        String plainText = note.getContent();
        if ((plainText == null || plainText.trim().isEmpty()) && note.getContentHtml() != null) {
            plainText = sanitizer.stripHtmlToText(note.getContentHtml());
        }

        List<String> tagNames = new ArrayList<>();
        if (note.getTags() != null) {
            for (Tag t : note.getTags()) {
                tagNames.add(t.getName());
            }
        }

        List<SummaryProvider.AttachmentInput> attInputs = new ArrayList<>();
        if (attachmentStorage != null && attachmentStorage.isConfigured() && note.getAttachments() != null) {
            long maxPerFileForAi = 4L * 1024 * 1024; // 4 MB per file
            long totalAiBytes = 0;
            long maxTotalAiBytes = 8L * 1024 * 1024; // 8 MB combined
            int maxFiles = 3;

            for (Attachment att : note.getAttachments()) {
                if (attInputs.size() >= maxFiles) break;
                if (att.getFileSize() <= 0 || att.getFileSize() > maxPerFileForAi) continue;
                if (totalAiBytes + att.getFileSize() > maxTotalAiBytes) break;

                try (InputStream in = attachmentStorage.open(att.getStorageKey())) {
                    byte[] bytes = readBoundedStream(in, maxPerFileForAi);
                    if (bytes.length > 0) {
                        attInputs.add(new SummaryProvider.AttachmentInput(
                                att.getOriginalFilename(), att.getContentType(), bytes));
                        totalAiBytes += bytes.length;
                    }
                } catch (IOException ignored) {
                }
            }
        }

        SummaryProvider.SummaryResult result = summaryProvider.summarize(note.getTitle(), plainText, tagNames, attInputs);
        if (!result.isConfigured()) {
            Map<String, Object> err = new HashMap<>();
            err.put("error", result.getErrorMessage());
            err.put("configured", false);
            err.put("status", 503);
            sendJson(exchange, 503, err);
            return;
        }
        if (!result.isSuccess()) {
            Map<String, Object> err = new HashMap<>();
            err.put("error", result.getErrorMessage());
            err.put("configured", true);
            err.put("status", 502);
            sendJson(exchange, 502, err);
            return;
        }

        noteDAO.saveAiSummary(id, userId, result.getSummary());
        Note updated = noteDAO.getNoteById(id, userId);

        Map<String, Object> resp = new HashMap<>();
        resp.put("summary", result.getSummary());
        resp.put("provider", result.getProviderName());
        resp.put("note", updated);
        sendJson(exchange, 200, resp);
    }

    private byte[] readBoundedStream(InputStream in, long limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > limit) {
                return new byte[0];
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private String getString(JsonObject obj, String key, String fallback) {
        if (obj.has(key) && !obj.get(key).isJsonNull()) {
            return obj.get(key).getAsString();
        }
        return fallback;
    }

    private Set<Tag> parseTagsFromJson(JsonObject json) {
        Set<Tag> tags = new HashSet<>();
        if (!json.has("tags") || json.get("tags").isJsonNull()) return tags;

        JsonElement elem = json.get("tags");
        if (elem.isJsonArray()) {
            JsonArray arr = elem.getAsJsonArray();
            for (JsonElement t : arr) {
                if (!t.isJsonNull()) {
                    Tag found = tagDAO.findOrCreateTag(t.getAsString().trim());
                    if (found != null) tags.add(found);
                }
            }
        } else if (elem.isJsonPrimitive()) {
            String tagStr = elem.getAsString().trim();
            if (!tagStr.isEmpty()) {
                for (String s : tagStr.split("[,;]+")) {
                    Tag found = tagDAO.findOrCreateTag(s.trim());
                    if (found != null) tags.add(found);
                }
            }
        }
        return tags;
    }
}
