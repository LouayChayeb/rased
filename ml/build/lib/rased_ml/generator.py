"""Seeded fake-data generator (T-4.3, ADR-0011).

Creates fake customers with ordinary payment habits, then injects labelled scenarios into a few
of them. Every payment carries its label, so the rules and the anomaly model can be measured on
the same ground truth (AC-US-19.2). The same seed always gives byte-for-byte the same output.

Scenarios:

- ``structuring``: 3 to 6 payments just under 5,000 TND within an hour. The rules catch it.
- ``slow_structuring``: the same, spread over several hours, so the 60-minute rule misses it.
- ``velocity_burst``: 12 to 18 small payments within 45 minutes. The rules catch it.
- ``new_high_risk_country``: a first payment to a payee in KP, IR or MM. The rules catch it.
- ``unusual_amount``: one payment 15 to 40 times the customer's usual amount, at night, to a
  new payee. Only behaviour-aware scoring can catch it.

Everything here is invented: names come from short tables of common first and last names, and
account numbers are random digits behind a country prefix. No real person or account is used.
"""

from __future__ import annotations

import math
import random
import uuid
from dataclasses import dataclass, field
from datetime import UTC, datetime, timedelta
from decimal import ROUND_HALF_UP, Decimal

NORMAL = "normal"
SCENARIOS = (
    "structuring",
    "slow_structuring",
    "velocity_burst",
    "new_high_risk_country",
    "unusual_amount",
)

FIRST_NAMES = (
    "Mohamed",
    "Ahmed",
    "Ali",
    "Youssef",
    "Sami",
    "Karim",
    "Hichem",
    "Walid",
    "Nabil",
    "Anis",
    "Amira",
    "Fatma",
    "Mariem",
    "Salma",
    "Ines",
    "Rania",
    "Asma",
    "Leila",
    "Sonia",
    "Nour",
)
LAST_NAMES = (
    "Ben Ali",
    "Trabelsi",
    "Gharbi",
    "Mansour",
    "Jebali",
    "Ben Salah",
    "Bouazizi",
    "Hamdi",
    "Chaabane",
    "Mejri",
    "Ayari",
    "Sassi",
    "Khelifi",
    "Dridi",
    "Ferchichi",
    "Ben Amor",
)
COMPANY_WORDS = ("Atlas", "Carthage", "Medina", "Sahel", "Jasmin", "Olivier", "Cap Bon", "Djerba")
COMPANY_KINDS = ("Trading SARL", "Services SA", "Import Export", "Distribution", "Technologies")
REMITTANCE = ("Invoice", "Rent", "Salary", "Supplies", "Family support", "Services", "Loan repayment")

# Ordinary payee countries and how often they appear.
PAYEE_COUNTRIES = (("TN", 80), ("FR", 6), ("IT", 4), ("DE", 3), ("AE", 3), ("TR", 2), ("DZ", 1), ("LY", 1))
HIGH_RISK_COUNTRIES = ("KP", "IR", "MM")
CHANNELS = (("TRANSFER", 70), ("WALLET", 20), ("CARD", 10))

REPORTING_LIMIT = Decimal("5000")
MILLI = Decimal("0.001")


@dataclass(frozen=True)
class Payee:
    name: str
    account: str
    country: str


@dataclass(frozen=True)
class Customer:
    customer_id: str
    name: str
    account: str
    segment: str  # "retail" or "business"
    typical_amount: float  # median of the customer's ordinary payments, TND
    payments_per_day: float
    payees: tuple[Payee, ...]


@dataclass(frozen=True)
class Payment:
    payment_id: str
    customer_id: str
    debtor_name: str
    debtor_account: str
    creditor_name: str
    creditor_account: str
    creditor_country: str
    amount: Decimal
    currency: str
    channel: str
    remittance: str
    received_at: datetime
    scenario: str = NORMAL
    series_id: str = ""


