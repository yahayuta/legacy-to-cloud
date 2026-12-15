package example.legacy.orders;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import example.legacy.orders.db.ConnectionProvider;
import example.legacy.orders.db.SchemaInitializer;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OrderDaoTest {

    private ConnectionProvider connections;
    private OrderDao dao;

    @BeforeEach
    void setUp() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=Oracle;DB_CLOSE_DELAY=-1";
        connections = () -> DriverManager.getConnection(url, "sa", "");
        try (Connection con = connections.getConnection()) {
            SchemaInitializer.initialize(con);
        }
        dao = new OrderDao(connections);
    }

    @Test
    void exportsTheSeedDataWithTruncatedTax() throws Exception {
        List<String[]> rows = dao.exportRows();
        assertEquals(12, rows.size());
        assertArrayEquals(new String[] {"100001", "2026/11/02", "C0001", "かぐら酒店", "出荷済", "3", "4950", "495", "5445"},
            rows.get(0));
        // 495 yen * 10% = 49.5 -> 49: the legacy SQL truncates, and the new system has to do the same
        assertArrayEquals(new String[] {"100002", "2026/11/02", "C0002", "みなと屋", "受付", "1", "495", "49", "544"},
            rows.get(1));
        assertArrayEquals(new String[] {"100011", "2026/11/11", "C0004", "ゆきあかり", "取消", "2", "3960", "396", "4356"},
            rows.get(10));
    }

    @Test
    void storesAnEmptyNoteAsNullLikeOracle() throws Exception {
        try (Connection con = connections.getConnection();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM orders WHERE note IS NULL")) {
            rs.next();
            // 100001, 100005, 100007, 100008, 100010, 100011 have no note; 100002 and 100009 were inserted with ''
            assertEquals(8, rs.getInt(1));
        }
    }

    @Test
    void listsNewestFirstWithRownumPaging() throws Exception {
        List<OrderSummary> first = dao.list(0, 5);
        assertEquals(5, first.size());
        assertEquals(100012L, first.get(0).getOrderNo());
        assertEquals(100008L, first.get(4).getOrderNo());
        assertEquals("2026/11/12 12:34", first.get(0).getOrderDate());

        List<OrderSummary> third = dao.list(10, 5);
        assertEquals(2, third.size());
        assertEquals(100002L, third.get(0).getOrderNo());
        assertEquals("-", third.get(0).getNote());
    }

    @Test
    void createsAnOrderFromTheSequenceAndProductPrices() throws Exception {
        long orderNo = dao.create("C0003", "テスト", Arrays.asList(new LineInput("P-001", 2), new LineInput("P-004", 1)));
        assertEquals(100013L, orderNo);

        String[] last = dao.exportRows().get(12);
        assertArrayEquals(new String[] {"100013", last[1], "C0003", "こもれび商店", "受付", "3", "3795", "379", "4174"}, last);
    }

    @Test
    void rejectsUnknownCustomersAndProductsWithoutWritingAnything() throws Exception {
        assertThrows(OrderException.class,
            () -> dao.create("C9999", null, Collections.singletonList(new LineInput("P-001", 1))));
        assertThrows(OrderException.class,
            () -> dao.create("C0001", null, Collections.singletonList(new LineInput("P-999", 1))));
        assertThrows(OrderException.class, () -> dao.create("C0001", null, Collections.<LineInput>emptyList()));
        assertEquals(12, dao.exportRows().size());
        // the failed attempts did not use up order numbers before validation
        assertEquals(100013L, dao.create("C0001", null, Collections.singletonList(new LineInput("P-006", 1))));
    }

    @Test
    void cancelsOnlyOrdersThatHaveNotShipped() throws Exception {
        assertTrue(dao.cancel(100002L));
        assertFalse(dao.cancel(100002L));
        assertFalse(dao.cancel(100001L));
        assertEquals("取消", dao.exportRows().get(1)[4]);
        assertEquals("出荷済", dao.exportRows().get(0)[4]);
    }
}
