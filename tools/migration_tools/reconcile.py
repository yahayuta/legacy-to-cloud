"""Compare the data in the old and the new database, table by table, before switching over.

For each table it compares the row count, the sum of the money and quantity columns, and every
row by its key. Values are normalised first, so differences that are only a matter of type do
not hide the real ones:

- Oracle stores '' as NULL, so an empty string and NULL are the same
- CHAR(n) padding is ignored (trailing spaces)
- 1650, 1650.0 and Decimal('1650.00') are the same number
- timestamps are compared to the second (Oracle DATE has no fractions)

    python -m migration_tools.reconcile --source sqlite:///old.db --target postgresql://... \\
        --config migration/reconcile.json --report reconcile.md

Exit code 0 means every table matched, 1 means at least one did not.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import sqlite3
import sys
from collections.abc import Iterable
from dataclasses import dataclass, field
from datetime import date, datetime
from decimal import Decimal, InvalidOperation
from pathlib import Path
from typing import Any

MAX_EXAMPLES = 20


@dataclass
class TableConfig:
    name: str
    key: list[str]
    sums: list[str] = field(default_factory=list)
    ignore: list[str] = field(default_factory=list)


@dataclass
class TableResult:
    name: str
    source_count: int
    target_count: int
    sums: dict[str, tuple[Decimal, Decimal]]
    missing_in_target: list[tuple]
    extra_in_target: list[tuple]
    different: list[dict[str, Any]]
    only_in_source_columns: list[str]
    only_in_target_columns: list[str]
    different_count: int = 0
    missing_count: int = 0
    extra_count: int = 0

    @property
    def ok(self) -> bool:
        return (
            self.source_count == self.target_count
            and all(a == b for a, b in self.sums.values())
            and not self.missing_count
            and not self.extra_count
            and not self.different_count
            and not self.only_in_source_columns
        )


def normalize(value: Any) -> Any:
    """Bring a value from any of the drivers to one comparable form."""
    if value is None:
        return None
    if isinstance(value, bool):
        return normalize(int(value))
    if isinstance(value, str):
        stripped = value.rstrip(" ")
        return stripped if stripped else None
    if isinstance(value, (int, float, Decimal)):
        try:
            number = Decimal(str(value)).normalize()
        except InvalidOperation:
            return str(value)
        if number == 0:
            return "0"
        return format(number, "f")
    if isinstance(value, datetime):
        return value.replace(microsecond=0, tzinfo=None).isoformat(sep=" ")
    if isinstance(value, date):
        return datetime(value.year, value.month, value.day).isoformat(sep=" ")
    if isinstance(value, (bytes, bytearray, memoryview)):
        return bytes(value).hex()
    return str(value)


def row_hash(values: Iterable[Any]) -> str:
    payload = json.dumps(list(values), ensure_ascii=False, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def _read(connection: Any, table: TableConfig) -> tuple[list[str], dict[tuple, dict[str, Any]]]:
    cursor = connection.cursor()
    try:
        cursor.execute(f"SELECT * FROM {table.name}")  # table names come from the reviewed config file
        columns = [d[0].lower() for d in cursor.description]
        rows: dict[tuple, dict[str, Any]] = {}
        for raw in cursor.fetchall():
            record = {c: normalize(v) for c, v in zip(columns, raw, strict=True) if c not in table.ignore}
            rows[tuple(record[k] for k in table.key)] = record
    finally:
        cursor.close()
    return [c for c in columns if c not in table.ignore], rows


def _sum(rows: Iterable[dict[str, Any]], column: str) -> Decimal:
    return sum((Decimal(r[column]) for r in rows if r.get(column) is not None), Decimal(0))


def compare_table(source: Any, target: Any, table: TableConfig) -> TableResult:
    source_columns, source_rows = _read(source, table)
    target_columns, target_rows = _read(target, table)
    common = [c for c in source_columns if c in target_columns]

    missing = [k for k in source_rows if k not in target_rows]
    extra = [k for k in target_rows if k not in source_rows]
    different: list[dict[str, Any]] = []
    different_count = 0
    for key, old in source_rows.items():
        new = target_rows.get(key)
        if new is None:
            continue
        if row_hash(old[c] for c in common) == row_hash(new[c] for c in common):
            continue
        different_count += 1
        if len(different) < MAX_EXAMPLES:
            cells = {c: (old[c], new[c]) for c in common if old[c] != new[c]}
            different.append({"key": key, "columns": cells})

    sums = {c: (_sum(source_rows.values(), c), _sum(target_rows.values(), c)) for c in table.sums}
    return TableResult(
        name=table.name,
        source_count=len(source_rows),
        target_count=len(target_rows),
        sums=sums,
        missing_in_target=missing[:MAX_EXAMPLES],
        extra_in_target=extra[:MAX_EXAMPLES],
        different=different,
        only_in_source_columns=[c for c in source_columns if c not in target_columns],
        only_in_target_columns=[c for c in target_columns if c not in source_columns],
        different_count=different_count,
        missing_count=len(missing),
        extra_count=len(extra),
    )


def load_config(path: Path) -> list[TableConfig]:
    data = json.loads(path.read_text(encoding="utf-8"))
    return [
        TableConfig(t["name"], list(t["key"]), list(t.get("sums", [])), list(t.get("ignore", [])))
        for t in data["tables"]
    ]


def connect(spec: str) -> Any:
    """sqlite:///path, postgresql://user@host/db (psycopg) or oracle://user@host:port/service (oracledb).

    Passwords are never part of the spec: PGPASSWORD (or ~/.pgpass) and ORACLE_PASSWORD are read
    from the environment.
    """
    if spec.startswith("sqlite:///"):
        return sqlite3.connect(spec[len("sqlite:///") :])
    if spec.startswith(("postgresql://", "postgres://")):
        import psycopg  # optional: pip install "migration-tools[postgres]"

        return psycopg.connect(spec)
    if spec.startswith("oracle://"):
        import oracledb  # optional: pip install "migration-tools[oracle]"

        rest = spec[len("oracle://") :]
        user, _, dsn = rest.partition("@")
        return oracledb.connect(user=user, password=os.environ["ORACLE_PASSWORD"], dsn=dsn)
    raise ValueError(f"unsupported connection: {spec}")


def report_markdown(results: list[TableResult]) -> str:
    lines = [
        "# Reconciliation",
        "",
        "| Table | Result | Rows (old / new) | Sums | Missing | Extra | Different |",
        "|---|---|---|---|---|---|---|",
    ]
    for r in results:
        sums = ", ".join(f"{c} {a} / {b}" for c, (a, b) in r.sums.items()) or "-"
        lines.append(
            f"| {r.name} | {'OK' if r.ok else 'NG'} | {r.source_count} / {r.target_count} | {sums} "
            f"| {r.missing_count} | {r.extra_count} | {r.different_count} |"
        )
    for r in results:
        if r.ok:
            continue
        lines += ["", f"## {r.name}", ""]
        if r.only_in_source_columns:
            lines.append(f"- Columns missing in the new database: {', '.join(r.only_in_source_columns)}")
        if r.only_in_target_columns:
            lines.append(f"- Columns only in the new database (not compared): {', '.join(r.only_in_target_columns)}")
        for key in r.missing_in_target:
            lines.append(f"- Missing in the new database: {_key(key)}")
        for key in r.extra_in_target:
            lines.append(f"- Only in the new database: {_key(key)}")
        for d in r.different:
            cells = "; ".join(f"{c}: {a!r} -> {b!r}" for c, (a, b) in d["columns"].items())
            lines.append(f"- Different {_key(d['key'])}: {cells}")
    return "\n".join(lines) + "\n"


def _key(key: tuple) -> str:
    return "(" + ", ".join(str(k) for k in key) + ")"


def run(source: Any, target: Any, tables: list[TableConfig]) -> list[TableResult]:
    return [compare_table(source, target, t) for t in tables]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--source", required=True, help="the old database")
    parser.add_argument("--target", required=True, help="the new database")
    parser.add_argument("--config", required=True, type=Path, help="tables, keys and sum columns (JSON)")
    parser.add_argument("--report", type=Path, help="also write the Markdown report to this file")
    args = parser.parse_args(argv)

    source, target = connect(args.source), connect(args.target)
    try:
        results = run(source, target, load_config(args.config))
    finally:
        source.close()
        target.close()
    text = report_markdown(results)
    sys.stdout.write(text)
    if args.report:
        args.report.write_text(text, encoding="utf-8")
    return 0 if all(r.ok for r in results) else 1


if __name__ == "__main__":
    raise SystemExit(main())
