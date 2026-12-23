"""DEF-19: which Bruno cases cannot run on a day that is not a Vietnam business day.

A milestone is funded at activation only when its funding date is today (D63), the second signature refuses an earlier
one (D67), and a funding date is always a business day. On any other day no contract becomes ACTIVE with its milestone
funded, so the cases that need such a contract cannot run.

    closed_day.py reason <VIETNAM_HOLIDAYS>     why today is closed; prints nothing on a business day
    closed_day.py runnable <collection> <dir>   the requests under <dir> that run anyway, separated by spaces
"""
import sys
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

NEEDS_ACTIVE_CONTRACT = (
    "e2e/bf03-signing-activation/happy/",
    "e2e/bf04-milestone-delivery-settlement/",
    # SEC-130..SEC-170 read the audit trail of the contract BF-04 settled.
    "security/audit-evidence-log/120-", "security/audit-evidence-log/130-", "security/audit-evidence-log/140-",
    "security/audit-evidence-log/150-", "security/audit-evidence-log/160-",
)


def needs_active_contract(collection, file):
    return Path(file).relative_to(collection).as_posix().startswith(NEEDS_ACTIVE_CONTRACT)


def closed_reason(holidays, today: date):
    if today.weekday() < 5 and today.isoformat() not in {day.strip() for day in holidays.split(",")}:
        return ""
    return f"{today} is not a Vietnam business day: no milestone can be funded at activation today (D63, D67)"


def main():
    if len(sys.argv) == 3 and sys.argv[1] == "reason":
        print(closed_reason(sys.argv[2], datetime.now(timezone(timedelta(hours=7))).date()), end="")
    elif len(sys.argv) == 4 and sys.argv[1] == "runnable":
        collection = Path(sys.argv[2])
        print(*(file.relative_to(collection).as_posix() for file in sorted((collection / sys.argv[3]).rglob("*.bru"))
                if not needs_active_contract(collection, file)))
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
