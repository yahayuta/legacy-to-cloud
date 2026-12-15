"""Run the same business scenario against the old and the new system and compare what comes out.

A scenario is a list of steps (JSON). A "request" step sends one request to each system and
checks the status code each is expected to return - the two systems may speak differently
(a form post and a redirect on one side, JSON and 201 on the other). A "compare" step fetches
an output from both and compares it: for CSV, cell by cell, keyed by the first column.

    python -m migration_tools.behavior scenarios/cutover-rehearsal.json \\
        --legacy http://localhost:8080 --modern http://localhost:8081 --report behavior.md

Exit code 0 means every step passed.
"""

from __future__ import annotations

import argparse
import csv
import io
import json
import sys
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

SIDES = ("legacy", "modern")


@dataclass
class StepResult:
    name: str
    ok: bool
    details: list[str] = field(default_factory=list)


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args: Any, **kwargs: Any) -> None:  # noqa: D401
        return None


_opener = urllib.request.build_opener(_NoRedirect)


def send(base: str, spec: dict[str, Any], timeout: float = 10.0) -> tuple[int, bytes, dict[str, str]]:
    method = spec.get("method", "GET").upper()
    url = base.rstrip("/") + spec["path"]
    data = None
    headers = dict(spec.get("headers", {}))
    if "form" in spec:
        data = urllib.parse.urlencode(spec["form"], doseq=True).encode("utf-8")
        headers.setdefault("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
    elif "json" in spec:
        data = json.dumps(spec["json"], ensure_ascii=False).encode("utf-8")
        headers.setdefault("Content-Type", "application/json")
    request = urllib.request.Request(url, data=data, method=method, headers=headers)
    try:
        with _opener.open(request, timeout=timeout) as response:
            return response.status, response.read(), dict(response.headers)
    except urllib.error.HTTPError as error:
        return error.code, error.read(), dict(error.headers or {})


def compare_csv(old: str, new: str, key_column: int = 0, ignore: list[str] | None = None) -> list[str]:
    """Differences between two CSV texts, as readable sentences. Empty when they match."""
    ignore = ignore or []
    old_rows = list(csv.reader(io.StringIO(old)))
    new_rows = list(csv.reader(io.StringIO(new)))
    if not old_rows or not new_rows:
        return ["one of the files is empty"]
    if old_rows[0] != new_rows[0]:
        return [f"header differs: {old_rows[0]} -> {new_rows[0]}"]
    header = old_rows[0]
    checked = [i for i, name in enumerate(header) if name not in ignore]
    old_by_key = {r[key_column]: r for r in old_rows[1:]}
    new_by_key = {r[key_column]: r for r in new_rows[1:]}
    problems: list[str] = []
    for key in old_by_key:
        if key not in new_by_key:
            problems.append(f"{header[key_column]} {key}: only in legacy")
    for key in new_by_key:
        if key not in old_by_key:
            problems.append(f"{header[key_column]} {key}: only in modern")
    for key, old_row in old_by_key.items():
        new_row = new_by_key.get(key)
        if new_row is None:
            continue
        if len(old_row) != len(new_row):
            problems.append(f"{header[key_column]} {key}: {len(old_row)} columns -> {len(new_row)} columns")
            continue
        for i in checked:
            if old_row[i] != new_row[i]:
                problems.append(f"{header[key_column]} {key}: {header[i]} {old_row[i]!r} -> {new_row[i]!r}")
    if not problems and [r[key_column] for r in old_rows[1:]] != [r[key_column] for r in new_rows[1:]]:
        problems.append("same rows, different order")
    return problems


def _text(body: bytes, encoding: str) -> str:
    return body.decode(encoding)


def run_step(step: dict[str, Any], bases: dict[str, str]) -> StepResult:
    name = step["name"]
    if "request" in step:
        details = []
        ok = True
        for side in SIDES:
            spec = step["request"][side]
            status, body, _ = send(bases[side], spec)
            expected = spec.get("expect_status", 200)
            if status != expected:
                ok = False
                details.append(f"{side}: expected {expected}, got {status} {body[:200]!r}")
        return StepResult(name, ok, details)

    if "compare" in step:
        spec = step["compare"]
        bodies = {}
        for side in SIDES:
            status, body, _ = send(bases[side], spec[side])
            if status != 200:
                return StepResult(name, False, [f"{side}: expected 200, got {status}"])
            bodies[side] = _text(body, spec.get("encoding", "utf-8"))
        if spec.get("format", "csv") == "csv":
            problems = compare_csv(
                bodies["legacy"], bodies["modern"], spec.get("key_column", 0), spec.get("ignore_columns")
            )
        else:
            problems = [] if bodies["legacy"] == bodies["modern"] else ["the responses differ"]
        return StepResult(name, not problems, problems)

    raise ValueError(f"step {name!r} has neither 'request' nor 'compare'")


def run(scenario: dict[str, Any], bases: dict[str, str]) -> list[StepResult]:
    return [run_step(step, bases) for step in scenario["steps"]]


def report_markdown(results: list[StepResult]) -> str:
    lines = ["# Behaviour comparison", "", "| # | Step | Result |", "|---|---|---|"]
    for i, r in enumerate(results, start=1):
        lines.append(f"| {i} | {r.name} | {'OK' if r.ok else 'NG'} |")
    for i, r in enumerate(results, start=1):
        if r.details:
            lines += ["", f"## {i}. {r.name}", ""] + [f"- {d}" for d in r.details]
    return "\n".join(lines) + "\n"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("scenario", type=Path)
    parser.add_argument("--legacy", required=True, help="base URL of the old system")
    parser.add_argument("--modern", required=True, help="base URL of the new system")
    parser.add_argument("--report", type=Path)
    args = parser.parse_args(argv)

    scenario = json.loads(args.scenario.read_text(encoding="utf-8"))
    results = run(scenario, {"legacy": args.legacy, "modern": args.modern})
    text = report_markdown(results)
    sys.stdout.write(text)
    if args.report:
        args.report.write_text(text, encoding="utf-8")
    return 0 if all(r.ok for r in results) else 1


if __name__ == "__main__":
    raise SystemExit(main())
