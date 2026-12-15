import json
import threading
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import parse_qs

import pytest

from migration_tools.behavior import compare_csv, main, run

HEADER = "受注番号,受注日,状態,税抜金額,消費税\r\n"


def serve(routes):
    """A tiny HTTP server. routes: {(method, path): (status, body bytes, headers)}; requests are recorded."""
    seen = []

    class Handler(BaseHTTPRequestHandler):
        def _reply(self):
            length = int(self.headers.get("Content-Length") or 0)
            body = self.rfile.read(length) if length else b""
            seen.append((self.command, self.path, body))
            status, payload, headers = routes.get((self.command, self.path), (404, b"", {}))
            self.send_response(status)
            for k, v in headers.items():
                self.send_header(k, v)
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)

        do_GET = do_POST = _reply

        def log_message(self, *args):
            pass

    server = HTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    return server, f"http://127.0.0.1:{server.server_port}", seen


@pytest.fixture
def systems():
    started = []

    def start(legacy_routes, modern_routes):
        legacy = serve(legacy_routes)
        modern = serve(modern_routes)
        started.extend([legacy[0], modern[0]])
        return legacy, modern

    yield start
    for server in started:
        server.shutdown()


def csv_bytes(rows):
    return (HEADER + "".join(r + "\r\n" for r in rows)).encode("cp932")


def test_identical_csv_has_no_differences():
    text = HEADER + "100001,2026/11/02,出荷済,4950,495\r\n"
    assert compare_csv(text, text) == []


def test_differences_are_named_by_key_and_column():
    old = HEADER + "100001,2026/11/02,出荷済,4950,495\r\n100002,2026/11/02,受付,495,49\r\n"
    new = HEADER + "100001,2026/11/02,出荷済,4950,495\r\n100002,2026/11/02,受付,495,50\r\n100003,x,y,1,0\r\n"
    assert compare_csv(old, new) == [
        "受注番号 100003: only in modern",
        "受注番号 100002: 消費税 '49' -> '50'",
    ]


def test_ignored_columns_and_row_order():
    old = HEADER + "1,a,x,1,0\r\n2,a,x,1,0\r\n"
    new = HEADER + "2,b,x,1,0\r\n1,b,x,1,0\r\n"
    assert compare_csv(old, new, ignore=["受注日"]) == ["same rows, different order"]


def test_a_scenario_sends_each_side_its_own_request_and_compares_the_output(systems):
    rows = ["100001,2026/11/02,出荷済,4950,495", "100002,2026/11/02,受付,495,49"]
    (_, legacy_url, legacy_seen), (_, modern_url, modern_seen) = systems(
        {
            ("POST", "/orders/new"): (302, b"", {"Location": "/orders?created=100013"}),
            ("GET", "/export/orders.csv"): (200, csv_bytes(rows), {}),
        },
        {
            ("POST", "/api/orders"): (201, b'{"orderNo":100013}', {}),
            ("GET", "/api/exports/orders.csv"): (200, csv_bytes(rows), {}),
        },
    )
    scenario = {
        "steps": [
            {
                "name": "register",
                "request": {
                    "legacy": {
                        "method": "POST",
                        "path": "/orders/new",
                        "form": {"customer_code": "C0003", "product_code": ["P-001", "P-004"]},
                        "expect_status": 302,
                    },
                    "modern": {
                        "method": "POST",
                        "path": "/api/orders",
                        "json": {"customerCode": "C0003"},
                        "expect_status": 201,
                    },
                },
            },
            {
                "name": "csv",
                "compare": {
                    "legacy": {"path": "/export/orders.csv"},
                    "modern": {"path": "/api/exports/orders.csv"},
                    "encoding": "cp932",
                },
            },
        ]
    }
    results = run(scenario, {"legacy": legacy_url, "modern": modern_url})
    assert [r.ok for r in results] == [True, True]
    # the redirect was checked, not followed
    assert [s[1] for s in legacy_seen] == ["/orders/new", "/export/orders.csv"]
    assert parse_qs(legacy_seen[0][2].decode())["product_code"] == ["P-001", "P-004"]
    assert json.loads(modern_seen[0][2]) == {"customerCode": "C0003"}


def test_a_wrong_status_or_a_different_csv_fails_the_run(systems, tmp_path):
    (_, legacy_url, _), (_, modern_url, _) = systems(
        {
            ("GET", "/export/orders.csv"): (200, csv_bytes(["100002,2026/11/02,受付,495,49"]), {}),
            ("POST", "/orders/cancel"): (302, b"", {"Location": "/orders"}),
        },
        {
            ("GET", "/api/exports/orders.csv"): (200, csv_bytes(["100002,2026/11/02,受付,495,50"]), {}),
            ("POST", "/api/orders/100001/cancel"): (200, b"", {}),
        },
    )
    scenario = tmp_path / "s.json"
    scenario.write_text(
        json.dumps(
            {
                "steps": [
                    {
                        "name": "shipped orders cannot be cancelled",
                        "request": {
                            "legacy": {
                                "method": "POST",
                                "path": "/orders/cancel",
                                "form": {"order_no": "100001"},
                                "expect_status": 302,
                            },
                            "modern": {"method": "POST", "path": "/api/orders/100001/cancel", "expect_status": 409},
                        },
                    },
                    {
                        "name": "csv",
                        "compare": {
                            "legacy": {"path": "/export/orders.csv"},
                            "modern": {"path": "/api/exports/orders.csv"},
                            "encoding": "cp932",
                        },
                    },
                ]
            },
            ensure_ascii=False,
        ),
        encoding="utf-8",
    )
    report = tmp_path / "report.md"
    assert main([str(scenario), "--legacy", legacy_url, "--modern", modern_url, "--report", str(report)]) == 1
    text = report.read_text(encoding="utf-8")
    assert "modern: expected 409, got 200" in text
    assert "受注番号 100002: 消費税 '49' -> '50'" in text
