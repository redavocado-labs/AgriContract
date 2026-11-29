# Report 5.1 (#521): a workbook row may only say Passed or Failed when it traces to a test that ran. fill_report.py
# (the LibreOffice rebuild) traces only the sheets of data_nhl*.py; the other services are traced on the committed
# workbook by update_51_traced.py and update_51_rounds.py (Excel), which this rebuild cannot reproduce. Rather than
# fall back to a default "Passed" for them, the rebuild refuses to start.


def untraced_services(modules):
    """Services with at least one sheet whose rows fill_report.py cannot trace to an executed test."""
    return sorted({m["module"] for m in modules if not m.get("traced")})


def refusal(modules):
    """The message fill_report.py stops with, or None when every sheet is traced."""
    services = untraced_services(modules)
    if not services:
        return None
    return (
        "fill_report.py would write a default Passed for the sheets of: " + ", ".join(services) + ".\n"
        "Since #521 every Passed/Failed must trace to a real run, and these services are traced on the committed\n"
        "workbook only, by Excel. Do not rebuild it with this script; update it in place instead:\n"
        "  python update_51_traced.py trace_<service> results/unit-round3-<service> "
        "../../docs/reports/Report-5.1_Unit_Test.xlsx\n"
        "  python update_51_rounds.py ../../docs/reports/Report-5.1_Unit_Test.xlsx\n"
        "or teach this script to read trace_<service>.py and its results/unit-round3-* run first."
    )
