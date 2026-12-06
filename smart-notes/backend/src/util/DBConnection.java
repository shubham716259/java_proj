package util;

import java.io.FileInputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Database connection helper using pure JDBC.
 * Prioritizes environment variables (DB_URL, DB_USER, DB_PASSWORD) over local config files.
 */
public class DBConnection {

    private static String url;
    private static String user;
    private static String password;

    static {
        Properties props = new Properties();
        String[] candidateFiles = { "config.properties", "db.properties" };
        boolean loaded = false;
        for (String path : candidateFiles) {
            try (FileInputStream in = new FileInputStream(path)) {
                props.load(in);
                url = props.getProperty("db.url");
                user = props.getProperty("db.user");
                password = props.getProperty("db.password", "");
                loaded = true;
                break;
            } catch (IOException ignored) {
            }
        }
        if (!loaded) {
            System.out.println("Notice: No local properties file found; using environment variables.");
        }

        if (System.getenv("DB_URL") != null && !System.getenv("DB_URL").trim().isEmpty()) {
            String envUrl = System.getenv("DB_URL").trim();
            if (envUrl.startsWith("db.url=")) {
                envUrl = envUrl.substring("db.url=".length()).trim();
            }
            url = envUrl;
        }
        if (System.getenv("DB_USER") != null && !System.getenv("DB_USER").trim().isEmpty()) {
            user = System.getenv("DB_USER").trim();
        }
        if (System.getenv("DB_PASSWORD") != null) {
            password = System.getenv("DB_PASSWORD");
        }

        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            System.err.println("Error: MySQL JDBC Driver not found on classpath!");
        }
    }

    public static boolean isConfigured() {
        return url != null && !url.trim().isEmpty();
    }

    /**
     * Establishes a new database connection.
     * Callers must wrap this in a try-with-resources block.
     */
    public static Connection getConnection() throws SQLException {
        if (!isConfigured()) {
            throw new SQLException("Database URL is not configured. Set DB_URL or config.properties.");
        }
        return DriverManager.getConnection(url, user, password);
    }
}
