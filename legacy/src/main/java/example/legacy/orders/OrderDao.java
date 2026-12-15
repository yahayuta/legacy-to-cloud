package example.legacy.orders;

import example.legacy.orders.db.ConnectionProvider;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Data access in the style of the time: hand-written Oracle SQL in strings.
 * NVL, DECODE, ROWNUM paging, SYSDATE and sequence.NEXTVAL are exactly the constructs
 * the migration has to find and rewrite (see migration/converted/report.md).
 */
public class OrderDao {

    static final String LIST_SQL =
        "SELECT * FROM ("
        + " SELECT a.*, ROWNUM AS rn FROM ("
        + "  SELECT o.order_no, TO_CHAR(o.order_date, 'YYYY/MM/DD HH24:MI') AS order_date,"
        + "         o.customer_code, c.customer_name, o.status, NVL(o.note, '-') AS note, o.total_amount"
        + "    FROM orders o, customers c"
        + "   WHERE o.customer_code = c.customer_code"
        + "   ORDER BY o.order_no DESC"
        + " ) a WHERE ROWNUM <= ?"
        + ") b WHERE rn > ?";

    static final String EXPORT_SQL =
        "SELECT o.order_no, TO_CHAR(o.order_date, 'YYYY/MM/DD') AS order_date, o.customer_code, c.customer_name,"
        + "       DECODE(o.status, 'N', '受付', 'S', '出荷済', 'C', '取消', '不明') AS status_label,"
        + "       NVL((SELECT SUM(l.quantity) FROM order_lines l WHERE l.order_no = o.order_no), 0) AS item_count,"
        + "       o.total_amount, TRUNC(o.total_amount * 10 / 100) AS tax"
        + "  FROM orders o, customers c"
        + " WHERE o.customer_code = c.customer_code"
        + " ORDER BY o.order_no";

    static final String NEXT_ORDER_NO_SQL = "SELECT order_no_seq.NEXTVAL FROM DUAL";

    static final String INSERT_ORDER_SQL =
        "INSERT INTO orders (order_no, customer_code, order_date, status, note, total_amount)"
        + " VALUES (?, ?, SYSDATE, 'N', ?, ?)";

    static final String INSERT_LINE_SQL =
        "INSERT INTO order_lines (order_no, line_no, product_code, quantity, unit_price) VALUES (?, ?, ?, ?, ?)";

    static final String CANCEL_SQL = "UPDATE orders SET status = 'C' WHERE order_no = ? AND status = 'N'";

    private final ConnectionProvider connections;

    public OrderDao(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<OrderSummary> list(int offset, int limit) throws SQLException {
        List<OrderSummary> rows = new ArrayList<OrderSummary>();
        try (Connection con = connections.getConnection();
             PreparedStatement ps = con.prepareStatement(LIST_SQL)) {
            ps.setInt(1, offset + limit);
            ps.setInt(2, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new OrderSummary(
                        rs.getLong("order_no"), rs.getString("order_date"), rs.getString("customer_code"),
                        rs.getString("customer_name"), rs.getString("status"), rs.getString("note"),
                        rs.getLong("total_amount")));
                }
            }
        }
        return rows;
    }

    /** Rows of the accounting CSV, in column order. */
    public List<String[]> exportRows() throws SQLException {
        List<String[]> rows = new ArrayList<String[]>();
        try (Connection con = connections.getConnection();
             PreparedStatement ps = con.prepareStatement(EXPORT_SQL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long total = rs.getLong("total_amount");
                long tax = rs.getLong("tax");
                rows.add(new String[] {
                    String.valueOf(rs.getLong("order_no")), rs.getString("order_date"), rs.getString("customer_code"),
                    rs.getString("customer_name"), rs.getString("status_label"),
                    String.valueOf(rs.getLong("item_count")), String.valueOf(total), String.valueOf(tax),
                    String.valueOf(total + tax)});
            }
        }
        return rows;
    }

    public long create(String customerCode, String note, List<LineInput> lines) throws SQLException, OrderException {
        if (lines.isEmpty()) {
            throw new OrderException("商品を1つ以上入力してください");
        }
        try (Connection con = connections.getConnection()) {
            con.setAutoCommit(false);
            try {
                if (!exists(con, "SELECT COUNT(*) FROM customers WHERE customer_code = ?", customerCode)) {
                    throw new OrderException("得意先コードが見つかりません: " + customerCode);
                }
                long[] prices = new long[lines.size()];
                long total = 0;
                for (int i = 0; i < lines.size(); i++) {
                    LineInput line = lines.get(i);
                    if (line.getQuantity() <= 0) {
                        throw new OrderException("数量は1以上で入力してください");
                    }
                    prices[i] = unitPrice(con, line.getProductCode());
                    total += prices[i] * line.getQuantity();
                }
                long orderNo = nextOrderNo(con);
                try (PreparedStatement ps = con.prepareStatement(INSERT_ORDER_SQL)) {
                    ps.setLong(1, orderNo);
                    ps.setString(2, customerCode);
                    ps.setString(3, note);
                    ps.setLong(4, total);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = con.prepareStatement(INSERT_LINE_SQL)) {
                    for (int i = 0; i < lines.size(); i++) {
                        ps.setLong(1, orderNo);
                        ps.setInt(2, i + 1);
                        ps.setString(3, lines.get(i).getProductCode());
                        ps.setInt(4, lines.get(i).getQuantity());
                        ps.setLong(5, prices[i]);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                con.commit();
                return orderNo;
            } catch (SQLException | OrderException | RuntimeException e) {
                con.rollback();
                throw e;
            }
        }
    }

    /** Cancels an order that has not shipped yet. Returns false when there was nothing to cancel. */
    public boolean cancel(long orderNo) throws SQLException {
        try (Connection con = connections.getConnection();
             PreparedStatement ps = con.prepareStatement(CANCEL_SQL)) {
            ps.setLong(1, orderNo);
            return ps.executeUpdate() == 1;
        }
    }

    private static boolean exists(Connection con, String sql, String key) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getLong(1) > 0;
            }
        }
    }

    private static long unitPrice(Connection con, String productCode) throws SQLException, OrderException {
        try (PreparedStatement ps = con.prepareStatement("SELECT unit_price FROM products WHERE product_code = ?")) {
            ps.setString(1, productCode);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new OrderException("商品コードが見つかりません: " + productCode);
                }
                return rs.getLong(1);
            }
        }
    }

    private static long nextOrderNo(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(NEXT_ORDER_NO_SQL);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }
}
