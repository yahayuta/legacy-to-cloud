package example.modern.orders;

/** The request cannot become an order (unknown customer or product, no lines, bad quantity). */
public class OrderRejectedException extends RuntimeException {

    public OrderRejectedException(String message) {
        super(message);
    }
}
