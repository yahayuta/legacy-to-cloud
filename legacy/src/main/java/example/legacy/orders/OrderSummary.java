package example.legacy.orders;

/** One row of the order list screen. */
public class OrderSummary {

    private final long orderNo;
    private final String orderDate;
    private final String customerCode;
    private final String customerName;
    private final String status;
    private final String note;
    private final long totalAmount;

    public OrderSummary(long orderNo, String orderDate, String customerCode, String customerName,
                        String status, String note, long totalAmount) {
        this.orderNo = orderNo;
        this.orderDate = orderDate;
        this.customerCode = customerCode;
        this.customerName = customerName;
        this.status = status;
        this.note = note;
        this.totalAmount = totalAmount;
    }

    public long getOrderNo() {
        return orderNo;
    }

    public String getOrderDate() {
        return orderDate;
    }

    public String getCustomerCode() {
        return customerCode;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getStatus() {
        return status;
    }

    public String getNote() {
        return note;
    }

    public long getTotalAmount() {
        return totalAmount;
    }
}
