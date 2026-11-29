# #521: fill_report.py must never give a Report 5.1 row a default Passed. Run: python -m pytest -q test_report_guard.py
import os
import subprocess
import sys

import report_guard

HERE = os.path.dirname(os.path.abspath(__file__))


def test_untraced_services_are_listed_once_and_sorted():
    modules = [
        {"module": "pricing-service", "sheet": "A"},
        {"module": "contract-service", "sheet": "B"},
        {"module": "contract-service", "sheet": "C"},
        {"module": "user-service", "sheet": "D", "traced": True},
    ]
    assert report_guard.untraced_services(modules) == ["contract-service", "pricing-service"]


def test_every_sheet_traced_is_no_refusal():
    assert report_guard.refusal([{"module": "user-service", "sheet": "D", "traced": True}]) is None


def test_refusal_names_the_services_and_the_in_place_scripts():
    message = report_guard.refusal([{"module": "escrow-service", "sheet": "E"}])
    assert "escrow-service" in message
    assert "update_51_traced.py" in message
    assert "update_51_rounds.py" in message


def test_fill_report_stops_before_libreoffice_instead_of_writing_a_default_passed():
    # no soffice, no uno module and dummy paths: the guard must answer before any of them is needed
    run = subprocess.run([sys.executable, "fill_report.py", "in.xlsx", "out.xlsx", "backend", "jest"],
                         cwd=HERE, capture_output=True, text=True, encoding="utf-8")
    assert run.returncode == 1
    assert "default Passed" in run.stderr
    assert "contract-service" in run.stderr and "notification-service" in run.stderr
    # the traced services of data_nhl*.py are not refused
    assert "user-service" not in run.stderr.split("\n")[0]
    assert "ModuleNotFoundError" not in run.stderr
