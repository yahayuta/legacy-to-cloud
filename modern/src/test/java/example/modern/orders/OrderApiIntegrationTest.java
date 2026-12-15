package example.modern.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Runs against a real PostgreSQL with the Flyway schema and seed (CI starts one as a service).
 * The steps build on each other, so they run in order on one database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_URL", matches = ".+")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class OrderApiIntegrationTest {

    /** What legacy OrderExportServlet returns for the same seed data (see legacy OrderDaoTest). */
    static final String LEGACY_SEED_CSV =
        "受注番号,受注日,得意先コード,得意先名,状態,商品点数,税抜金額,消費税,税込金額\r\n"
        + "100001,2026/11/02,C0001,かぐら酒店,出荷済,3,4950,495,5445\r\n"
        + "100002,2026/11/02,C0002,みなと屋,受付,1,495,49,544\r\n"
        + "100003,2026/11/03,C0003,こもれび商店,出荷済,3,3630,363,3993\r\n"
        + "100004,2026/11/04,C0001,かぐら酒店,取消,1,2420,242,2662\r\n"
        + "100005,2026/11/05,C0004,ゆきあかり,出荷済,7,6765,676,7441\r\n"
        + "100006,2026/11/06,C0005,しおさい堂,受付,1,1980,198,2178\r\n"
        + "100007,2026/11/06,C0006,\"はなみずき, 本店\",出荷済,4,5500,550,6050\r\n"
        + "100008,2026/11/07,C0002,みなと屋,受付,3,3465,346,3811\r\n"
        + "100009,2026/11/09,C0003,こもれび商店,出荷済,7,3465,346,3811\r\n"
        + "100010,2026/11/10,C0005,しおさい堂,受付,6,14520,1452,15972\r\n"
        + "100011,2026/11/11,C0004,ゆきあかり,取消,2,3960,396,4356\r\n"
        + "100012,2026/11/12,C0001,かぐら酒店,受付,4,4290,429,4719\r\n";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    private String exportCsv() throws Exception {
        byte[] body = mvc.perform(get("/api/exports/orders.csv"))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", containsStringIgnoringCase("charset=windows-31j")))
            .andReturn().getResponse().getContentAsByteArray();
        return new String(body, AccountingCsv.CHARSET);
    }

    @Test
    @Order(1)
    void theSeedExportsExactlyLikeTheLegacySystem() throws Exception {
        assertThat(exportCsv()).isEqualTo(LEGACY_SEED_CSV);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM orders WHERE note IS NULL").query(Long.class).single()).isEqualTo(8L);
    }

    @Test
    @Order(2)
    void createsAnOrderFromTheSequenceAndProductPrices() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content("""
                {"customerCode": "C0003", "note": "", "lines": [
                  {"productCode": "P-001", "quantity": 2}, {"productCode": "P-004", "quantity": 1}]}
                """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.orderNo").value(100013));

        String last = exportCsv().lines().reduce((a, b) -> b).orElseThrow();
        assertThat(last).startsWith("100013,").endsWith(",C0003,こもれび商店,受付,3,3795,379,4174");
        assertThat(jdbc.sql("SELECT COUNT(*) FROM orders WHERE order_no = 100013 AND note IS NULL")
            .query(Long.class).single()).isEqualTo(1L);
    }

    @Test
    @Order(3)
    void rejectsBadOrdersWithoutUsingUpAnOrderNumber() throws Exception {
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerCode\": \"C9999\", \"lines\": [{\"productCode\": \"P-001\", \"quantity\": 1}]}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerCode\": \"C0001\", \"lines\": [{\"productCode\": \"P-999\", \"quantity\": 1}]}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerCode\": \"C0001\", \"lines\": []}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerCode\": \"C0001\", \"lines\": [{\"productCode\": \"P-006\", \"quantity\": 1}]}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.orderNo").value(100014));
    }

    @Test
    @Order(4)
    void cancelsOnlyOrdersThatHaveNotShipped() throws Exception {
        mvc.perform(post("/api/orders/100002/cancel")).andExpect(status().isOk());
        mvc.perform(post("/api/orders/100002/cancel")).andExpect(status().isConflict());
        mvc.perform(post("/api/orders/100001/cancel")).andExpect(status().isConflict());
        mvc.perform(post("/api/orders/999/cancel")).andExpect(status().isNotFound());
        assertThat(exportCsv()).contains("\r\n100002,2026/11/02,C0002,みなと屋,取消,1,495,49,544\r\n");
    }

    @Test
    @Order(5)
    void listsNewestFirstPageByPage() throws Exception {
        mvc.perform(get("/api/orders").param("page", "2").param("size", "5"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(5))
            .andExpect(jsonPath("$[0].orderNo").value(100009));
    }
}
