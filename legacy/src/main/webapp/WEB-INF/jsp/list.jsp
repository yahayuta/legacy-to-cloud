<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page import="java.util.List, example.legacy.orders.OrderSummary" %>
<%!
    private static String h(Object value) {
        if (value == null) {
            return "";
        }
        return value.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
%>
<%
    List<OrderSummary> orders = (List<OrderSummary>) request.getAttribute("orders");
    int pageNo = ((Integer) request.getAttribute("page")).intValue();
%>
<!DOCTYPE html>
<html lang="ja">
<head><meta charset="UTF-8"><title>受注一覧</title></head>
<body>
<h1>受注一覧</h1>
<p><a href="<%= request.getContextPath() %>/orders/new">新規受注</a> |
   <a href="<%= request.getContextPath() %>/export/orders.csv">会計用CSV</a></p>
<% if (request.getParameter("created") != null) { %><p>受注番号 <%= h(request.getParameter("created")) %> を登録しました。</p><% } %>
<% if (request.getParameter("cancelled") != null) { %><p>受注番号 <%= h(request.getParameter("cancelled")) %> を取り消しました。</p><% } %>
<% if (request.getParameter("not_cancelled") != null) { %><p>受注番号 <%= h(request.getParameter("not_cancelled")) %> は取り消せません（出荷済みか取消済み）。</p><% } %>
<table border="1">
  <tr><th>受注番号</th><th>受注日時</th><th>得意先</th><th>状態</th><th>備考</th><th>税抜金額</th><th></th></tr>
<% for (OrderSummary o : orders) { %>
  <tr>
    <td><%= o.getOrderNo() %></td>
    <td><%= h(o.getOrderDate()) %></td>
    <td><%= h(o.getCustomerCode()) %> <%= h(o.getCustomerName()) %></td>
    <td><%= h(o.getStatus()) %></td>
    <td><%= h(o.getNote()) %></td>
    <td align="right"><%= o.getTotalAmount() %></td>
    <td><% if ("N".equals(o.getStatus())) { %>
      <form method="post" action="<%= request.getContextPath() %>/orders/cancel">
        <input type="hidden" name="order_no" value="<%= o.getOrderNo() %>"><input type="submit" value="取消">
      </form><% } %></td>
  </tr>
<% } %>
</table>
<p>
<% if (pageNo > 1) { %><a href="?page=<%= pageNo - 1 %>">前へ</a><% } %>
<% if (orders.size() == 10) { %><a href="?page=<%= pageNo + 1 %>">次へ</a><% } %>
</p>
</body>
</html>
