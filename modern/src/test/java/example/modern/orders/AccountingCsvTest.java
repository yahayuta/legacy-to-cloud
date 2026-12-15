package example.modern.orders;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class AccountingCsvTest {

    @Test
    void taxIsTruncatedLikeTheLegacySql() {
        assertThat(AccountingCsv.tax(495)).isEqualTo(49);   // 49.5 -> 49, HALF_UP would give 50
        assertThat(AccountingCsv.tax(4950)).isEqualTo(495);
        assertThat(AccountingCsv.tax(3465)).isEqualTo(346); // 346.5 -> 346
        assertThat(AccountingCsv.tax(0)).isZero();
    }

    @Test
    void statusLabelsFollowTheLegacyDecode() {
        assertThat(AccountingCsv.statusLabel("N")).isEqualTo("受付");
        assertThat(AccountingCsv.statusLabel("S")).isEqualTo("出荷済");
        assertThat(AccountingCsv.statusLabel("C")).isEqualTo("取消");
        assertThat(AccountingCsv.statusLabel("X")).isEqualTo("不明");
        assertThat(AccountingCsv.statusLabel(null)).isEqualTo("不明");
    }

    @Test
    void writesTheSameBytesAsTheLegacyExport() {
        ExportRow row = new ExportRow(100007, LocalDate.of(2026, 11, 6), "C0006", "はなみずき, 本店", "S", 4, 5500);
        String csv = AccountingCsv.write(List.of(row));
        assertThat(csv).isEqualTo(
            "受注番号,受注日,得意先コード,得意先名,状態,商品点数,税抜金額,消費税,税込金額\r\n"
            + "100007,2026/11/06,C0006,\"はなみずき, 本店\",出荷済,4,5500,550,6050\r\n");
        assertThat(AccountingCsv.bytes(List.of(row))).isEqualTo(csv.getBytes(AccountingCsv.CHARSET));
        assertThat(AccountingCsv.quote("\"至急\"")).isEqualTo("\"\"\"至急\"\"\"");
    }

    @Test
    void emptyNoteBecomesNullButSpacesStayLikeOracle() {
        assertThat(OrderService.noteAsOracleStoredIt("")).isNull();
        assertThat(OrderService.noteAsOracleStoredIt(null)).isNull();
        assertThat(OrderService.noteAsOracleStoredIt(" ")).isEqualTo(" ");
        assertThat(OrderService.noteAsOracleStoredIt("至急")).isEqualTo("至急");
    }
}
