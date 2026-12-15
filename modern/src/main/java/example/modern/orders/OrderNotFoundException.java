package example.modern.orders;

public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException(long orderNo) {
        super("order " + orderNo + " not found");
    }
}
