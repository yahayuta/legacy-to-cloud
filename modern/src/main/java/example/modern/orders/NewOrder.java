package example.modern.orders;

import java.util.List;

public record NewOrder(String customerCode, String note, List<Line> lines) {

    public record Line(String productCode, int quantity) {
    }
}
