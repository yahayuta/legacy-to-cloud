package example.legacy.orders.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.StringWriter;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class CsvWriterTest {

    @Test
    void quotesOnlyWhereNeededAndEndsLinesWithCrlf() throws Exception {
        StringWriter out = new StringWriter();
        CsvWriter.write(out, Collections.singletonList(
            new String[] {"100007", "2026/11/06", "C0006", "はなみずき, 本店", "出荷済", "4", "5500", "550", "6050"}));
        assertEquals("受注番号,受注日,得意先コード,得意先名,状態,商品点数,税抜金額,消費税,税込金額\r\n"
            + "100007,2026/11/06,C0006,\"はなみずき, 本店\",出荷済,4,5500,550,6050\r\n", out.toString());
    }

    @Test
    void doublesQuotesInsideQuotedValues() {
        assertEquals("\"\"\"至急\"\"\"", CsvWriter.quote("\"至急\""));
        assertEquals("", CsvWriter.quote(null));
    }
}
