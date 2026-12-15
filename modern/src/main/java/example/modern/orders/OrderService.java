package example.modern.orders;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderRepository orders;

    public OrderService(OrderRepository orders) {
        this.orders = orders;
    }

    /** Same checks and the same order of work as the legacy OrderDao.create. */
    @Transactional
    public long create(NewOrder request) {
        List<NewOrder.Line> lines = request.lines() == null ? List.of() : request.lines();
        if (lines.isEmpty()) {
            throw new OrderRejectedException("商品を1つ以上入力してください");
        }
        String customer = request.customerCode() == null ? "" : request.customerCode().trim();
        if (!orders.customerExists(customer)) {
            throw new OrderRejectedException("得意先コードが見つかりません: " + customer);
        }
        List<Long> prices = new ArrayList<>();
        long total = 0;
        for (NewOrder.Line line : lines) {
            if (line.quantity() <= 0) {
                throw new OrderRejectedException("数量は1以上で入力してください");
            }
            long price = orders.unitPrice(line.productCode())
                .orElseThrow(() -> new OrderRejectedException("商品コードが見つかりません: " + line.productCode()));
            prices.add(price);
            total += price * line.quantity();
        }
        long orderNo = orders.nextOrderNo();
        orders.insertOrder(orderNo, customer, noteAsOracleStoredIt(request.note()), total);
        for (int i = 0; i < lines.size(); i++) {
            orders.insertLine(orderNo, i + 1, lines.get(i).productCode(), lines.get(i).quantity(), prices.get(i));
        }
        return orderNo;
    }

    @Transactional
    public void cancel(long orderNo) {
        if (orders.cancel(orderNo) == 1) {
            return;
        }
        if (!orders.exists(orderNo)) {
            throw new OrderNotFoundException(orderNo);
        }
        throw new OrderNotCancellableException(orderNo);
    }

    /** Oracle stored '' as NULL. Keeping that keeps one meaning for "no note" (spaces stay, as in Oracle). */
    static String noteAsOracleStoredIt(String note) {
        return note == null || note.isEmpty() ? null : note;
    }
}
