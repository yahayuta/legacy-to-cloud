package example.legacy.orders;

/** One product line typed on the entry screen. */
public class LineInput {

    private final String productCode;
    private final int quantity;

    public LineInput(String productCode, int quantity) {
        this.productCode = productCode;
        this.quantity = quantity;
    }

    public String getProductCode() {
        return productCode;
    }

    public int getQuantity() {
        return quantity;
    }
}
