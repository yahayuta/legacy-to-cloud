package example.legacy.orders.db;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Runs a classpath SQL file. Statements end with a semicolon at the end of a line; "--" lines are comments. */
public final class SqlScript {

    private SqlScript() {
    }

    public static List<String> read(String resource) throws IOException {
        InputStream in = SqlScript.class.getResourceAsStream(resource);
        if (in == null) {
            throw new IOException("not found on the classpath: " + resource);
        }
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("--")) {
                    continue;
                }
                current.append(line).append('\n');
                if (trimmed.endsWith(";")) {
                    String sql = current.toString().trim();
                    statements.add(sql.substring(0, sql.length() - 1));
                    current.setLength(0);
                }
            }
        }
        return statements;
    }

    public static void run(Connection connection, String resource) throws IOException, SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : read(resource)) {
                statement.execute(sql);
            }
        }
    }
}
