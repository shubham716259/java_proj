package handler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import dao.FolderDAO;
import dao.SessionDAO;
import dao.UserDAO;
import model.Folder;
import service.PasswordService;

import java.io.IOException;
import java.util.*;

/**
 * Authenticated, user-scoped REST Handler for Folder CRUD operations.
 */
public class FolderHandler extends BaseHandler {

    private final FolderDAO folderDAO;

    public FolderHandler(FolderDAO folderDAO, SessionDAO sessionDAO, UserDAO userDAO, PasswordService passwordService) {
        super(sessionDAO, userDAO, passwordService);
        this.folderDAO = folderDAO;
    }

    @Override
    protected void processRequest(HttpExchange exchange) throws Exception {
        AuthContext ctx = requireAuth(exchange);
        if (ctx == null) return;

        int userId = ctx.getUser().getId();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String path = exchange.getRequestURI().getPath();

        if (path.matches(".*/api/folders/\\d+/?$")) {
            Integer id = extractIdFromPath(path, "/api/folders");
            if (id == null) {
                sendError(exchange, 400, "Invalid folder ID.");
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

        if ("/api/folders".equals(path) || "/api/folders/".equals(path)) {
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
        List<Folder> folders = folderDAO.getAllFolders(userId);
        Map<Integer, Integer> counts = folderDAO.getFolderNoteCounts(userId);

        List<Map<String, Object>> response = new ArrayList<>();
        for (Folder f : folders) {
            Map<String, Object> map = new HashMap<>();
            map.put("id", f.getId());
            map.put("name", f.getName());
            map.put("noteCount", counts.getOrDefault(f.getId(), 0));
            response.add(map);
        }

        sendJson(exchange, 200, response);
    }

    private void handleGetOne(HttpExchange exchange, int id, int userId) throws IOException {
        Folder folder = folderDAO.getFolderById(id, userId);
        if (folder == null) {
            sendError(exchange, 404, "Folder not found.");
            return;
        }
        sendJson(exchange, 200, folder);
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

        if (!json.has("name") || json.get("name").isJsonNull()) {
            sendError(exchange, 400, "Folder name is required.");
            return;
        }
        if (!json.get("name").isJsonPrimitive()
                || !json.get("name").getAsJsonPrimitive().isString()) {
            sendError(exchange, 400, "Folder name must be a string.");
            return;
        }

        String name = json.get("name").getAsString().trim();
        if (name.isEmpty()) {
            sendError(exchange, 400, "Folder name is required.");
            return;
        }
        if (name.length() > 100) {
            sendError(exchange, 400, "Folder name cannot exceed 100 characters.");
            return;
        }

        Folder created = folderDAO.createFolder(name, userId);
        if (created != null) {
            sendJson(exchange, 201, created);
        } else {
            sendError(exchange, 409, "A folder with that name already exists.");
        }
    }

    private void handleUpdate(HttpExchange exchange, int id, int userId) throws IOException {
        Folder existing = folderDAO.getFolderById(id, userId);
        if (existing == null) {
            sendError(exchange, 404, "Folder not found.");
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

        String name = json.has("name") && !json.get("name").isJsonNull()
                ? json.get("name").getAsString().trim() : "";
        if (name.isEmpty()) {
            sendError(exchange, 400, "Folder name cannot be empty.");
            return;
        }
        if (name.length() > 100) {
            sendError(exchange, 400, "Folder name cannot exceed 100 characters.");
            return;
        }

        boolean updated = folderDAO.updateFolder(id, name, userId);
        if (updated) {
            sendJson(exchange, 200, folderDAO.getFolderById(id, userId));
        } else {
            sendError(exchange, 409, "Folder name is already taken.");
        }
    }

    private void handleDelete(HttpExchange exchange, int id, int userId) throws IOException {
        Folder existing = folderDAO.getFolderById(id, userId);
        if (existing == null) {
            sendError(exchange, 404, "Folder not found.");
            return;
        }

        boolean deleted = folderDAO.deleteFolder(id, userId);
        if (deleted) {
            Map<String, Object> resp = new HashMap<>();
            resp.put("success", true);
            resp.put("message", "Folder deleted. Notes have been moved to unfiled.");
            sendJson(exchange, 200, resp);
        } else {
            sendError(exchange, 500, "Failed to delete folder.");
        }
    }
}
