# Oracle to PostgreSQL: what changed and why

Each line is a decision made while reviewing `migration/converted/*-report.md`, and where it is
implemented. The point of writing them down: during the rehearsal, every difference that the
reconciliation or the behaviour comparison finds can be traced to one of these, or is a bug.

| Oracle (legacy) | PostgreSQL (modern) | Why it matters | Where |
|---|---|---|---|
| `DATE` | `TIMESTAMP(0)` | Oracle DATE has a time part. PostgreSQL DATE would silently drop it. | `V1__schema.sql` |
| `SYSDATE` | `LOCALTIMESTAMP(0)` | Same meaning: server local time, no fractions, no time zone. The task runs with `TZ=Asia/Tokyo`. | `V1__schema.sql`, `infra/aws/app.tf` |
| `NUMBER(9)`, `NUMBER(10)` | `INTEGER`, `BIGINT` | Integer arithmetic stays integer; amounts are whole yen. | `V1__schema.sql` |
| `VARCHAR2(n)` | `VARCHAR(n)` | PostgreSQL counts characters. With a byte-based Oracle column the limit can only grow. | `V1__schema.sql` |
| `''` is `NULL` | `NULL` (the app turns `''` into `NULL`) | One meaning for "no note", so data reconciles 1:1 and `IS NULL` queries keep working. Spaces stay, as in Oracle. | `OrderService.noteAsOracleStoredIt` |
| `CHAR(1)` status | `CHAR(1)` | Kept: values are single letters with a CHECK. The reconciliation ignores trailing spaces anyway. | `V1__schema.sql` |
| `seq.NEXTVAL FROM DUAL` | `nextval('order_no_seq')` | Same numbers on both sides; set above the last legacy number at cut-over. | `OrderRepository.nextOrderNo`, runbook 5.5 |
| `ROWNUM` paging in a nested query | `LIMIT / OFFSET` | ROWNUM is assigned before ORDER BY in the same block, which is why the legacy SQL needed two levels. | `OrderRepository.list` |
| comma join | `JOIN ... ON` | Readable, and the `(+)` outer joins of the month-end report must become `LEFT JOIN` anyway. | `OrderRepository` |
| `DECODE(status, ...)` | `AccountingCsv.statusLabel` | Labels are output, not data. Unknown values still print `不明` as before. | `AccountingCsv` |
| `TRUNC(total * 10 / 100)` | `Math.floorDiv(total * 10, 100)` | The accounting package expects truncated tax. Rounding half up would change 49.5 to 50 for a 495 yen order. | `AccountingCsv.tax` |
| `TO_DATE('... HH24:MI:SS')` in scripts | `TO_TIMESTAMP` | PostgreSQL `TO_DATE` drops the time. The converter flags every `TO_DATE`. | `V2__seed.sql` |
| CSV written by a servlet in Windows-31J | same bytes from Spring | The accounting import is not changed by this project. | `AccountingCsv`, `OrderController.export` |

## Not migrated

- The month-end report with `(+)` joins (`migration/legacy-queries.sql`) runs outside the web app.
  It is rewritten with `LEFT JOIN`, and note that a condition on the outer table (`o.status(+) <> 'C'`)
  must move into the `ON` clause, not the `WHERE` clause, or customers without orders disappear.
