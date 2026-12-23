# Add one whole-stack round to Report 5.2 (Bruno e2e sheets) or Report 5.3 (web client), after every 5 PRs.
# The first round whose columns are still empty on the sheets of the run is used; when all are full a "Round N" is
# added: three columns before "Defect IDs" and one line in the count table, so no earlier round is overwritten.
# LibreOffice UNO keeps charts, validation and comments, and moves the formulas along.
#
#   soffice --headless --invisible --norestore --accept="pipe,name=agcround;urp;" &
#   python3 add_round.py api results/e2e-20261223 ../../docs/reports/Report-5.2_Test_Report.xlsx /tmp/5.2.xlsx
#   python3 add_round.py ui  results/st-ui-20261223 ../../docs/reports/Report-5.3_System_Test_FRs.xlsx /tmp/5.3.xlsx
#
# The round folder holds run.json (date, tester, commit, run, note, defects: {case id: defect ids},
# replace: {old label: new label}) and, for "api", the files copied by import_e2e_round.py; for "ui", results.json from
# Playwright's JSON reporter. A Failed case without a defect in run.json, or a case of the run without a row (and the
# other way round), stops the script.
import glob
import json
import os
import re
import sys

import uno
from com.sun.star.beans import PropertyValue
from com.sun.star.table import CellAddress, CellRangeAddress

KIND, ROUND_DIR, SRC, OUT = sys.argv[1:5]
HERE = os.path.dirname(os.path.abspath(__file__))
ROUND_DIR = os.path.abspath(ROUND_DIR)
run = json.load(open(os.path.join(ROUND_DIR, "run.json"), encoding="utf-8"))
VALUES, FIRST_ROW, FIRST_ROUND_COL = 1 | 2 | 4 | 16, 11, 5  # clearContents flags; 0-based row 12, column F


def shorten(text, limit=300):
    text = " ".join(str(text).split())
    return text if len(text) <= limit else text[:limit] + "..."


def api_results():
    """case id -> (result, what was observed)"""
    responses = {}
    for path in sorted(glob.glob(os.path.join(ROUND_DIR, "bruno-*.json"))):
        def walk(node):
            if isinstance(node, list):
                for item in node:
                    walk(item)
            elif isinstance(node, dict):
                name = (node.get("test") or {}).get("filename") if isinstance(node.get("test"), dict) else None
                if name and isinstance(node.get("response"), dict):
                    responses[(os.path.basename(path), re.split(r"[\\/]", name)[-1][:3])] = node
                    return
                for item in node.values():
                    walk(item)
        walk(json.load(open(path, encoding="utf-8")))
    out = {}
    for line in open(os.path.join(ROUND_DIR, "TESTING-ROUNDS.md"), encoding="utf-8"):
        cell = [c.strip() for c in line.split("|")]
        if len(cell) < 9 or not cell[1].startswith("run-"):
            continue
        case, result, evidence = cell[3], cell[6], cell[7]
        if case.endswith("-DLQ"):
            queues = json.load(open(os.path.join(ROUND_DIR, evidence), encoding="utf-8"))
            dlq = [q for q in queues if q["name"].endswith(".dlq")]
            full = [f"{q['name']}: {q['messages']}" for q in dlq if q.get("messages")]
            seen = f"{len(dlq)} .dlq queues, " + ("not empty: " + ", ".join(full) if full else "all 0 messages")
        elif result in ("Pending", "N/A"):
            seen = "not run: " + evidence
        else:
            node = responses.get((evidence, case.split("-")[1]))
            seen = (f"HTTP {node['response'].get('status')}; {shorten(json.dumps(node['response'].get('data')))}"
                    if node else f"see {evidence}")
        out[case] = (result, seen)
    return out


