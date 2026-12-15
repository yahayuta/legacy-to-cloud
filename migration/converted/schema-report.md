# Conversion report: legacy/src/main/resources/db/schema.sql

- Converted automatically: 18
- Needs a person: 1

## Needs a person

| Line | Rule | SQL | What to do |
|---|---|---|---|
| 22 | char-type | `status         CHAR(1)       DEFAULT 'N' NOT NULL,` | CHAR(n) pads with spaces and comparison rules differ; compare values after trimming. |

## Converted

| Line | Rule | Was |
|---|---|---|
| 5 | varchar2 | `VARCHAR2(10)` |
| 6 | varchar2 | `VARCHAR2(100)` |
| 7 | varchar2 | `VARCHAR2(10)` |
| 12 | varchar2 | `VARCHAR2(20)` |
| 13 | varchar2 | `VARCHAR2(100)` |
| 14 | number | `NUMBER(9)` |
| 19 | number | `NUMBER(10)` |
| 20 | varchar2 | `VARCHAR2(10)` |
| 21 | date-type | `DATE` |
| 21 | sysdate | `SYSDATE` |
| 23 | varchar2 | `VARCHAR2(200)` |
| 24 | number | `NUMBER(11)` |
| 31 | number | `NUMBER(10)` |
| 32 | number | `NUMBER(3)` |
| 33 | varchar2 | `VARCHAR2(20)` |
| 34 | number | `NUMBER(5)` |
| 35 | number | `NUMBER(9)` |
| 41 | nocache | `NOCACHE` |
