package example.legacy.orders.web;

import example.legacy.orders.OrderDao;
import example.legacy.orders.db.ConnectionFactory;
import java.io.IOException;
import java.sql.SQLException;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** POST /orders/cancel?order_no=N : cancels an order that has not shipped. */
public class OrderCancelServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        long orderNo;
        try {
            orderNo = Long.parseLong(req.getParameter("order_no"));
        } catch (NumberFormatException e) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "order_no is required");
            return;
        }
        try {
            boolean cancelled = new OrderDao(ConnectionFactory.getInstance()).cancel(orderNo);
            resp.sendRedirect(req.getContextPath() + "/orders?" + (cancelled ? "cancelled=" : "not_cancelled=") + orderNo);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
