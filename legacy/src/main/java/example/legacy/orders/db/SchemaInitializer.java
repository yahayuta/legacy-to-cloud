package example.legacy.orders.db;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;

/** Creates the demo schema and seed data when the app starts on the in-memory H2 database. */
public class SchemaInitializer implements ServletContextListener {

    @Override
    public void contextInitialized(ServletContextEvent event) {
        if (!ConnectionFactory.url().startsWith("jdbc:h2:mem:")) {
            return;
        }
        try (Connection connection = ConnectionFactory.getInstance().getConnection()) {
            initialize(connection);
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("could not create the demo database", e);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        // nothing to release: connections are opened per request
    }

    public static void initialize(Connection connection) throws IOException, SQLException {
        SqlScript.run(connection, "/db/schema.sql");
        SqlScript.run(connection, "/db/seed.sql");
    }
}
