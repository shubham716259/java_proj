package handler;

import com.sun.net.httpserver.HttpExchange;
import dao.FolderDAO;
import dao.NoteDAO;
import dao.SessionDAO;
import dao.TagDAO;
import dao.UserDAO;
import model.Folder;
import model.Note;
import model.Tag;
import service.AttachmentStorage;
import service.SummaryProvider;

import java.io.IOException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * Provides server health/capabilities inspection and incremental device sync.
 */
public class SyncHandler extends BaseHandler {

    private final NoteDAO noteDAO;
    private final FolderDAO folderDAO;
    private final TagDAO tagDAO;
    private final AttachmentStorage attachmentStorage;
    private final SummaryProvider summaryProvider;
    private final long maxAttachmentBytes;

    public SyncHandler(NoteDAO noteDAO, FolderDAO folderDAO, TagDAO tagDAO,
                       AttachmentStorage attachmentStorage, SummaryProvider summaryProvider,
                       long maxAttachmentBytes, SessionDAO sessionDAO, UserDAO userDAO,
                       service.PasswordService passwordService) {
        super(sessionDAO, userDAO, passwordService);
        this.noteDAO = noteDAO;
        this.folderDAO = folderDAO;
        this.tagDAO = tagDAO;
        this.attachmentStorage = attachmentStorage;
        this.summaryProvider = summaryProvider;
        this.maxAttachmentBytes = maxAttachmentBytes;
    }

    @Override
    protected void processRequest(HttpExchange exchange) throws Exception {
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String path = exchange.getRequestURI().getPath();

        if ("GET".equals(method) && ("/api/health".equals(path) || "/api/capabilities".equals(path))) {
            handleCapabilities(exchange);
            return;
        }

        if ("GET".equals(method) && ("/api/sync".equals(path) || "/api/sync/".equals(path))) {
            AuthContext ctx = requireAuth(exchange);
            if (ctx == null) return;
            handleSync(exchange, ctx.getUser().getId());
            return;
        }

        sendError(exchange, 404, "Endpoint not found.");
    }

    private void handleCapabilities(HttpExchange exchange) throws IOException {
        Map<String, Object> caps = new HashMap<>();
        caps.put("status", "ok");
        caps.put("aiSummaryEnabled", summaryProvider.isConfigured());
        caps.put("attachmentStorageEnabled", attachmentStorage.isConfigured());
        caps.put("attachmentProvider", attachmentStorage.getProviderName());
        caps.put("maxAttachmentBytes", maxAttachmentBytes);
        sendJson(exchange, 200, caps);
    }

    private void handleSync(HttpExchange exchange, int userId) throws IOException {
        Map<String, String> params = parseQueryParams(exchange);
        String sinceRaw = params.get("since");
        Timestamp since = parseSince(sinceRaw);

        List<Note> notes = noteDAO.getNotesUpdatedSince(userId, since);
        List<Folder> folders = folderDAO.getAllFolders(userId);
        List<Tag> tags = tagDAO.getAllTagsForUser(userId);

        Map<String, Object> resp = new HashMap<>();
        resp.put("serverTime", new Timestamp(System.currentTimeMillis()));
        resp.put("notes", notes);
        resp.put("folders", folders);
        resp.put("tags", tags);
        resp.put("incremental", since != null);
        sendJson(exchange, 200, resp);
    }

    private Timestamp parseSince(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            return Timestamp.from(Instant.parse(raw.trim()));
        } catch (Exception e) {
            try {
                long epochMs = Long.parseLong(raw.trim());
                return new Timestamp(epochMs);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }
}
