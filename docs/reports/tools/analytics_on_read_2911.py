"""Report 3 and Report 4: the analytics reports are computed from the fact tables on each request; the monthly
aggregation job, its table and the analytics cache are kept as the path for larger data volumes. Text only,
the formatting of every touched run is kept."""
import copy
import sys
import docx

R3 = 'docs/reports/Report-3_Software_Requirement_Specification.docx'
R4 = 'docs/reports/Report-4_SDS.docx'


def set_runs(paragraph, text, keep=0):
    """Put text in run `keep` and empty the runs after it (runs before it, such as a bold label, stay)."""
    runs = paragraph.runs
    runs[keep].text = text
    for r in runs[keep + 1:]:
        r.text = ''


def set_cell(cell, text):
    set_runs(cell.paragraphs[0], text)
    for p in cell.paragraphs[1:]:
        p._p.getparent().remove(p._p)


def find_para(d, start):
    hits = [p for p in d.paragraphs if p.text.startswith(start)]
    assert len(hits) == 1, (start, len(hits))
    return hits[0]


def find_row(d, first_cell, second_cell=None):
    hits = [r for t in d.tables for r in t.rows if r.cells[0].text.strip() == first_cell
            and (second_cell is None or (len(r.cells) > 1 and r.cells[1].text.startswith(second_cell)))]
    assert len(hits) == 1, (first_cell, len(hits))
    return hits[0]


def add_change(d, date, who, text):
    table = d.tables[0]
    last = table.rows[-1]._tr
    new = copy.deepcopy(last)
    last.addnext(new)
    row = table.rows[-1]
    for cell, value in zip(row.cells, [date, 'M', who, text]):
        set_cell(cell, value)


def report3():
    d = docx.Document(R3)
    heading = find_para(d, '10.25 Analytics Monthly Aggregation (JOB-25)')
    paras = d.paragraphs
    i = next(k for k, p in enumerate(paras) if p._p is heading._p)
    trigger, purpose = paras[i + 1], paras[i + 2]
    assert trigger.text.startswith('Trigger') and purpose.text.startswith('Purpose')
    set_runs(trigger, ': Not scheduled in this version. The three analytics reports are computed from the recorded '
             'data each time the Admin opens them, so a contract settled a moment ago is already counted. The job '
             'below is kept for larger data volumes.', keep=1)
    set_runs(purpose, ': For larger data volumes, recompute monthly statistics by commodity (settled counts, breaches '
             'by party, mutual and no-fault exits, breach rates, force majeure incidents, escrow efficiency) so the '
             'reports read stored figures instead (GB-43).', keep=1)
    row = find_row(d, '25', 'Analytics Monthly Aggregation')
    set_cell(row.cells[2], 'Not scheduled')
    set_cell(row.cells[3], 'Kept for larger data volumes: recompute monthly statistics by commodity. In this version '
             'the analytics reports are computed from the recorded data on each request (GB-43)')
    add_change(d, '29/11/2026', 'Minh Cuong', 'Background job JOB-25 is not scheduled; the analytics '
               'reports (UC53) are computed from the recorded data on each request')
    d.save(R3)


def report4():
    d = docx.Document(R4)
    set_cell(find_row(d, '03', 'Redis 7').cells[2], 'Pricing cache. Never caches money. The analytics reports are not cached: '
             'they read the fact tables on each request. Gateway rate-limit counters stay in gateway memory in Phase 2')
    row = find_row(d, 'pricing_db / analytics_db / notification_db')
    cell = row.cells[2]
    assert ', agg_monthly_commodity_stats' in cell.text
    set_cell(cell, cell.text.replace(', agg_monthly_commodity_stats', ''))
    row = find_row(d, 'agg_monthly_commodity_stats.month_id + commodity')
    set_cell(row.cells[2], 'PK (planned)')
    set_cell(row.cells[3], 'Planned for larger data volumes, not created by the current migrations: the reports read '
             'the fact tables on each request')
    row = find_row(d, 'Analytics dashboard responses')
    for cell, value in zip(row.cells[1:], ['Not cached', '—', '—',
                                          'Each report reads the fact tables, so a new event shows at once; a cache '
                                          'with monthly figures is the path for larger data volumes']):
        set_cell(cell, value)
    add_change(d, '29/11/2026', 'Minh Cuong', 'Analytics reports read the fact tables on each request: no Redis '
               'cache for analytics, agg_monthly_commodity_stats planned for larger data volumes')
    d.save(R4)


if __name__ == '__main__':
    report3()
    report4()
    sys.exit(0)
