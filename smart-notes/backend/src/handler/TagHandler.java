package handler;

import com.sun.net.httpserver.HttpExchange;
import dao.SessionDAO;
import dao.TagDAO;
import dao.UserDAO;
import model.Tag;
import service.PasswordService;

import java.io.IOException;
import java.util.*;

/**
 * Authenticated, user-scoped REST Handler for Tag queries.
 */
public class TagHandler extends BaseHandler {

    private final TagDAO tagDAO;

    public TagHandler(TagDAO tagDAO, SessionDAO sessionDAO, UserDAO userDAO, PasswordService passwordService) {
        super(sessionDAO, userDAO, passwordService);
        this.tagDAO = tagDAO;
    }

    @Override
    protected void processRequest(HttpExchange exchange) throws Exception {
        AuthContext ctx = requireAuth(exchange);
        if (ctx == null) return;

        int userId = ctx.getUser().getId();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String path = exchange.getRequestURI().getPath();

        if ("GET".equals(method) && ("/api/tags".equals(path) || "/api/tags/".equals(path))) {
            List<Tag> tags = tagDAO.getAllTagsForUser(userId);
            Map<Integer, Integer> counts = tagDAO.getTagCountsForUser(userId);

            List<Map<String, Object>> response = new ArrayList<>();
            for (Tag t : tags) {
                Map<String, Object> map = new HashMap<>();
                map.put("id", t.getId());
                map.put("name", t.getName());
                map.put("count", counts.getOrDefault(t.getId(), 0));
                response.add(map);
            }

            sendJson(exchange, 200, response);
            return;
        }

        sendError(exchange, 404, "Endpoint not found.");
    }
}
