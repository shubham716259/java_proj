import com.sun.net.httpserver.HttpServer;
import dao.*;
import handler.*;
import service.*;
import util.DBConnection;
import util.MigrationRunner;

import java.io.FileInputStream;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Properties;
import java.util.concurrent.Executors;

/**
 * Main application entrypoint for Personal Knowledge Base and Smart Notes.
 * Runs non-destructive database migrations, exposes the authenticated REST API,
 * and serves the React SPA build when FRONTEND_DIST_DIR (or frontend/dist) is present.
 */
public class Main {

    public static void main(String[] args) {
        System.out.println("Starting Smart Notes backend...");

        try (Connection conn = DBConnection.getConnection()) {
            System.out.println("Database connected successfully to MySQL.");
            MigrationRunner.runMigrations();
        } catch (Exception e) {
            System.err.println("Warning: Could not connect to MySQL: " + e.getMessage());
            System.err.println("Configure DB_URL, DB_USER, DB_PASSWORD env vars or config.properties.");
        }

        int port = resolvePort();

        try {
            // DAOs
            UserDAO userDAO = new UserDAO();
            SessionDAO sessionDAO = new SessionDAO();
            FolderDAO folderDAO = new FolderDAO();
            TagDAO tagDAO = new TagDAO();
            AttachmentDAO attachmentDAO = new AttachmentDAO();
            NoteDAO noteDAO = new NoteDAO();

            // Services
            PasswordService passwordService = new PasswordService();
            HtmlSanitizerService sanitizerService = new HtmlSanitizerService();
            SearchService searchService = new SearchService();
            SuggestionService suggestionService = new SuggestionService();
            AttachmentStorage attachmentStorage = AttachmentStorageFactory.createFromEnv();
            SummaryProvider summaryProvider = SummaryProviderFactory.createFromEnv();

            // Handlers
            AuthHandler authHandler = new AuthHandler(userDAO, sessionDAO, passwordService);
            AttachmentHandler attachmentHandler = new AttachmentHandler(
                    attachmentDAO, noteDAO, attachmentStorage, sessionDAO, userDAO, passwordService
            );
            NoteHandler noteHandler = new NoteHandler(
                    noteDAO, folderDAO, tagDAO, searchService, suggestionService,
                    sanitizerService, summaryProvider, attachmentStorage, attachmentHandler,
                    sessionDAO, userDAO, passwordService
            );
            FolderHandler folderHandler = new FolderHandler(folderDAO, sessionDAO, userDAO, passwordService);
            TagHandler tagHandler = new TagHandler(tagDAO, sessionDAO, userDAO, passwordService);
            SyncHandler syncHandler = new SyncHandler(
                    noteDAO, folderDAO, tagDAO, attachmentStorage, summaryProvider,
                    attachmentHandler.getMaxBytes(), sessionDAO, userDAO, passwordService
            );

            Path distDir = StaticWebHandler.resolveDistDirectory();
            StaticWebHandler staticWebHandler = new StaticWebHandler(distDir);

            HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

            // API routes
            server.createContext("/api/auth/", authHandler);
            server.createContext("/api/notes", noteHandler);
            server.createContext("/api/folders", folderHandler);
            server.createContext("/api/tags", tagHandler);
            server.createContext("/api/attachments", attachmentHandler);
            server.createContext("/api/sync", syncHandler);
            server.createContext("/api/health", syncHandler);
            server.createContext("/api/capabilities", syncHandler);

            // Static React SPA + fallback
            server.createContext("/", staticWebHandler);

            server.setExecutor(Executors.newFixedThreadPool(10));
            server.start();

            System.out.println("Smart Notes server running at http://localhost:" + port + "/");
            System.out.println("  Attachment storage: " + attachmentStorage.getProviderName()
                    + " (configured=" + attachmentStorage.isConfigured() + ")");
            System.out.println("  AI summary service: " + summaryProvider.getProviderName()
                    + " (configured=" + summaryProvider.isConfigured() + ")");
            System.out.println("  Static frontend: " + (distDir != null ? distDir.toString() : "not bundled (API-only mode)"));
        } catch (Exception e) {
            System.err.println("Fatal: Server failed to start: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static int resolvePort() {
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.trim().isEmpty()) {
            try {
                return Integer.parseInt(envPort.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        String[] files = { "config.properties", "db.properties" };
        for (String f : files) {
            try (FileInputStream in = new FileInputStream(f)) {
                Properties props = new Properties();
                props.load(in);
                String p = props.getProperty("server.port");
                if (p != null) return Integer.parseInt(p.trim());
            } catch (Exception ignored) {
            }
        }
        return 8080;
    }
}
