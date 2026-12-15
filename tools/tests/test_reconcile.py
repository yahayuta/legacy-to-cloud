import json
import sqlite3
from datetime import datetime
from decimal import Decimal

import pytest

from migration_tools.reconcile import TableConfig, compare_table, main, normalize, report_markdown, run

sqlite3.register_adapter(Decimal, str)

ORDERS = TableConfig("orders", ["order_no"], sums=["total_amount"])


def database(rows, *, extra_column=False):
    con = sqlite3.connect(":memory:")
    columns = "order_no INTEGER, status TEXT, note TEXT, total_amount NUMERIC, order_date TEXT"
    if extra_column:
        columns += ", created_by TEXT"
    con.execute(f"CREATE TABLE orders ({columns})")
    width = 6 if extra_column else 5
    con.executemany(f"INSERT INTO orders VALUES ({', '.join('?' * width)})", rows)
    return con


OLD = [
    (100001, "S", None, 4950, "2026-11-02 09:12:00"),
    (100002, "N", None, 495, "2026-11-02 14:40:00"),
    (100003, "S", "のし紙あり", 3630, "2026-11-03 10:05:00"),
]


@pytest.mark.parametrize(
    ("a", "b"),
    [
        ("", None),
        ("N   ", "N"),
        (1650, Decimal("1650.00")),
        (1650.0, 1650),
        (Decimal("-0.0"), 0),
        (datetime(2026, 11, 2, 9, 12, 0, 500000), datetime(2026, 11, 2, 9, 12, 0)),
        (True, 1),
    ],
)
def test_type_only_differences_are_the_same_value(a, b):
    assert normalize(a) == normalize(b)


def test_real_differences_stay_different():
    assert normalize(495) != normalize(494)
    assert normalize("N") != normalize("C")
    assert normalize(datetime(2026, 11, 2, 9, 12, 0)) != normalize(datetime(2026, 11, 2, 9, 12, 1))


def test_a_faithful_copy_matches_even_with_empty_strings_and_padding():
    new = [
        (100001, "S", "", 4950.0, "2026-11-02 09:12:00"),
        (100002, "N  ", None, Decimal("495.00"), "2026-11-02 14:40:00"),
        (100003, "S", "のし紙あり", 3630, "2026-11-03 10:05:00"),
    ]
    result = compare_table(database(OLD), database(new, extra_column=False), ORDERS)
    assert result.ok
    assert result.sums == {"total_amount": (Decimal(9075), Decimal(9075))}


def test_missing_extra_and_changed_rows_are_listed():
    new = [
        (100001, "S", None, 4950, "2026-11-02 09:12:00"),
        (100003, "S", "のし紙あり", 3600, "2026-11-03 10:05:00"),
        (100099, "N", None, 100, "2026-11-30 00:00:00"),
    ]
    result = compare_table(database(OLD), database(new), ORDERS)
    assert not result.ok
    assert result.missing_in_target == [("100002",)]
    assert result.extra_in_target == [("100099",)]
    assert result.different == [{"key": ("100003",), "columns": {"total_amount": ("3630", "3600")}}]
    text = report_markdown([result])
    assert "| orders | NG | 3 / 3 |" in text
    assert "Different (100003): total_amount: '3630' -> '3600'" in text


def test_a_column_lost_in_the_new_database_fails_but_a_new_column_does_not():
    added = compare_table(database(OLD), database([r + ("batch",) for r in OLD], extra_column=True), ORDERS)
    assert added.ok
    assert added.only_in_target_columns == ["created_by"]

    lost = compare_table(database([r + ("batch",) for r in OLD], extra_column=True), database(OLD), ORDERS)
    assert not lost.ok
    assert lost.only_in_source_columns == ["created_by"]


def test_command_line_exit_code_and_report(tmp_path):
    old_path, new_path = tmp_path / "old.db", tmp_path / "new.db"
    for path, rows in ((old_path, OLD), (new_path, OLD[:2])):
        con = sqlite3.connect(path)
        con.execute(
            "CREATE TABLE orders (order_no INTEGER, status TEXT, note TEXT, total_amount NUMERIC, order_date TEXT)"
        )
        con.executemany("INSERT INTO orders VALUES (?, ?, ?, ?, ?)", rows)
        con.commit()
        con.close()
    config = tmp_path / "config.json"
    config.write_text(json.dumps({"tables": [{"name": "orders", "key": ["order_no"], "sums": ["total_amount"]}]}))
    report = tmp_path / "report.md"

    assert (
        main(["--source", f"sqlite:///{old_path}", "--target", f"sqlite:///{old_path}", "--config", str(config)]) == 0
    )
    assert (
        main(
            [
                "--source",
                f"sqlite:///{old_path}",
                "--target",
                f"sqlite:///{new_path}",
                "--config",
                str(config),
                "--report",
                str(report),
            ]
        )
        == 1
    )
    assert "Missing in the new database: (100003)" in report.read_text(encoding="utf-8")


def test_run_checks_every_configured_table():
    results = run(database(OLD), database(OLD), [ORDERS, TableConfig("orders", ["order_no"], ignore=["note"])])
    assert [r.ok for r in results] == [True, True]
