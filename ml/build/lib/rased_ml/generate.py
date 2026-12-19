"""Command line: ``python -m rased_ml.generate --seed 42 --out data/payments.csv``."""

from __future__ import annotations

import argparse
from collections import Counter
from pathlib import Path

from rased_ml.generator import generate
from rased_ml.io import write_csv, write_jsonl


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="Generate fake, labelled payments (T-4.3).")
    parser.add_argument("--seed", type=int, default=42, help="same seed, same data (default 42)")
    parser.add_argument("--customers", type=int, default=300)
    parser.add_argument("--days", type=int, default=30)
    parser.add_argument("--scenario-share", type=float, default=0.03, help="share of customers per scenario")
    parser.add_argument("--out", type=Path, default=Path("data/payments.csv"), help="labelled CSV")
    parser.add_argument("--jsonl", type=Path, help="also write API request bodies, for seeding a running backend")
    args = parser.parse_args(argv)

    dataset = generate(args.seed, args.customers, args.days, args.scenario_share)
    write_csv(dataset.payments, args.out)
    if args.jsonl:
        write_jsonl(dataset.payments, args.jsonl)

    counts = Counter(p.scenario for p in dataset.payments)
    print(
        f"{len(dataset.payments)} payments from {len(dataset.customers)} customers over {args.days} days -> {args.out}"
    )
    for scenario, n in sorted(counts.items()):
        print(f"  {scenario:<22} {n}")


if __name__ == "__main__":
    main()
