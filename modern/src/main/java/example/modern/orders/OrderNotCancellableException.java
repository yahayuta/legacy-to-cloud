package example.modern.orders;

/** The order exists but has already shipped or been cancelled. */
public class OrderNotCancellableException extends RuntimeException {

    public OrderNotCancellableException(long orderNo) {
        super("order " + orderNo + " cannot be cancelled");
    }
}
