package example.legacy.orders.web;

import java.io.IOException;
import java.io.Writer;
import java.util.List;

/** CSV the way the accounting package reads it: CRLF line ends, quotes only where needed. */
public final class CsvWriter {

    public static final String[] HEADER = {
        "受注番号", "受注日", "得意先コード", "得意先名", "状態", "商品点数", "税抜金額", "消費税", "税込金額"};

    private CsvWriter() {
    }

    public static void write(Writer out, List<String[]> rows) throws IOException {
        writeRow(out, HEADER);
        for (String[] row : rows) {
            writeRow(out, row);
        }
    }

    static void writeRow(Writer out, String[] row) throws IOException {
        for (int i = 0; i < row.length; i++) {
            if (i > 0) {
                out.write(',');
            }
            out.write(quote(row[i]));
        }
        out.write("\r\n");
    }

    static String quote(String value) {
        if (value == null) {
            return "";
        }
        if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }
}
