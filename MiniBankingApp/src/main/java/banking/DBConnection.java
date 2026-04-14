package banking;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * DBConnection — singleton JDBC connection helper.
 *
 * WHY ENVIRONMENT VARIABLES?
 * ---------------------------
 * If we hardcoded "localhost" and "secret" here, the app would only
 * work locally. By reading from env vars, the same JAR works everywhere:
 *
 *   Local dev  → DB_HOST=localhost
 *   Docker     → DB_HOST=mysql  (the docker-compose service name)
 *   Kubernetes → DB_HOST=mysql-service.banking.svc.cluster.local
 *
 * Kubernetes injects these via the Secret and Deployment yaml files.
 *
 * ENVIRONMENT VARIABLES READ:
 *   DB_HOST     → MySQL hostname     (default: localhost)
 *   DB_PORT     → MySQL port         (default: 3306)
 *   DB_NAME     → database name      (default: BANK)
 *   DB_USER     → MySQL username     (default: root)
 *   DB_PASSWORD → MySQL password     (default: secret)
 */
public class DBConnection {

    // We keep one shared connection for the whole app lifetime
    private static Connection conn;

    public static Connection get() {
        // If we already have a connection, reuse it
        if (conn != null) return conn;

        // Read config from environment, fall back to defaults
        String host = env("DB_HOST",     "localhost");
        String port = env("DB_PORT",     "3306");
        String name = env("DB_NAME",     "BANK");
        String user = env("DB_USER",     "root");
        String pass = env("DB_PASSWORD", "secret");

        // JDBC URL format: jdbc:mysql://host:port/database?options
        // useSSL=false          → no SSL in local/dev environments
        // allowPublicKeyRetrieval=true → needed for MySQL 8 auth
        // serverTimezone=UTC    → avoid timezone mismatch errors
        String url = String.format(
            "jdbc:mysql://%s:%s/%s?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
            host, port, name
        );

        try {
            // Load the MySQL JDBC driver class into memory
            Class.forName("com.mysql.cj.jdbc.Driver");

            // Actually open the connection
            conn = DriverManager.getConnection(url, user, pass);
            System.out.println("[DB] Connected to " + url);

        } catch (ClassNotFoundException | SQLException e) {
            System.err.println("[DB] Connection failed: " + e.getMessage());
            // Throw so the app crashes early with a clear error
            // rather than failing mysteriously later
            throw new RuntimeException(e);
        }

        return conn;
    }

    // Helper — reads an env var, returns fallback if not set
    private static String env(String key, String fallback) {
        String v = System.getenv(key);
        return (v != null && !v.isBlank()) ? v : fallback;
    }
}