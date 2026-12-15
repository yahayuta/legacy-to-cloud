package example.modern.orders;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The screens of the legacy app become an API; the new front end is out of scope here. */
@RestController
@RequestMapping("/api")
public class OrderController {

    private final OrderService service;
    private final OrderRepository orders;

    public OrderController(OrderService service, OrderRepository orders) {
        this.service = service;
        this.orders = orders;
    }

    @GetMapping("/orders")
    public List<OrderSummary> list(@RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "10") int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        return orders.list((Math.max(page, 1) - 1) * safeSize, safeSize);
    }

    @PostMapping("/orders")
    public ResponseEntity<Map<String, Object>> create(@RequestBody NewOrder request) {
        long orderNo = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("orderNo", orderNo));
    }

    @PostMapping("/orders/{orderNo}/cancel")
    public Map<String, Object> cancel(@PathVariable long orderNo) {
        service.cancel(orderNo);
        return Map.of("orderNo", orderNo, "status", "C");
    }

    @GetMapping("/exports/orders.csv")
    public ResponseEntity<byte[]> export() {
        return ResponseEntity.ok()
            .header("Content-Type", "text/csv; charset=" + AccountingCsv.CHARSET.name())
            .header("Content-Disposition", "attachment; filename=\"orders.csv\"")
            .body(AccountingCsv.bytes(orders.exportRows()));
    }

    @ExceptionHandler(OrderRejectedException.class)
    ResponseEntity<Map<String, String>> rejected(OrderRejectedException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(OrderNotFoundException.class)
    ResponseEntity<Map<String, String>> notFound(OrderNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(OrderNotCancellableException.class)
    ResponseEntity<Map<String, String>> notCancellable(OrderNotCancellableException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }
}
