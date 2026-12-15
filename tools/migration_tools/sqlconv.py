"""Convert Oracle SQL to PostgreSQL, and list what a person still has to look at.

The converter only rewrites what has one safe meaning in PostgreSQL (VARCHAR2, NUMBER(p),
NVL, SYSDATE, sequence.NEXTVAL, FROM DUAL, ...). Constructs whose meaning depends on the
query - DECODE, ROWNUM, the (+) outer join, TO_DATE, CHAR padding, '' as NULL - are left as
they are and reported with their line number, so nothing is changed silently.

    python -m migration_tools.sqlconv schema.sql -o converted.sql --report report.md
"""

from __future__ import annotations

import argparse
import re
import sys
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class Finding:
    line: int
    kind: str  # "converted" or "review"
    rule: str
    text: str
    advice: str


@dataclass
class Result:
    sql: str
    findings: list[Finding]

    @property
    def needs_review(self) -> list[Finding]:
        return [f for f in self.findings if f.kind == "review"]


_STRING = re.compile(r"'(?:[^']|'')*'")
_COMMENT = re.compile(r"--[^\n]*")


def _mask(sql: str) -> tuple[str, list[str]]:
    """Replace comments and string literals by placeholders, so rules never touch them."""
    saved: list[str] = []

    def keep(match: re.Match[str]) -> str:
        saved.append(match.group(0))
        return f"\x00{len(saved) - 1}\x00" + "\n" * match.group(0).count("\n")

    masked = _COMMENT.sub(keep, sql)
    return _STRING.sub(keep, masked), saved


def _restore(masked: str, saved: list[str]) -> str:
    def put_back(match: re.Match[str]) -> str:
        original = saved[int(match.group(1))]
        return original + match.group(2)[original.count("\n") :]

    return re.sub(r"\x00(\d+)\x00(\n*)", put_back, masked)


def _line_of(text: str, pos: int) -> int:
    return text.count("\n", 0, pos) + 1


def _number_type(precision: int, scale: int | None) -> str:
    if scale not in (None, 0):
        return f"NUMERIC({precision},{scale})"
    if precision <= 4:
        return "SMALLINT"
    if precision <= 9:
        return "INTEGER"
    if precision <= 18:
        return "BIGINT"
    return f"NUMERIC({precision})"


# (rule id, pattern, replacement or callable, advice)
_CONVERSIONS: list[tuple[str, re.Pattern[str], object, str]] = [
    (
        "varchar2",
        re.compile(r"\bN?VARCHAR2\s*\(\s*(\d+)\s*(?:BYTE|CHAR)?\s*\)", re.I),
        lambda m: f"VARCHAR({m.group(1)})",
        "PostgreSQL counts characters, Oracle VARCHAR2(n) often counts bytes: the limit can only grow.",
    ),
    (
        "number",
        re.compile(r"\bNUMBER\s*\(\s*(\d+)\s*(?:,\s*(\d+)\s*)?\)", re.I),
        lambda m: _number_type(int(m.group(1)), int(m.group(2)) if m.group(2) else None),
        "Integer NUMBER(p) becomes the smallest integer type that holds p digits.",
    ),
    ("number-bare", re.compile(r"\bNUMBER\b(?!\s*\()", re.I), "NUMERIC", "NUMBER without precision becomes NUMERIC."),
    (
        "date-type",
        re.compile(r"(?<=\w)(\s+)DATE\b(?=\s*(?:DEFAULT|NOT|NULL|,|\)|$))", re.I | re.M),
        lambda m: f"{m.group(1)}TIMESTAMP(0)",
        "Oracle DATE has a time part: it becomes TIMESTAMP(0), not DATE.",
    ),
    ("clob", re.compile(r"\bCLOB\b", re.I), "TEXT", "CLOB becomes TEXT."),
    ("blob", re.compile(r"\bBLOB\b", re.I), "BYTEA", "BLOB becomes BYTEA."),
    (
        "sysdate",
        re.compile(r"\bSYSDATE\b", re.I),
        "LOCALTIMESTAMP(0)",
        "SYSDATE is the database server's local time without a time zone.",
    ),
    ("systimestamp", re.compile(r"\bSYSTIMESTAMP\b", re.I), "CURRENT_TIMESTAMP", "SYSTIMESTAMP has a time zone."),
    ("nvl", re.compile(r"\bNVL\s*\(", re.I), "COALESCE(", "NVL(a, b) is COALESCE(a, b)."),
    (
        "nextval",
        re.compile(r"\b(\w+)\.NEXTVAL\b", re.I),
        lambda m: f"nextval('{m.group(1).lower()}')",
        "sequence.NEXTVAL is nextval('sequence').",
    ),
    (
        "currval",
        re.compile(r"\b(\w+)\.CURRVAL\b", re.I),
        lambda m: f"currval('{m.group(1).lower()}')",
        "sequence.CURRVAL is currval('sequence').",
    ),
    ("dual", re.compile(r"\s+FROM\s+DUAL\b", re.I), "", "PostgreSQL needs no FROM DUAL."),
    ("minus", re.compile(r"\bMINUS\b", re.I), "EXCEPT", "MINUS is EXCEPT."),
    ("nocache", re.compile(r"\s+(?:NOCACHE|NOORDER)\b", re.I), "", "Sequence cache options do not apply."),
    ("nocycle", re.compile(r"\bNOCYCLE\b", re.I), "NO CYCLE", "NOCYCLE is NO CYCLE."),
    ("tablespace", re.compile(r"\s+TABLESPACE\s+\w+", re.I), "", "Storage clauses are decided again on the new side."),
]

