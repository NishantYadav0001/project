#!/usr/bin/env python3
import argparse
import json
import os
import time
from datetime import datetime, timezone

try:
    import psycopg
except ImportError as exc:
    raise SystemExit("Missing dependency: install with 'pip install psycopg[binary]'") from exc


QUERY = """
SELECT b.show_id, bs.seat_id,
       COUNT(*) AS claim_count,
       ARRAY_AGG(bs.booking_id ORDER BY bs.booking_id) AS booking_ids
FROM booking_seats bs
JOIN bookings b ON b.id = bs.booking_id
WHERE bs.released_at IS NULL
GROUP BY b.show_id, bs.seat_id
HAVING COUNT(*) > 1
ORDER BY b.show_id, bs.seat_id
"""


def database_url(args):
    if args.database_url:
        return args.database_url
    return os.getenv(
        "DATABASE_URL",
        "postgresql://ticket_app:ticket_dev_password@localhost:5432/ticketing",
    )


def check(connection, output):
    with connection.cursor() as cursor:
        cursor.execute(QUERY)
        violations = [
            {
                "show_id": row[0],
                "seat_id": row[1],
                "claim_count": row[2],
                "booking_ids": list(row[3]),
            }
            for row in cursor.fetchall()
        ]
    record = {
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "violation_count": len(violations),
        "violations": violations,
    }
    with open(output, "a", encoding="utf-8") as handle:
        handle.write(json.dumps(record) + "\n")
    return record


def main():
    parser = argparse.ArgumentParser(description="Independent PostgreSQL double-booking auditor")
    parser.add_argument("--database-url", default=None)
    parser.add_argument("--output", default="auditor.jsonl")
    parser.add_argument("--interval", type=float, default=1.0)
    parser.add_argument("--duration", type=float, default=None)
    parser.add_argument("--final-only", action="store_true")
    args = parser.parse_args()

    deadline = None if args.duration is None else time.monotonic() + args.duration
    with psycopg.connect(database_url(args), autocommit=True) as connection:
        if args.final_only:
            record = check(connection, args.output)
            print(json.dumps(record))
            return
        while deadline is None or time.monotonic() < deadline:
            record = check(connection, args.output)
            print(json.dumps(record), flush=True)
            time.sleep(args.interval)
        record = check(connection, args.output)
        print(json.dumps({"final": record}), flush=True)


if __name__ == "__main__":
    main()
