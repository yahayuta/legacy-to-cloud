<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="ja">
<head><meta charset="UTF-8"><title>新規受注</title></head>
<body>
<h1>新規受注</h1>
<% if (request.getAttribute("error") != null) { %>
<p style="color: red"><%= request.getAttribute("error").toString().replace("<", "&lt;") %></p>
<% } %>
<form method="post" action="<%= request.getContextPath() %>/orders/new">
  <p>得意先コード <input name="customer_code" size="10"></p>
  <p>備考 <input name="note" size="40"></p>
  <table>
    <tr><th>商品コード</th><th>数量</th></tr>
<% for (int i = 0; i < 3; i++) { %>
    <tr><td><input name="product_code" size="10"></td><td><input name="quantity" size="4"></td></tr>
<% } %>
  </table>
  <p><input type="submit" value="登録"></p>
</form>
<p><a href="<%= request.getContextPath() %>/orders">一覧へ戻る</a></p>
</body>
</html>
