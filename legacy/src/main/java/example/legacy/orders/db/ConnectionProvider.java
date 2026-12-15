package example.legacy.orders.db;

import java.sql.Connection;
import java.sql.SQLException;

/** Hands out JDBC connections. The servlets use {@link ConnectionFactory}; tests pass their own. */
public interface ConnectionProvider {
    Connection getConnection() throws SQLException;
}
