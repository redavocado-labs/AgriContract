"""python -m pytest -q tests/scripts/test_closed_day.py"""
import json
import subprocess
import sys
from datetime import date
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).parent))
from closed_day import closed_reason, needs_active_contract  # noqa: E402

API = Path(__file__).parents[1] / "api"
SUITES = ("BF03=e2e/bf03-signing-activation", "BF04=e2e/bf04-milestone-delivery-settlement", "Security=security")


@pytest.mark.parametrize("day, closed", [
    (date(2026, 12, 23), False), (date(2026, 11, 28), True), (date(2026, 11, 29), True), (date(2027, 1, 1), True)])
def test_weekends_and_holidays_are_closed(day, closed):
    assert bool(closed_reason("2026-09-02, 2027-01-01", day)) == closed


def test_runnable_leaves_out_only_the_settled_contract_cases():
    out = subprocess.run([sys.executable, Path(__file__).with_name("closed_day.py"), "runnable", API, "security"],
                         capture_output=True, text=True, check=True).stdout.split()
    left_out = {p.relative_to(API).as_posix() for p in (API / "security").rglob("*.bru")} - set(out)
    assert sorted(Path(p).name[:3] for p in left_out) == ["120", "130", "140", "150", "160"]


def report(tmp_path, *options):
    """A round where every case that can run on a closed day passed and the others were not run."""
    for suite in SUITES:
        name, folder = suite.split("=")
        cases = [f for f in (API / folder).rglob("*.bru") if not needs_active_contract(API, f)]
        results = [{"name": next(line.strip()[6:] for line in f.read_text().splitlines() if line.startswith("  name: ")),
                    "status": "pass", "response": {"status": 200}, "testResults": [{"status": "pass"}]} for f in cases]
        if results:
            (tmp_path / f"bruno-{name.lower()}.json").write_text(json.dumps([{"results": results}]))
        (tmp_path / f"queues-{name.lower()}.json").write_text('[{"name": "a.dlq", "messages": 0}]')
    code = subprocess.run([sys.executable, Path(__file__).with_name("report.py"), tmp_path, API, *options, *SUITES]).returncode
    return code, (tmp_path / "TESTING-ROUNDS.md").read_text()


def test_closed_day_records_the_skipped_cases_pending_with_the_reason(tmp_path):
    code, text = report(tmp_path, "--closed-day", "2026-11-28 is closed")
    assert code == 0
    assert "| Failed |" not in text.split("## Totals")[0]
    for case in ("BF03-070", "BF04-070", "SEC-130", "SEC-170"):
        row = next(line for line in text.splitlines() if f"| {case} |" in line)
        assert "| Pending | 2026-11-28 is closed |" in row


def test_business_day_without_bf04_results_still_fails(tmp_path):
    code, text = report(tmp_path)
    assert code == 1
    assert "| BF04-RUN |" in text
