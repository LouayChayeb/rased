"""Model features of a payment, from the customer's earlier payments (T-4.4).

The backend computes the same features at screening time (monitoring module, from the Redis
counters), so the definitions here are the contract between the two. Change them only together,
with a new model version.

For a payment ``p`` of customer ``c`` received at ``t``, looking at ``c``'s payments up to and
including ``p``:

- ``logAmount``: natural log of the amount.
- ``amountVsUsual``: ``logAmount`` minus the mean ``logAmount`` of ``c``'s earlier payments; 0 when
  ``c`` has fewer than 3 earlier payments (no habit to compare with yet).
- ``isNight``: 1 when ``t`` is between 00:00 and 05:00 UTC.
- ``txCount1h``, ``txCount24h``: payments in the hour / day ending at ``t``, ``p`` included.
- ``nearLimitCount6h``: payments of 4,500 to 4,999.999 TND in the 6 hours ending at ``t``.
- ``newCountry``: 1 when ``p`` is ``c``'s first payment to its creditor country.
"""

from __future__ import annotations

import math
from collections import defaultdict, deque
from collections.abc import Iterable
from dataclasses import dataclass, field
from datetime import datetime, timedelta

FEATURES = (
    "logAmount",
    "amountVsUsual",
    "isNight",
    "txCount1h",
    "txCount24h",
    "nearLimitCount6h",
    "newCountry",
)

MIN_HISTORY = 3
NEAR_LIMIT_FROM = 4500.0
NEAR_LIMIT_TO = 5000.0


@dataclass(frozen=True)
class Txn:
    customer_id: str
    amount: float
    currency: str
    creditor_country: str
    at: datetime


@dataclass
class _State:
    count: int = 0
    sum_log: float = 0.0
    recent: deque[Txn] = field(default_factory=deque)
    countries: set[str] = field(default_factory=set)


def _in_band(t: Txn) -> bool:
    return t.currency == "TND" and NEAR_LIMIT_FROM <= t.amount < NEAR_LIMIT_TO


def compute(txns: Iterable[Txn]) -> list[dict[str, float]]:
    """Features of every payment, in the order given (which must be time order)."""
    states: dict[str, _State] = defaultdict(_State)
    rows = []
    for t in txns:
        s = states[t.customer_id]
        while s.recent and s.recent[0].at <= t.at - timedelta(hours=24):
            s.recent.popleft()
        s.recent.append(t)
        log_amount = math.log(t.amount)
        usual = log_amount - s.sum_log / s.count if s.count >= MIN_HISTORY else 0.0
        rows.append(
            {
                "logAmount": log_amount,
                "amountVsUsual": usual,
                "isNight": 1.0 if t.at.hour < 5 else 0.0,
                "txCount1h": float(sum(1 for r in s.recent if r.at > t.at - timedelta(hours=1))),
                "txCount24h": float(len(s.recent)),
                "nearLimitCount6h": float(sum(1 for r in s.recent if r.at > t.at - timedelta(hours=6) and _in_band(r))),
                "newCountry": 0.0 if t.creditor_country in s.countries else 1.0,
            }
        )
        s.count += 1
        s.sum_log += log_amount
        s.countries.add(t.creditor_country)
    return rows


def from_csv_rows(rows: Iterable[dict[str, str]]) -> list[Txn]:
    return [
        Txn(
            customer_id=r["customer_id"],
            amount=float(r["amount"]),
            currency=r["currency"],
            creditor_country=r["creditor_country"],
            at=datetime.fromisoformat(r["received_at"].replace("Z", "+00:00")),
        )
        for r in rows
    ]