def ui_results():
    sys.path.insert(0, HERE)
    from data_st_ui import CASES
    observed = {case[0]: case[-1] for case in CASES}
    out = {}

    def walk(suite):
        for spec in suite.get("specs", []):
            for test in spec["tests"]:
                case = spec["title"].split(" ")[0]
                if test["projectName"] != "chromium" or case not in observed:
                    continue
                last = test["results"][-1] if test["results"] else {"status": "skipped", "duration": 0}
                if last["status"] == "passed":
                    out[case] = ("Passed", f"{observed[case]} ({last['duration'] / 1000:.1f} s)")
                elif last["status"] == "skipped":
                    out[case] = ("Pending", "not run: " + run.get("skipped", "an earlier case of the flow failed"))
                else:
                    error = re.sub(r"\x1b\[[0-9;]*m", "", last["errors"][0]["message"]) if last["errors"] else ""
                    out[case] = ("Failed", shorten(error))
        for child in suite.get("suites", []):
            walk(child)
    for suite in json.load(open(os.path.join(ROUND_DIR, "results.json"), encoding="utf-8"))["suites"]:
        walk(suite)
    return out


results = {"api": api_results, "ui": ui_results}[KIND]()
defects = run.get("defects", {})
unexplained = [case for case, (result, _) in results.items() if result == "Failed" and case not in defects]
assert not unexplained, f"Failed cases without a defect in run.json: {unexplained}"


def prop(name, value):
    p = PropertyValue()
    p.Name, p.Value = name, value
    return p


local = uno.getComponentContext()
resolver = local.ServiceManager.createInstanceWithContext("com.sun.star.bridge.UnoUrlResolver", local)
remote = resolver.resolve("uno:pipe,name=agcround;urp;StarOffice.ComponentContext")
desktop = remote.ServiceManager.createInstanceWithContext("com.sun.star.frame.Desktop", remote)
doc = desktop.loadComponentFromURL(uno.systemPathToFileUrl(os.path.abspath(SRC)), "_blank", 0, (prop("Hidden", True),))
sheets = doc.Sheets


def letter(index):
    return chr(ord("A") + index)


def text(sheet, col, row):
    return sheet.getCellByPosition(col, row).String


def put(sheet, col, row, value):
    cell = sheet.getCellByPosition(col, row)
    if value.startswith("="):
        cell.Formula = value
    else:
        cell.String = value


def case_rows(sheet):
    """case id -> 0-based row, from the start of Input parameters"""
    found = {}
    for row in range(FIRST_ROW, 400):
        if re.match(r"(ITC|STC)\d", text(sheet, 0, row)):
            found[text(sheet, 2, row).split(":", 1)[0].strip()] = row
    return found


def round_rows(sheet):
    rows = [r for r in range(4, 20) if re.fullmatch(r"Round \d+", text(sheet, 0, r))]
    assert rows and rows == list(range(rows[0], rows[0] + len(rows))), sheet.Name
    return rows


def free_round(sheet, rows):
    for i, _ in enumerate(round_rows(sheet)):
        if not any(text(sheet, FIRST_ROUND_COL + 3 * i, row) for row in rows):
            return i
    return None


def add_round(sheet):
    rows = round_rows(sheet)
    n, last_col = len(rows), FIRST_ROUND_COL + 3 * len(rows) - 1
    index = sheet.RangeAddress.Sheet
    widths = [sheet.Columns.getByIndex(last_col - 2 + i).Width for i in range(3)]
    sheet.Columns.insertByIndex(last_col + 1, 3)
    sheet.copyRange(CellAddress(index, last_col + 1, 0), CellRangeAddress(index, last_col - 2, 0, last_col, 400))
    new = sheet.getCellRangeByPosition(last_col + 1, 0, last_col + 3, 400)
    new.clearContents(VALUES)
    for i, width in enumerate(widths):
        sheet.Columns.getByIndex(last_col + 1 + i).Width = width
    # one more line under the last round; the header row and the cases move down by one
    sheet.Rows.insertByIndex(rows[-1] + 1, 1)
    sheet.copyRange(CellAddress(index, 0, rows[-1] + 1), CellRangeAddress(index, 0, rows[-1], 3, rows[-1]))
    put(sheet, 0, rows[-1] + 1, f"Round {n + 1}")
    header = next(r for r in range(rows[-1], 30) if text(sheet, 0, r) == "Test Case ID")
    for i, title in enumerate((f"Round {n + 1}", "Test date", "Tester")):
        put(sheet, last_col + 1 + i, header, title)
    column = letter(last_col + 1)
    for col in (1, 2, 3):
        put(sheet, col, rows[-1] + 1, f"=COUNTIF(${column}${header + 1}:${column}$1003;{letter(col)}$4)")
    return n


