-- The SQL of legacy/src/main/java/example/legacy/orders/OrderDao.java, collected in one file
-- so the converter can list what has to be rewritten by hand, plus one month-end report query
-- of the kind that usually lives in a batch job outside the web app.

-- OrderDao.LIST_SQL: order list, newest first, page by page
SELECT * FROM (
  SELECT a.*, ROWNUM AS rn FROM (
    SELECT o.order_no, TO_CHAR(o.order_date, 'YYYY/MM/DD HH24:MI') AS order_date,
           o.customer_code, c.customer_name, o.status, COALESCE(o.note, '-') AS note, o.total_amount
      FROM orders o, customers c
     WHERE o.customer_code = c.customer_code
     ORDER BY o.order_no DESC
  ) a WHERE ROWNUM <= :last_row
) b WHERE rn > :first_row;

-- OrderDao.EXPORT_SQL: accounting CSV
SELECT o.order_no, TO_CHAR(o.order_date, 'YYYY/MM/DD') AS order_date, o.customer_code, c.customer_name,
       DECODE(o.status, 'N', '受付', 'S', '出荷済', 'C', '取消', '不明') AS status_label,
       COALESCE((SELECT SUM(l.quantity) FROM order_lines l WHERE l.order_no = o.order_no), 0) AS item_count,
       o.total_amount, TRUNC(o.total_amount * 10 / 100) AS tax
  FROM orders o, customers c
 WHERE o.customer_code = c.customer_code
 ORDER BY o.order_no;

-- OrderDao.NEXT_ORDER_NO_SQL
SELECT nextval('order_no_seq');

-- OrderDao.INSERT_ORDER_SQL
INSERT INTO orders (order_no, customer_code, order_date, status, note, total_amount)
VALUES (:order_no, :customer_code, LOCALTIMESTAMP(0), 'N', :note, :total_amount);

-- OrderDao.CANCEL_SQL
UPDATE orders SET status = 'C' WHERE order_no = :order_no AND status = 'N';

-- Month-end report: sales by customer, including customers without orders
SELECT c.customer_code, c.customer_name, COALESCE(SUM(o.total_amount), 0) AS sales
  FROM customers c, orders o
 WHERE c.customer_code = o.customer_code(+)
   AND o.status(+) <> 'C'
   AND o.order_date(+) >= TO_DATE(:month_start, 'YYYY-MM-DD')
 GROUP BY c.customer_code, c.customer_name
 ORDER BY c.customer_code;
