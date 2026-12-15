package example.modern.orders;

import java.time.LocalDate;

public record ExportRow(long orderNo, LocalDate orderDate, String customerCode, String customerName, String status,
                        long itemCount, long totalAmount) {
}
