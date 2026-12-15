"""Writes a generated dataset as CSV (for the model) or as API request bodies (for seeding)."""

from __future__ import annotations

import csv
import json
from collections.abc import Iterable
from pathlib import Path

from rased_ml.generator import Payment

CSV_COLUMNS = (
    "payment_id",
    "customer_id",
    "debtor_name",
    "debtor_account",
    "creditor_name",
    "creditor_account",
    "creditor_country",
    "amount",
    "currency",
    "channel",
    "remittance",
    "received_at",
    "scenario",
    "series_id",
)


def _row(p: Payment) -> dict[str, str]:
    return {
        "payment_id": p.payment_id,
        "customer_id": p.customer_id,
        "debtor_name": p.debtor_name,
        "debtor_account": p.debtor_account,
        "creditor_name": p.creditor_name,
        "creditor_account": p.creditor_account,
        "creditor_country": p.creditor_country,
        "amount": f"{p.amount:.3f}",
        "currency": p.currency,
        "channel": p.channel,
        "remittance": p.remittance,
        "received_at": p.received_at.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "scenario": p.scenario,
        "series_id": p.series_id,
    }


def write_csv(payments: Iterable[Payment], path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=CSV_COLUMNS, lineterminator="\n")
        writer.writeheader()
        for p in payments:
            writer.writerow(_row(p))


def read_csv(path: Path) -> list[dict[str, str]]:
    with path.open(newline="", encoding="utf-8") as f:
        return list(csv.DictReader(f))


def api_body(p: Payment) -> dict[str, object]:
    """The body of ``POST /api/v1/payments`` (api/openapi.yaml). The labels stay out of it."""
    return {
        "endToEndId": f"SEED-{p.payment_id[:13]}",
        "debtor": {
            "name": p.debtor_name,
            "account": p.debtor_account,
            "country": "TN",
            "customerId": p.customer_id,
        },
        "creditor": {"name": p.creditor_name, "account": p.creditor_account, "country": p.creditor_country},
        "instructedAmount": {"amount": f"{p.amount:.3f}", "currency": p.currency},
        "remittanceInformation": p.remittance,
        "channel": p.channel,
    }


def write_jsonl(payments: Iterable[Payment], path: Path) -> None:
    """One request per line, with the payment id as its idempotency key."""
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8") as f:
        for p in payments:
            line = {"idempotencyKey": p.payment_id, "body": api_body(p)}
            f.write(json.dumps(line, ensure_ascii=False, sort_keys=True) + "\n")
