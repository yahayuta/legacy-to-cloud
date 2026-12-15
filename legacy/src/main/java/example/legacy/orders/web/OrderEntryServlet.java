package example.legacy.orders.web;

import example.legacy.orders.LineInput;
import example.legacy.orders.OrderDao;
import example.legacy.orders.OrderException;
import example.legacy.orders.db.ConnectionFactory;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** GET shows the entry form; POST registers the order and redirects to the list (POST-redirect-GET). */
public class OrderEntryServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.getRequestDispatcher("/WEB-INF/jsp/entry.jsp").forward(req, resp);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String[] products = req.getParameterValues("product_code");
        String[] quantities = req.getParameterValues("quantity");
        List<LineInput> lines = new ArrayList<LineInput>();
        try {
            if (products != null && quantities != null) {
                for (int i = 0; i < products.length && i < quantities.length; i++) {
                    if (products[i] == null || products[i].trim().isEmpty()) {
                        continue;
                    }
                    int quantity;
                    try {
                        quantity = Integer.parseInt(quantities[i].trim());
                    } catch (NumberFormatException e) {
                        throw new OrderException("数量は数字で入力してください");
                    }
                    lines.add(new LineInput(products[i].trim(), quantity));
                }
            }
            String customer = req.getParameter("customer_code");
            long orderNo = new OrderDao(ConnectionFactory.getInstance())
                .create(customer == null ? "" : customer.trim(), req.getParameter("note"), lines);
            resp.sendRedirect(req.getContextPath() + "/orders?created=" + orderNo);
        } catch (OrderException e) {
            req.setAttribute("error", e.getMessage());
            resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            req.getRequestDispatcher("/WEB-INF/jsp/entry.jsp").forward(req, resp);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
