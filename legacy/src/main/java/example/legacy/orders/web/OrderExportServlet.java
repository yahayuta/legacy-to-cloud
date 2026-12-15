package example.legacy.orders.web;

import example.legacy.orders.OrderDao;
import example.legacy.orders.db.ConnectionFactory;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.sql.SQLException;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** GET /export/orders.csv : the CSV the accounting package imports every month, in Windows-31J. */
public class OrderExportServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    static final String CHARSET = "Windows-31J";

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        try {
            java.util.List<String[]> rows = new OrderDao(ConnectionFactory.getInstance()).exportRows();
            resp.setContentType("text/csv; charset=" + CHARSET);
            resp.setHeader("Content-Disposition", "attachment; filename=\"orders.csv\"");
            Writer out = new OutputStreamWriter(resp.getOutputStream(), CHARSET);
            CsvWriter.write(out, rows);
            out.flush();
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
