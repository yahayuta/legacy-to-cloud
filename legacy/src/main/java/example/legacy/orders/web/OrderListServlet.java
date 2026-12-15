package example.legacy.orders.web;

import example.legacy.orders.OrderDao;
import example.legacy.orders.db.ConnectionFactory;
import java.io.IOException;
import java.sql.SQLException;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** GET /orders?page=N : the order list, 10 per page. */
public class OrderListServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    static final int PAGE_SIZE = 10;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        int page = 1;
        try {
            page = Math.max(1, Integer.parseInt(req.getParameter("page")));
        } catch (NumberFormatException e) {
            page = 1;
        }
        try {
            OrderDao dao = new OrderDao(ConnectionFactory.getInstance());
            req.setAttribute("orders", dao.list((page - 1) * PAGE_SIZE, PAGE_SIZE));
            req.setAttribute("page", Integer.valueOf(page));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
        req.getRequestDispatcher("/WEB-INF/jsp/list.jsp").forward(req, resp);
    }
}
