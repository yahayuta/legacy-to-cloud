# Migration runbook

How the order system moves from the on-premises Java web app on Oracle to Spring Boot on AWS
(ECS Fargate and RDS PostgreSQL). The rule behind every step: **we switch only after the numbers
and the behaviour have been shown to be the same**, and we always know how to go back.

The system, its data and its users are invented; the steps are the ones a real migration of this
size needs.

## 0. Roles and the go/no-go owner

| Role | Who | Decides / does |
|---|---|---|
| Migration lead | engineering | runs the plan, the rehearsals and the cut-over |
| Business owner | order desk | accepts the rehearsal results, gives the final go |
| Accounting | finance | confirms the accounting CSV of the rehearsal matches |
| Operations | infrastructure | network, DNS, backups, monitoring |

The go/no-go decision is the business owner's, on the evidence of section 4. Nobody switches on
"it looked fine".

## 1. Inventory

1. List every way data enters and leaves the system: screens, the accounting CSV, batch jobs,
   reports run from SQL clients, other systems reading the database directly.
2. Collect all SQL in one place. For this app: `migration/legacy-queries.sql` (the DAO plus a
   month-end report that lives outside the app).
3. Agree on what must stay **byte for byte** the same. Here: the accounting CSV (header, Windows-31J,
   CRLF, truncated tax), because the accounting package imports it unchanged.

## 2. Schema and SQL conversion

```
cd tools
python -m migration_tools.sqlconv ../legacy/src/main/resources/db/schema.sql \
  -o ../migration/converted/schema.sql --report ../migration/converted/schema-report.md
python -m migration_tools.sqlconv ../migration/legacy-queries.sql \
  -o ../migration/converted/legacy-queries.sql --report ../migration/converted/legacy-queries-report.md
```

- Everything under "Needs a person" in the reports gets an owner and a decision, written down next
  to the code that implements it (see `modern/src/main/resources/db/migration/V1__schema.sql` and
  `docs/oracle-to-postgresql.md`).
- CI applies the converted schema to a real PostgreSQL, so a conversion that does not run fails the build.

## 3. Rehearsals (at least two, on a copy of production data)

Each rehearsal is the cut-over without the switch, timed.

1. Freeze a copy of production (export or snapshot) and note the time.
2. Load it into a fresh RDS (AWS DMS full load, or export/import for small systems).
3. **Reconcile the data**:
   ```
   python -m migration_tools.reconcile --source oracle://orders@onprem-db:1521/ORDERS \
     --target postgresql://orders@<rds-endpoint>/orders --config ../migration/reconcile.json \
     --report reconcile.md
   ```
   Row counts, money and quantity sums and every row must match. Type-only differences ('' vs
   NULL, CHAR padding, 1650 vs 1650.00) are normalised; anything else is a finding.
4. **Compare the behaviour**: start both systems on the same data and run
   ```
   python -m migration_tools.behavior ../scenarios/cutover-rehearsal.json \
     --legacy http://legacy.internal:8080 --modern http://<new-url> --report behavior.md
   ```
   CI runs this scenario on every commit.
5. Accounting imports both CSV files into a test company and confirms the totals.
6. Record the duration of each step. The cut-over window is the sum plus a margin, and it must
   fit inside the time the business can stop taking orders.

A rehearsal passes only when steps 3-5 show no differences. Every difference is fixed in code
and the rehearsal is repeated; we do not "explain away" a difference on cut-over day.

## 4. Go/no-go (the day before)

- [ ] Last rehearsal: reconcile OK on all tables, behaviour comparison OK on all steps
- [ ] Accounting confirmed the rehearsal CSV
- [ ] Rollback was practised in a rehearsal and its duration is known
- [ ] Backups: final Oracle export scheduled, RDS automated backups on, deletion protection on
- [ ] Monitoring: health check, error rate and logs visible for the new system
- [ ] Users told when the order screens stop and when they are back
- [ ] Business owner says go

## 5. Cut-over

| # | Step | Check before moving on |
|---|---|---|
| 1 | Stop order entry on the legacy screens (maintenance page) | no new rows in `orders` for 5 minutes |
| 2 | Final export / last DMS sync from Oracle | DMS shows no pending changes |
| 3 | Reconcile (section 3, step 3) | all tables OK |
| 4 | Behaviour comparison on read-only steps (both CSV compares) | OK |
| 5 | Set `order_no_seq` above the highest legacy order number | `SELECT last_value FROM order_no_seq` |
| 6 | Switch DNS / the load balancer to the new system | the new URL serves the order list |
| 7 | Business owner enters one real order and cancels it | both visible in the CSV |
| 8 | Announce the end of the maintenance | |

Steps 1-5 are the point of no return check: **if any of them fails, go back (section 6) and
reopen the legacy system.** The legacy database is not touched during the cut-over.

## 6. Rollback

- Before step 6: reopen the legacy screens. Nothing was written to the new system.
- After step 6 (within the agreed window, for example the first business day): switch DNS back,
  copy the orders created in the new system back to Oracle (the reverse export is prepared and
  practised in a rehearsal), and reconcile in the reverse direction (`--source` new, `--target` old). This is why the new
  system keeps the same order numbers and the same meaning for every column.
- After the window: no rollback; problems are fixed forward.

## 7. After the cut-over

- Keep the legacy database read-only for one month-end close, then archive it.
- Remove the temporary network path from on-premises to RDS (`onprem_cidr` in Terraform).
- Retire the batch jobs and SQL clients found in the inventory, one by one, on the new database.
