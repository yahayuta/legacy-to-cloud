package example.legacy.orders.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Plain DriverManager access, the way many pre-cloud web apps were written.
 * The URL comes from the system property {@code legacy.db.url} or the variable LEGACY_DB_URL;
 * the default is an in-memory H2 database in Oracle mode that stands in for Oracle Database.
 */
public final class ConnectionFactory implements ConnectionProvider {

    public static final String DEFAULT_URL = "jdbc:h2:mem:legacy;MODE=Oracle;DB_CLOSE_DELAY=-1";

    private static final ConnectionFactory INSTANCE = new ConnectionFactory();

    static {
        // Inside Tomcat, DriverManager does not see drivers packaged in WEB-INF/lib on its own;
        // apps of this generation registered the driver by hand. Oracle's would be oracle.jdbc.OracleDriver.
        try {
            Class.forName("org.h2.Driver");
        } catch (ClassNotFoundException e) {
            // not packaged: the app is configured for another database
        }
    }

    private ConnectionFactory() {
    }

    public static ConnectionFactory getInstance() {
        return INSTANCE;
    }

    public static String url() {
        String url = System.getProperty("legacy.db.url");
        if (url == null || url.isEmpty()) {
            url = System.getenv("LEGACY_DB_URL");
        }
        return (url == null || url.isEmpty()) ? DEFAULT_URL : url;
    }

    @Override
    public Connection getConnection() throws SQLException {
        String user = System.getenv("LEGACY_DB_USER");
        String password = System.getenv("LEGACY_DB_PASSWORD");
        return DriverManager.getConnection(url(), user == null ? "sa" : user, password == null ? "" : password);
    }
}
