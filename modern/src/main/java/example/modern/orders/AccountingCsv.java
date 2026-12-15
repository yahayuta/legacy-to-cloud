package example.modern.orders;

import java.nio.charset.Charset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * The accounting CSV, byte for byte what the legacy export produced: same header, same
 * Windows-31J encoding, CRLF line ends, quotes only where needed, and tax truncated
 * (legacy: TRUNC(total_amount * 10 / 100)), not rounded.
 */
public final class AccountingCsv {

    public static final Charset CHARSET = Charset.forName("Windows-31J");
    public static final List<String> HEADER =
        List.of("受注番号", "受注日", "得意先コード", "得意先名", "状態", "商品点数", "税抜金額", "消費税", "税込金額");

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    private AccountingCsv() {
    }

    /** 10% consumption tax, truncated like the legacy SQL. */
    public static long tax(long amountExcludingTax) {
        return Math.floorDiv(amountExcludingTax * 10, 100);
    }

    /** The legacy DECODE(status, 'N', '受付', 'S', '出荷済', 'C', '取消', '不明'). */
    public static String statusLabel(String status) {
        if (status == null) {
            return "不明";
        }
        return switch (status) {
            case "N" -> "受付";
            case "S" -> "出荷済";
            case "C" -> "取消";
            default -> "不明";
        };
    }

    public static List<String> cells(ExportRow row) {
        long tax = tax(row.totalAmount());
        return List.of(
            String.valueOf(row.orderNo()), row.orderDate().format(DATE), row.customerCode(), row.customerName(),
            statusLabel(row.status()), String.valueOf(row.itemCount()), String.valueOf(row.totalAmount()),
            String.valueOf(tax), String.valueOf(row.totalAmount() + tax));
    }

    public static String write(List<ExportRow> rows) {
        StringBuilder out = new StringBuilder();
        line(out, HEADER);
        for (ExportRow row : rows) {
            line(out, cells(row));
        }
        return out.toString();
    }

    public static byte[] bytes(List<ExportRow> rows) {
        return write(rows).getBytes(CHARSET);
    }

    private static void line(StringBuilder out, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(quote(cells.get(i)));
        }
        out.append("\r\n");
    }

    static String quote(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }
}