by_sheet = {}
for name in sheets.ElementNames:
    found = {case: row for case, row in case_rows(sheets.getByName(name)).items() if case in results}
    if found:
        by_sheet[name] = found
placed = {case for found in by_sheet.values() for case in found}
assert placed == set(results), f"cases of the run without a row: {sorted(set(results) - placed)}"
for name in by_sheet:
    extra = [c for c in case_rows(sheets.getByName(name)) if c not in results]
    assert not extra, f"rows of {name} without a result: {extra}"

free = {free_round(sheets.getByName(name), found.values()) for name, found in by_sheet.items()}
assert len(free) == 1, f"the sheets are not at the same round: {free}"
free = free.pop()
counts, slot = {}, free
for name in by_sheet:
    sheet = sheets.getByName(name)
    if free is None:
        slot = add_round(sheet)
    first = FIRST_ROUND_COL + 3 * slot
    header = next(r for r in range(4, 30) if text(sheet, 0, r) == "Test Case ID")
    columns = {text(sheet, col, header): col for col in range(0, 40)}
    for case, row in case_rows(sheet).items():
        result, seen = results[case]
        counts[result] = counts.get(result, 0) + 1
        tested = result in ("Passed", "Failed")
        for i, value in enumerate((result, run["date"] if tested else "", run["tester"] if tested else "")):
            put(sheet, first + i, row, value)
        if case in defects:
            old = text(sheet, columns["Defect IDs"], row)
            put(sheet, columns["Defect IDs"], row, f"{old}; {defects[case]}" if old else defects[case])
        old = text(sheet, columns["Actual Results"], row)
        put(sheet, columns["Actual Results"], row, f"{old}\nRound {slot + 1}: {seen}".strip())
        sheet.Rows.getByIndex(row).OptimalHeight = True

number = slot + 1
summary = ", ".join(f"{counts[k]} {k}" for k in ("Passed", "Failed", "Pending", "N/A") if counts.get(k))
total = sum(counts.values())
stats = sheets.getByName("Test Statistics")
for row in range(11, 60):
    name = text(stats, 1, row)
    if name in by_sheet:
        line = round_rows(sheets.getByName(name))[slot] + 1
        for col, ref in zip((2, 3, 4), "BCD"):
            put(stats, col, row, f"=${name}.{ref}{line}")
what, of = (("8 Bruno e2e modules", "the 8 Bruno e2e modules") if KIND == "api"
            else ("Every module sheet", "every module sheet"))
put(stats, 1, 6, f"{text(stats, 1, 6)} Round {number} of {of} on {run['date']}, commit "
                 f"{run['commit']}, tester {run['tester']}, {run['run']}: {total} cases, {summary}. {run['note']} Log: "
                 f"scripts/unit-test-report/results/{os.path.basename(ROUND_DIR)}/. These sheets are now counted at "
                 f"Round {number}.")
stats.Rows.getByIndex(6).OptimalHeight = True

cover = sheets.getByName("Cover")
last = max(r for r in range(10, 200) if text(cover, 0, r))
index = cover.RangeAddress.Sheet
cover.copyRange(CellAddress(index, 0, last + 1), CellRangeAddress(index, 0, last, 5, last))
for col, value in enumerate((run["date"], text(cover, 1, last), f"{what}, Test Statistics", "A",
                             f"Round {number}: {run['run']} on {run['commit']}, {total} cases: {summary}",
                             "Report 5.0 §II.3, Report 5.6")):
    put(cover, col, last + 1, value)
cover.Rows.getByIndex(last + 1).OptimalHeight = True

for old, new in run.get("replace", {}).items():  # labels the pages renamed since the last round
    changed = 0
    for name in sheets.ElementNames:
        search = sheets.getByName(name).createReplaceDescriptor()
        search.SearchString, search.ReplaceString = old, new
        changed += sheets.getByName(name).replaceAll(search)
    assert changed, f"nothing to replace: {old}"

doc.calculateAll()
doc.storeToURL(uno.systemPathToFileUrl(os.path.abspath(OUT)), (prop("FilterName", "Calc MS Excel 2007 XML"),))
doc.close(True)
print(f"Round {number}: {total} cases, {summary}")
