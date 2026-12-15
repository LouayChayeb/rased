"""Command line: generate the fake data and train the model, ``python -m rased_ml.train``."""

from __future__ import annotations

import argparse
from pathlib import Path

from rased_ml import features
from rased_ml.generator import generate
from rased_ml.io import read_csv, write_csv
from rased_ml.model import AnomalyModel


def train_from_csv(csv: Path, seed: int) -> AnomalyModel:
    txns = features.from_csv_rows(read_csv(csv))
    return AnomalyModel.train(features.compute(txns), seed)


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="Train the anomaly model (T-4.4).")
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--data", type=Path, default=Path("data/payments.csv"), help="generated if missing")
    parser.add_argument("--out", type=Path, default=Path("data/model.pkl"))
    args = parser.parse_args(argv)

    if not args.data.exists():
        write_csv(generate(seed=args.seed).payments, args.data)
    model = train_from_csv(args.data, args.seed)
    model.save(args.out)
    print(f"{model.version} -> {args.out}")


if __name__ == "__main__":
    main()
