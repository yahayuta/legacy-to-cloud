package example.legacy.orders;

/** A business error shown to the user on the screen (unknown customer, no lines, and so on). */
public class OrderException extends Exception {

    private static final long serialVersionUID = 1L;

    public OrderException(String message) {
        super(message);
    }
}
