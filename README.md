# legacy-to-cloud

Moving an on-premises Java web app on Oracle to Spring Boot and PostgreSQL on AWS, with the
tools that make the switch safe: **convert the SQL, reconcile the data, compare the behaviour,
and switch only when all three show no differences.**

The order system, the shop, its customers and every number are invented. Both the old and the
new system run locally and in CI, so every claim below is checked on each commit.

Stack: Java 11 Servlet/JSP (legacy) · Java 21 · Spring Boot 3.5 · PostgreSQL 16 · Flyway ·
Python 3.12 (migration tools) · Docker · Terraform (AWS ECS Fargate + RDS) · GitHub Actions

## What is in here

| Path | What |
|---|---|
| `legacy/` | The system before: Servlet/JSP, hand-written Oracle SQL (NVL, DECODE, ROWNUM paging, SYSDATE, sequences), an accounting CSV in Windows-31J. It runs on H2 in Oracle mode, so no Oracle licence is needed to try it. Plain servlets in the layout of the Struts era, without the end-of-life framework itself. |
| `modern/` | The system after: the same business rules on Spring Boot and PostgreSQL, a REST API in place of the screens, the same CSV byte for byte. |
| `tools/` | The migration tools (Python, no dependencies for the core): `sqlconv`, `reconcile`, `behavior`. |
| `migration/` | All legacy SQL in one file, the converter's output and reports, the reconciliation settings. |
| `scenarios/` | The rehearsal scenario that runs against both systems. |
| `infra/aws/` | Terraform for the target: ECS Fargate behind an ALB, RDS PostgreSQL in private subnets. |
| `docs/` | The [runbook](docs/runbook.md) (rehearsals, go/no-go, cut-over, rollback) and the [Oracle to PostgreSQL decisions](docs/oracle-to-postgresql.md). |

## The three tools

**1. `sqlconv`: convert what is safe, list what is not.**
Rewrites types and functions that have one meaning in PostgreSQL (VARCHAR2, NUMBER(p) to the
smallest integer type, DATE to TIMESTAMP(0), NVL, SYSDATE, `seq.NEXTVAL`, `FROM DUAL`, ...).
DECODE, ROWNUM, `(+)` joins, TO_DATE, TRUNC, CHAR padding and `''` are left alone and reported
with their line number. Strings and comments are never touched.

```
python -m migration_tools.sqlconv migration/legacy-queries.sql --report report.md
```

See [`migration/converted/legacy-queries-report.md`](migration/converted/legacy-queries-report.md):
6 conversions, 8 places that need a person.

**2. `reconcile`: compare the data table by table.**
Row counts, sums of money and quantity columns, and every row by key, after normalising the
differences that are only a matter of type (Oracle `''` is NULL, CHAR padding, `1650` vs
`1650.00`, timestamps to the second). Lists missing, extra and changed rows with the changed
columns. Works with Oracle (`oracledb`), PostgreSQL (`psycopg`) and SQLite; passwords come from
the environment, never from the command line.

**3. `behavior`: run the same scenario on both systems.**
Each step sends each system its own request (a form post and a redirect on one side, JSON and
201 on the other) and checks the expected status; compare steps fetch an output from both and
compare it cell by cell. The rehearsal scenario registers an order, rejects an unknown product,
cancels an open order, refuses to cancel a shipped one, and compares the accounting CSV before
and after.

## Run it

```
mvn -f legacy/pom.xml package && mvn -f modern/pom.xml package
docker compose up --build          # legacy on 8080, PostgreSQL, modern on 8081

pip install -e tools
python -m migration_tools.behavior scenarios/cutover-rehearsal.json \
  --legacy http://localhost:8080 --modern http://localhost:8081
```

Legacy screens: http://localhost:8080/orders. Modern API: `GET /api/orders`, `POST /api/orders`,
`POST /api/orders/{orderNo}/cancel`, `GET /api/exports/orders.csv`.

## Tests

| Where | What |
|---|---|
| `tools/tests` | 27 tests: conversion rules, strings and comments left alone, the committed conversion output is up to date; normalisation, missing/extra/changed rows and lost columns; scenario steps against local HTTP servers. |
| `legacy` | The DAO on H2 in Oracle mode: seed export with truncated tax, `''` stored as NULL, ROWNUM paging, order numbers from the sequence, rejected orders, cancel rules; CSV quoting. |
| `modern` | Tax, labels and CSV bytes; on PostgreSQL: the seed exports exactly the legacy CSV, create, reject without using up a number, cancel rules, paging. |
| CI `rehearsal` | Starts both systems (Tomcat 9 container and the Spring Boot jar) and runs the rehearsal scenario. |

CI also applies the converter's PostgreSQL schema to a real PostgreSQL, builds both Docker
images and validates the Terraform.

## AWS (infra/aws)

ECS Fargate behind an ALB, RDS PostgreSQL 16 in private subnets (encrypted, backups, deletion
protection), ECR and CloudWatch Logs. RDS creates the database password and keeps it in Secrets
Manager; the task reads it as a secret, so it never appears in variables or state. `onprem_cidr`
opens the database to the on-premises network for the data migration and is removed after the
cut-over.

It is a reference configuration: CI runs `terraform fmt -check` and `terraform validate`, but it
has not been applied. Tasks run in public subnets with a public IP instead of behind a NAT gateway
to keep a demo environment cheap; only the ALB can reach them.

## License

MIT
