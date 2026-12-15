"""The backend's behaviour rules, replayed in Python for the evaluation report (T-4.5).

Reads the very same ``rules-vN.yaml`` the backend uses, and applies it the way
``monitoring/domain/*Rule.java`` does, so "caught by the rules" in the report means what it means
in production. ``tests/test_rules.py`` checks the cases of the backend's ``RuleSetTest``.
"""

from __future__ import annotations

import re
from collections import defaultdict, deque
from collections.abc import Iterable
from dataclasses import dataclass
from datetime import timedelta
from decimal import Decimal
from pathlib import Path

import yaml

from rased_ml.features import Txn

RULES_DIR = Path(__file__).resolve().parents[2] / "backend" / "src" / "main" / "resources" / "monitoring"


@dataclass(frozen=True)
class RuleSet:
    version: str
    count_window: timedelta
    max_count: int
    amount_window: timedelta
    max_amount: Decimal
    velocity_currency: str
    reporting_limit: Decimal
    band_from: Decimal
    structuring_currency: str
    structuring_window: timedelta
    min_count: int
    high_risk: frozenset[str]

    @property
    def lookback(self) -> timedelta:
        return max(self.count_window, self.amount_window, self.structuring_window)


def _duration(text: str) -> timedelta:
    m = re.fullmatch(r"PT(?:(\d+)H)?(?:(\d+)M)?", text)
    if not m:
        raise ValueError(f"unsupported duration {text}")
    return timedelta(hours=int(m.group(1) or 0), minutes=int(m.group(2) or 0))


def load(version: str = "rules-v1", directory: Path = RULES_DIR) -> RuleSet:
    data = yaml.safe_load((directory / f"{version}.yaml").read_text(encoding="utf-8"))
    v, s, c = data["velocity"], data["structuring"], data["new-high-risk-country"]
    return RuleSet(
        version=data["version"],
        count_window=_duration(v["count-window"]),
        max_count=int(v["max-count"]),
        amount_window=_duration(v["amount-window"]),
        max_amount=Decimal(str(v["max-amount"])),
        velocity_currency=v["currency"],
        reporting_limit=Decimal(str(s["reporting-limit"])),
        band_from=Decimal(str(s["band-from"])),
        structuring_currency=s["currency"],
        structuring_window=_duration(s["window"]),
        min_count=int(s["min-count"]),
        high_risk=frozenset(c["countries"]),
    )


def evaluate(rules: RuleSet, txns: Iterable[Txn]) -> list[list[str]]:
    """The rules that fire for each payment, in the backend's order, payments in time order."""
    recent: dict[str, deque[Txn]] = defaultdict(deque)
    countries: dict[str, set[str]] = defaultdict(set)
    out = []
    for t in txns:
        window = recent[t.customer_id]
        window.append(t)
        while window and window[0].at <= t.at - rules.lookback:
            window.popleft()

        def within(span: timedelta, now=t, payments=window) -> list[Txn]:
            return [p for p in payments if now.at - span < p.at <= now.at]

        hits = []
        amount = Decimal(str(t.amount))
        if len(within(rules.count_window)) > rules.max_count:
            hits.append("VELOCITY")
        elif t.currency == rules.velocity_currency:
            total = sum(
                (Decimal(str(p.amount)) for p in within(rules.amount_window) if p.currency == t.currency),
                Decimal(0),
            )
            if total > rules.max_amount:
                hits.append("VELOCITY")

        def in_band(value: Decimal) -> bool:
            return rules.band_from <= value < rules.reporting_limit

        if t.currency == rules.structuring_currency and in_band(amount):
            band = [
                p
                for p in within(rules.structuring_window)
                if p.currency == rules.structuring_currency and in_band(Decimal(str(p.amount)))
            ]
            if len(band) >= rules.min_count:
                hits.append("STRUCTURING")

        first = t.creditor_country not in countries[t.customer_id]
        countries[t.customer_id].add(t.creditor_country)
        if first and t.creditor_country in rules.high_risk:
            hits.append("NEW_HIGH_RISK_COUNTRY")
        out.append(hits)
    return out
