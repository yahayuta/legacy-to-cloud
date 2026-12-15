# Conversion report: migration/legacy-queries.sql

- Converted automatically: 6
- Needs a person: 8

## Needs a person

| Line | Rule | SQL | What to do |
|---|---|---|---|
| 7 | rownum | `SELECT a.*, ROWNUM AS rn FROM (` | Use LIMIT/OFFSET or row_number(). ROWNUM is assigned before ORDER BY in the same query block. |
| 13 | rownum | `) a WHERE ROWNUM <= :last_row` | Use LIMIT/OFFSET or row_number(). ROWNUM is assigned before ORDER BY in the same query block. |
| 18 | decode | `DECODE(o.status, 'N', '受付', 'S', '出荷済', 'C', '取消', '不明') AS status_label,` | Rewrite as CASE WHEN. DECODE treats NULL = NULL as a match, CASE x WHEN does not. |
| 20 | trunc | `o.total_amount, TRUNC(o.total_amount * 10 / 100) AS tax` | TRUNC means different things for numbers and dates; check which one is meant. |
| 38 | outer-join-plus | `WHERE c.customer_code = o.customer_code(+)` | Rewrite as LEFT/RIGHT JOIN ... ON. |
| 39 | outer-join-plus | `AND o.status(+) <> 'C'` | Rewrite as LEFT/RIGHT JOIN ... ON. |
| 40 | outer-join-plus | `AND o.order_date(+) >= TO_DATE(:month_start, 'YYYY-MM-DD')` | Rewrite as LEFT/RIGHT JOIN ... ON. |
| 40 | to-date | `AND o.order_date(+) >= TO_DATE(:month_start, 'YYYY-MM-DD')` | PostgreSQL TO_DATE returns a date without the time: use TO_TIMESTAMP when the format has a time. |

## Converted

| Line | Rule | Was |
|---|---|---|
| 9 | nvl | `NVL(` |
| 19 | nvl | `NVL(` |
| 26 | dual | `FROM DUAL` |
| 26 | nextval | `order_no_seq.NEXTVAL` |
| 30 | sysdate | `SYSDATE` |
| 36 | nvl | `NVL(` |
