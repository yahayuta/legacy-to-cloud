package example.modern.orders;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The legacy queries, rewritten by hand where the converter asked for it
 * (migration/converted/legacy-queries-report.md): ROWNUM paging became LIMIT/OFFSET,
 * the comma join an explicit JOIN, DECODE and TRUNC moved to {@link AccountingCsv}.
 */
@Repository
public class OrderRepository {

    private final JdbcClient jdbc;

    public OrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<OrderSummary> list(int offset, int limit) {
        return jdbc.sql("""
                SELECT o.order_no, o.order_date, o.customer_code, c.customer_name, o.status, o.note, o.total_amount
                  FROM orders o
                  JOIN customers c ON c.customer_code = o.customer_code
                 ORDER BY o.order_no DESC
                 LIMIT :limit OFFSET :offset
                """)
            .param("limit", limit)
            .param("offset", offset)
            .query((rs, n) -> new OrderSummary(
                rs.getLong("order_no"), rs.getTimestamp("order_date").toLocalDateTime(), rs.getString("customer_code"),
                rs.getString("customer_name"), rs.getString("status"), rs.getString("note"), rs.getLong("total_amount")))
            .list();
    }

    public List<ExportRow> exportRows() {
        return jdbc.sql("""
                SELECT o.order_no, o.order_date, o.customer_code, c.customer_name, o.status, o.total_amount,
                       COALESCE((SELECT SUM(l.quantity) FROM order_lines l WHERE l.order_no = o.order_no), 0) AS item_count
                  FROM orders o
                  JOIN customers c ON c.customer_code = o.customer_code
                 ORDER BY o.order_no
                """)
            .query((rs, n) -> new ExportRow(
                rs.getLong("order_no"), rs.getTimestamp("order_date").toLocalDateTime().toLocalDate(),
                rs.getString("customer_code"), rs.getString("customer_name"), rs.getString("status"),
                rs.getLong("item_count"), rs.getLong("total_amount")))
            .list();
    }

    public boolean customerExists(String customerCode) {
        return jdbc.sql("SELECT COUNT(*) FROM customers WHERE customer_code = :code")
            .param("code", customerCode)
            .query(Long.class)
            .single() > 0;
    }

    public Optional<Long> unitPrice(String productCode) {
        return jdbc.sql("SELECT unit_price FROM products WHERE product_code = :code")
            .param("code", productCode)
            .query(Long.class)
            .optional();
    }

    public long nextOrderNo() {
        return jdbc.sql("SELECT nextval('order_no_seq')").query(Long.class).single();
    }

    public void insertOrder(long orderNo, String customerCode, String note, long totalAmount) {
        jdbc.sql("""
                INSERT INTO orders (order_no, customer_code, status, note, total_amount)
                VALUES (:orderNo, :customerCode, 'N', :note, :totalAmount)
                """)
            .param("orderNo", orderNo)
            .param("customerCode", customerCode)
            .param("note", note)
            .param("totalAmount", totalAmount)
            .update();
    }

    public void insertLine(long orderNo, int lineNo, String productCode, int quantity, long unitPrice) {
        jdbc.sql("""
                INSERT INTO order_lines (order_no, line_no, product_code, quantity, unit_price)
                VALUES (:orderNo, :lineNo, :productCode, :quantity, :unitPrice)
                """)
            .param("orderNo", orderNo)
            .param("lineNo", lineNo)
            .param("productCode", productCode)
            .param("quantity", quantity)
            .param("unitPrice", unitPrice)
            .update();
    }

    /** Returns 1 when the order was open and is now cancelled. */
    public int cancel(long orderNo) {
        return jdbc.sql("UPDATE orders SET status = 'C' WHERE order_no = :orderNo AND status = 'N'")
            .param("orderNo", orderNo)
            .update();
    }

    public boolean exists(long orderNo) {
        return jdbc.sql("SELECT COUNT(*) FROM orders WHERE order_no = :orderNo")
            .param("orderNo", orderNo)
            .query(Long.class)
            .single() > 0;
    }
}