_REVIEWS: list[tuple[str, re.Pattern[str], str]] = [
    (
        "decode",
        re.compile(r"\bDECODE\s*\(", re.I),
        "Rewrite as CASE WHEN. DECODE treats NULL = NULL as a match, CASE x WHEN does not.",
    ),
    (
        "rownum",
        re.compile(r"\bROWNUM\b", re.I),
        "Use LIMIT/OFFSET or row_number(). ROWNUM is assigned before ORDER BY in the same query block.",
    ),
    ("outer-join-plus", re.compile(r"\(\+\)"), "Rewrite as LEFT/RIGHT JOIN ... ON."),
    (
        "to-date",
        re.compile(r"\bTO_DATE\s*\(", re.I),
        "PostgreSQL TO_DATE returns a date without the time: use TO_TIMESTAMP when the format has a time.",
    ),
    (
        "trunc",
        re.compile(r"\bTRUNC\s*\(", re.I),
        "TRUNC means different things for numbers and dates; check which one is meant.",
    ),
    (
        "char-type",
        re.compile(r"\bCHAR\s*\(\s*\d+\s*\)", re.I),
        "CHAR(n) pads with spaces and comparison rules differ; compare values after trimming.",
    ),
    ("empty-string", re.compile(r"''"), "Oracle stores '' as NULL. Decide whether the new system keeps that meaning."),
    ("connect-by", re.compile(r"\bCONNECT\s+BY\b", re.I), "Rewrite as WITH RECURSIVE."),
    ("merge", re.compile(r"\bMERGE\s+INTO\b", re.I), "Check MERGE semantics or use INSERT ... ON CONFLICT."),
]


def convert(sql: str) -> Result:
    masked, saved = _mask(sql)
    original_lines = sql.splitlines()
    findings: list[Finding] = []

    for rule, pattern, advice in _REVIEWS:
        # '' only shows up inside string literals, so look for it in the original text
        haystack = sql if rule == "empty-string" else masked
        for m in pattern.finditer(haystack):
            if rule == "empty-string" and not _is_empty_literal(sql, m.start()):
                continue
            line = _line_of(haystack, m.start())
            findings.append(Finding(line, "review", rule, original_lines[line - 1].strip(), advice))

    for rule, pattern, replacement, advice in _CONVERSIONS:
        for m in pattern.finditer(masked):
            findings.append(Finding(_line_of(masked, m.start()), "converted", rule, m.group(0).strip(), advice))
        masked = pattern.sub(replacement, masked)  # type: ignore[arg-type]

    findings.sort(key=lambda f: (f.line, f.kind, f.rule))
    return Result(_restore(masked, saved), findings)


def _is_empty_literal(sql: str, pos: int) -> bool:
    """True for a literal '' (not the escaped quote inside 'it''s')."""
    before = sql[pos - 1] if pos > 0 else " "
    after = sql[pos + 2] if pos + 2 < len(sql) else " "
    return before != "'" and not before.isalnum() and after != "'" and not after.isalnum()


def report_markdown(result: Result, source: str) -> str:
    lines = [f"# Conversion report: {source}", ""]
    review = result.needs_review
    converted = [f for f in result.findings if f.kind == "converted"]
    lines.append(f"- Converted automatically: {len(converted)}")
    lines.append(f"- Needs a person: {len(review)}")
    lines.append("")
    if review:
        lines += ["## Needs a person", "", "| Line | Rule | SQL | What to do |", "|---|---|---|---|"]
        for f in review:
            lines.append(f"| {f.line} | {f.rule} | `{_cell(f.text)}` | {f.advice} |")
        lines.append("")
    if converted:
        lines += ["## Converted", "", "| Line | Rule | Was |", "|---|---|---|"]
        for f in converted:
            lines.append(f"| {f.line} | {f.rule} | `{_cell(f.text)}` |")
        lines.append("")
    return "\n".join(lines)


def _cell(text: str) -> str:
    return text.replace("|", "\\|").replace("`", "'")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("source", type=Path)
    parser.add_argument("-o", "--output", type=Path, help="converted SQL (default: stdout)")
    parser.add_argument("--report", type=Path, help="write a Markdown report of every finding")
    parser.add_argument("--fail-on-review", action="store_true", help="exit 2 when anything needs a person")
    args = parser.parse_args(argv)

    result = convert(args.source.read_text(encoding="utf-8"))
    if args.output:
        args.output.write_text(result.sql, encoding="utf-8")
    else:
        sys.stdout.write(result.sql)
    if args.report:
        args.report.write_text(report_markdown(result, args.source.as_posix()), encoding="utf-8")
    print(
        f"converted {sum(f.kind == 'converted' for f in result.findings)}, needs review {len(result.needs_review)}",
        file=sys.stderr,
    )
    return 2 if args.fail_on_review and result.needs_review else 0


if __name__ == "__main__":
    raise SystemExit(main())
