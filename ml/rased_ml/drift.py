"""Drift: are today's payments still like the ones the model learned from? (T-4.5, FR-MON-04)

A model trained on last month's habits slowly goes stale when habits change. The Population
Stability Index (PSI) measures that per feature: cut the training values into about ten buckets,
then compare what share of recent payments falls in each bucket with the training share.

    PSI = sum over buckets of (recent% - training%) * ln(recent% / training%)

Common reading: below 0.1 nothing to do, 0.1 to 0.25 keep an eye on it, above 0.25 retrain.
The service keeps the last ``WINDOW`` scored payments in memory and shows the PSI of each feature
at ``GET /metrics`` in the Prometheus text format, so Grafana can chart it and alert on it.
"""

from __future__ import annotations

import math
import threading
from collections import deque
from dataclasses import dataclass

import numpy as np

BUCKETS = 10
WINDOW = 2000
# An empty bucket would make ln(0); count it as this share instead.
_EMPTY = 1e-4


@dataclass(frozen=True)
class Reference:
    """Bucket edges and training shares for each feature, saved inside the model file."""

    features: tuple[str, ...]
    edges: tuple[tuple[float, ...], ...]
    shares: tuple[tuple[float, ...], ...]

    @staticmethod
    def fit(features: tuple[str, ...], x: np.ndarray) -> Reference:
        edges, shares = [], []
        for column in x.T:
            # Inner edges at the deciles. Repeated values (yes/no flags, counts that are mostly 1)
            # collapse into fewer buckets, which is what we want.
            cut = np.unique(np.quantile(column, np.linspace(0, 1, BUCKETS + 1)[1:-1]))
            edges.append(tuple(float(c) for c in cut))
            shares.append(tuple(float(s) for s in _shares(column, cut)))
        return Reference(tuple(features), tuple(edges), tuple(shares))

    def psi(self, x: np.ndarray) -> dict[str, float]:
        result = {}
        for i, name in enumerate(self.features):
            recent = _shares(x[:, i], np.asarray(self.edges[i]))
            result[name] = round(_psi(np.asarray(self.shares[i]), recent), 4)
        return result


class DriftMonitor:
    """Remembers the last ``window`` feature rows that were scored. Safe to use from many threads."""

    def __init__(self, reference: Reference, window: int = WINDOW) -> None:
        self._reference = reference
        self._rows: deque[list[float]] = deque(maxlen=window)
        self._lock = threading.Lock()
        self.scored_total = 0

    def observe(self, row: dict[str, float]) -> None:
        values = [float(row[f]) for f in self._reference.features]
        with self._lock:
            self._rows.append(values)
            self.scored_total += 1

    def window_size(self) -> int:
        with self._lock:
            return len(self._rows)

    def psi(self) -> dict[str, float] | None:
        """PSI per feature, or ``None`` until there are enough payments to say anything."""
        with self._lock:
            if len(self._rows) < BUCKETS * 10:
                return None
            x = np.array(self._rows, dtype=float)
        return self._reference.psi(x)

    def prometheus(self, model_version: str) -> str:
        label = f'model="{model_version}"'
        lines = [
            "# HELP rased_anomaly_scored_total Payments scored since the service started.",
            "# TYPE rased_anomaly_scored_total counter",
            f"rased_anomaly_scored_total{{{label}}} {self.scored_total}",
            "# HELP rased_anomaly_drift_window Recent payments the drift figures are based on.",
            "# TYPE rased_anomaly_drift_window gauge",
            f"rased_anomaly_drift_window{{{label}}} {self.window_size()}",
        ]
        psi = self.psi()
        if psi is not None:
            lines += [
                "# HELP rased_anomaly_feature_psi Population Stability Index of each feature against "
                "the training data (above 0.25: retrain).",
                "# TYPE rased_anomaly_feature_psi gauge",
            ]
            lines += [f'rased_anomaly_feature_psi{{{label},feature="{f}"}} {v}' for f, v in psi.items()]
        return "\n".join(lines) + "\n"


def _shares(column: np.ndarray, cut: np.ndarray) -> np.ndarray:
    counts = np.bincount(np.searchsorted(cut, column, side="right"), minlength=len(cut) + 1)
    return counts / max(len(column), 1)


def _psi(expected: np.ndarray, actual: np.ndarray) -> float:
    e = np.maximum(expected, _EMPTY)
    a = np.maximum(actual, _EMPTY)
    return float(sum((ai - ei) * math.log(ai / ei) for ai, ei in zip(a, e, strict=True)))