@dataclass
class Dataset:
    seed: int
    start: datetime
    days: int
    customers: list[Customer] = field(default_factory=list)
    payments: list[Payment] = field(default_factory=list)


def _weighted(rng: random.Random, options: tuple[tuple[str, int], ...]) -> str:
    return rng.choices([o for o, _ in options], weights=[w for _, w in options])[0]


def _account(rng: random.Random, country: str) -> str:
    length = {"TN": 20, "FR": 23, "IT": 23, "DE": 18}.get(country, 20)
    digits = "".join(rng.choice("0123456789") for _ in range(length))
    return f"{country}{rng.randint(10, 99)}{digits}"


def _person(rng: random.Random) -> str:
    return f"{rng.choice(FIRST_NAMES)} {rng.choice(LAST_NAMES)}"


def _company(rng: random.Random) -> str:
    return f"{rng.choice(COMPANY_WORDS)} {rng.choice(COMPANY_KINDS)}"


def _payee(rng: random.Random, country: str | None = None) -> Payee:
    country = country or _weighted(rng, PAYEE_COUNTRIES)
    name = _company(rng) if rng.random() < 0.4 else _person(rng)
    return Payee(name, _account(rng, country), country)


def _money(value: float) -> Decimal:
    return Decimal(str(value)).quantize(MILLI, rounding=ROUND_HALF_UP)


def _customer(rng: random.Random, index: int) -> Customer:
    business = rng.random() < 0.15
    typical = math.exp(rng.gauss(math.log(3000 if business else 250), 0.5))
    return Customer(
        customer_id=f"C-{index:05d}",
        name=_company(rng) if business else _person(rng),
        account=_account(rng, "TN"),
        segment="business" if business else "retail",
        typical_amount=round(typical, 2),
        payments_per_day=rng.uniform(1.0, 5.0) if business else rng.uniform(0.2, 1.5),
        payees=tuple(_payee(rng) for _ in range(rng.randint(3, 8))),
    )


