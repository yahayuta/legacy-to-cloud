from pathlib import Path

from migration_tools.sqlconv import convert, main, report_markdown

REPO = Path(__file__).resolve().parents[2]


def rules(result, kind):
    return [f.rule for f in result.findings if f.kind == kind]


def test_types_follow_the_meaning_of_the_oracle_column():
    sql = (
        "CREATE TABLE t (\n"
        "  a NUMBER(3) NOT NULL,\n  b NUMBER(9),\n  c NUMBER(12),\n  d NUMBER(20),\n"
        "  e NUMBER(10,2),\n  f NUMBER,\n  g VARCHAR2(30 CHAR),\n  h DATE DEFAULT SYSDATE NOT NULL,\n  i CLOB\n);"
    )
    out = convert(sql).sql
    assert "a SMALLINT NOT NULL" in out
    assert "b INTEGER" in out
    assert "c BIGINT" in out
    assert "d NUMERIC(20)" in out
    assert "e NUMERIC(10,2)" in out
    assert "f NUMERIC" in out
    assert "g VARCHAR(30)" in out
    assert "h TIMESTAMP(0) DEFAULT LOCALTIMESTAMP(0) NOT NULL" in out
    assert "i TEXT" in out


def test_functions_and_sequences_are_rewritten():
    out = convert("SELECT NVL(note, '-'), order_no_seq.NEXTVAL, SYSDATE FROM DUAL;").sql
    assert out == "SELECT COALESCE(note, '-'), nextval('order_no_seq'), LOCALTIMESTAMP(0);"


def test_sequence_options_that_do_not_exist_in_postgresql_are_dropped():
    out = convert("CREATE SEQUENCE s START WITH 1 INCREMENT BY 1 NOCACHE NOCYCLE;").sql
    assert out == "CREATE SEQUENCE s START WITH 1 INCREMENT BY 1 NO CYCLE;"


def test_strings_and_comments_are_never_touched():
    sql = "-- NVL and SYSDATE in a comment\nSELECT 'NVL(x) FROM DUAL', 'it''s' FROM t;"
    result = convert(sql)
    assert result.sql == sql
    assert result.findings == []


def test_query_dependent_constructs_are_reported_not_changed():
    sql = (
        "SELECT DECODE(status, 'N', 'new', 'other') FROM orders o, customers c\n"
        " WHERE c.code = o.code(+) AND ROWNUM <= 10\n"
        "   AND o.order_date >= TO_DATE('2026-11-01', 'YYYY-MM-DD');"
    )
    result = convert(sql)
    assert sorted(rules(result, "review")) == ["decode", "outer-join-plus", "rownum", "to-date"]
    assert "DECODE(" in result.sql and "(+)" in result.sql and "ROWNUM" in result.sql
    assert [f.line for f in result.needs_review if f.rule == "to-date"] == [3]


def test_empty_string_literal_is_reported_but_escaped_quote_is_not():
    result = convert("INSERT INTO t VALUES ('', 'it''s');")
    assert rules(result, "review") == ["empty-string"]


def test_the_legacy_schema_converts_to_the_committed_file():
    source = (REPO / "legacy/src/main/resources/db/schema.sql").read_text(encoding="utf-8")
    expected = (REPO / "migration/converted/schema.sql").read_text(encoding="utf-8")
    result = convert(source)
    assert result.sql == expected
    assert rules(result, "review") == ["char-type"]


def test_the_legacy_queries_list_every_hand_rewrite(tmp_path):
    out, report = tmp_path / "q.sql", tmp_path / "q.md"
    code = main(
        [str(REPO / "migration/legacy-queries.sql"), "-o", str(out), "--report", str(report), "--fail-on-review"]
    )
    assert code == 2
    text = report.read_text(encoding="utf-8")
    for rule in ("rownum", "decode", "outer-join-plus", "to-date", "trunc"):
        assert f"| {rule} |" in text
    assert "nextval('order_no_seq')" in out.read_text(encoding="utf-8")


def test_report_counts_both_kinds():
    text = report_markdown(convert("SELECT NVL(a, 0) FROM t WHERE ROWNUM = 1;"), "x.sql")
    assert "- Converted automatically: 1" in text
    assert "- Needs a person: 1" in text
