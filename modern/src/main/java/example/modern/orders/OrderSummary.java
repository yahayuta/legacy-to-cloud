package example.modern.orders;

import java.time.LocalDateTime;

public record OrderSummary(long orderNo, LocalDateTime orderDate, String customerCode, String customerName,
                           String status, String note, long totalAmount) {
}