class _Builder:
    def __init__(self, rng: random.Random, dataset: Dataset) -> None:
        self.rng = rng
        self.dataset = dataset
        self.series = 0

    def payment(
        self,
        customer: Customer,
        payee: Payee,
        amount: Decimal,
        at: datetime,
        scenario: str = NORMAL,
        series_id: str = "",
    ) -> None:
        rng = self.rng
        self.dataset.payments.append(
            Payment(
                payment_id=str(uuid.UUID(int=rng.getrandbits(128), version=4)),
                customer_id=customer.customer_id,
                debtor_name=customer.name,
                debtor_account=customer.account,
                creditor_name=payee.name,
                creditor_account=payee.account,
                creditor_country=payee.country,
                amount=amount,
                currency="TND",
                channel=_weighted(rng, CHANNELS),
                remittance=f"{rng.choice(REMITTANCE)} {rng.randint(1, 999)}",
                received_at=at,
                scenario=scenario,
                series_id=series_id,
            )
        )

    def next_series(self, scenario: str) -> str:
        self.series += 1
        return f"{scenario}-{self.series:04d}"

    def ordinary_amount(self, customer: Customer) -> Decimal:
        value = math.exp(self.rng.gauss(math.log(customer.typical_amount), 0.6))
        return _money(max(1.0, min(value, customer.typical_amount * 6)))

    def time_on(self, day: datetime, earliest: int = 8, latest: int = 21) -> datetime:
        hour = self.rng.randint(earliest, latest - 1)
        return day + timedelta(hours=hour, minutes=self.rng.randint(0, 59), seconds=self.rng.randint(0, 59))

    def ordinary(self, customer: Customer) -> None:
        for d in range(self.dataset.days):
            day = self.dataset.start + timedelta(days=d)
            # Poisson count of payments for the day.
            count, threshold, p = 0, math.exp(-customer.payments_per_day), 1.0
            while True:
                p *= self.rng.random()
                if p <= threshold:
                    break
                count += 1
            for _ in range(count):
                payee = self.rng.choice(customer.payees)
                self.payment(customer, payee, self.ordinary_amount(customer), self.time_on(day))

    def scenario_start(self) -> datetime:
        # Leave the first week as history, so every scenario stands out against normal habits.
        day = self.dataset.start + timedelta(
            days=self.rng.randint(min(7, self.dataset.days - 1), self.dataset.days - 1)
        )
        return self.time_on(day, 9, 15)

    def structuring(self, customer: Customer, gap_minutes: tuple[int, int], scenario: str) -> None:
        series = self.next_series(scenario)
        at = self.scenario_start()
        payee = _payee(self.rng, "TN")
        for _ in range(self.rng.randint(3, 6) if scenario == "structuring" else self.rng.randint(4, 6)):
            amount = _money(self.rng.uniform(4500, 4999.999))
            self.payment(customer, payee, min(amount, REPORTING_LIMIT - MILLI), at, scenario, series)
            at += timedelta(minutes=self.rng.randint(*gap_minutes), seconds=self.rng.randint(0, 59))

    def velocity_burst(self, customer: Customer) -> None:
        series = self.next_series("velocity_burst")
        at = self.scenario_start()
        count = self.rng.randint(12, 18)
        spacing = 45 * 60 // count
        for _ in range(count):
            payee = self.rng.choice(customer.payees)
            amount = _money(self.rng.uniform(20, 300))
            self.payment(customer, payee, amount, at, "velocity_burst", series)
            at += timedelta(seconds=self.rng.randint(spacing // 2, spacing))

    def new_high_risk_country(self, customer: Customer) -> None:
        series = self.next_series("new_high_risk_country")
        payee = _payee(self.rng, self.rng.choice(HIGH_RISK_COUNTRIES))
        self.payment(
            customer, payee, self.ordinary_amount(customer), self.scenario_start(), "new_high_risk_country", series
        )

    def unusual_amount(self, customer: Customer) -> None:
        series = self.next_series("unusual_amount")
        start = self.scenario_start()
        night = start.replace(hour=self.rng.randint(1, 3), minute=self.rng.randint(0, 59))
        amount = _money(customer.typical_amount * self.rng.uniform(15, 40))
        self.payment(customer, _payee(self.rng, "TN"), amount, night, "unusual_amount", series)


def generate(
    seed: int = 42,
    customers: int = 300,
    days: int = 30,
    scenario_share: float = 0.03,
    start: datetime = datetime(2026, 11, 2, tzinfo=UTC),
) -> Dataset:
    """Builds the dataset. ``scenario_share`` of the customers get each scenario (at least one)."""
    if customers < len(SCENARIOS):
        raise ValueError(f"need at least {len(SCENARIOS)} customers, one per scenario")
    if days < 2:
        raise ValueError("need at least 2 days")
    rng = random.Random(seed)
    dataset = Dataset(seed=seed, start=start, days=days)
    dataset.customers = [_customer(rng, i + 1) for i in range(customers)]
    builder = _Builder(rng, dataset)
    for customer in dataset.customers:
        builder.ordinary(customer)

    per_scenario = max(1, round(customers * scenario_share))
    # Distinct customers per scenario, so each series is the only unusual thing its customer does.
    chosen = rng.sample(dataset.customers, min(customers, per_scenario * len(SCENARIOS)))
    for i, customer in enumerate(chosen):
        scenario = SCENARIOS[i % len(SCENARIOS)]
        match scenario:
            case "structuring":
                builder.structuring(customer, (5, 15), scenario)
            case "slow_structuring":
                builder.structuring(customer, (40, 90), scenario)
            case "velocity_burst":
                builder.velocity_burst(customer)
            case "new_high_risk_country":
                builder.new_high_risk_country(customer)
            case "unusual_amount":
                builder.unusual_amount(customer)

    dataset.payments.sort(key=lambda p: (p.received_at, p.payment_id))
    return dataset
