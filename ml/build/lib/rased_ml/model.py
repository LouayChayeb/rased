"""The anomaly model (T-4.4, FR-MON-04): an Isolation Forest with plain-words reasons.

An Isolation Forest learns what ordinary payments look like without labels: a payment that is
easy to separate from the rest by a few random cuts is unusual. Labels are never used for
training, only for the evaluation report (T-4.5).

- **Score**: the share of training payments that look less unusual than this one, from 0 to 1.
  0.99 means "more unusual than 99% of the payments the model learned from".
- **Top reasons**: the features furthest above their typical value (robust z-score: distance from
  the median in units of the median absolute deviation), as shares that add up to 1.
- **Version**: written into every decision, so replay knows which model scored it.
"""

from __future__ import annotations

import pickle
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from sklearn.ensemble import IsolationForest

from rased_ml.drift import Reference
from rased_ml.features import FEATURES

MODEL_NAME = "anomaly-iforest"
MODEL_RELEASE = "1.1.0"
TOP_REASONS = 3
SPREAD_FLOOR = 0.5
# Each tree learns from this many payments. The usual 256 almost never includes a night-time
# payment, so trees could not tell night from day and missed "huge amount at 2 AM" (T-4.5 report).
SAMPLES_PER_TREE = 4096
_QUANTILES = 2001


@dataclass(frozen=True)
class Reason:
    feature: str
    contribution: float


@dataclass(frozen=True)
class Scored:
    score: float
    top_reasons: list[Reason]
    model_version: str


class AnomalyModel:
    def __init__(
        self, forest: IsolationForest, medians, spreads, quantiles, version: str, reference: Reference
    ) -> None:
        self._forest = forest
        self.reference = reference
        self._medians = np.asarray(medians, dtype=float)
        self._spreads = np.asarray(spreads, dtype=float)
        self._quantiles = np.asarray(quantiles, dtype=float)
        self.version = version

    @staticmethod
    def train(rows: list[dict[str, float]], seed: int) -> AnomalyModel:
        x = _matrix(rows)
        forest = IsolationForest(n_estimators=200, max_samples=min(SAMPLES_PER_TREE, len(x)), random_state=seed).fit(x)
        medians = np.median(x, axis=0)
        mad = np.median(np.abs(x - medians), axis=0) * 1.4826
        # Binary or mostly constant features (isNight, newCountry) have no spread: fall back to the
        # standard deviation, and never divide by less than half a unit, so a rare yes/no flag
        # can't drown out a large, meaningful deviation such as a 30-times-usual amount.
        spreads = np.maximum(np.where(mad > 0, mad, x.std(axis=0)), SPREAD_FLOOR)
        unusual = -forest.score_samples(x)
        quantiles = np.quantile(unusual, np.linspace(0, 1, _QUANTILES))
        version = f"{MODEL_NAME}-{MODEL_RELEASE}+seed{seed}"
        return AnomalyModel(forest, medians, spreads, quantiles, version, Reference.fit(FEATURES, x))

    def score(self, features: dict[str, float]) -> Scored:
        return self.score_many([features])[0]

    def score_many(self, rows: list[dict[str, float]]) -> list[Scored]:
        x = _matrix(rows)
        unusual = self._flat_forest().unusual(x)
        ranks = np.searchsorted(self._quantiles, unusual, side="right") / len(self._quantiles)
        z = np.maximum((x - self._medians) / self._spreads, 0.0)
        results = []
        for rank, row_z in zip(ranks, z, strict=True):
            total = float(row_z.sum())
            order = sorted(range(len(FEATURES)), key=lambda i: (-row_z[i], FEATURES[i]))[:TOP_REASONS]
            reasons = [
                Reason(FEATURES[i], round(float(row_z[i]) / total, 4) if total > 0 else 0.0)
                for i in order
                if total > 0 and row_z[i] > 0
            ]
            results.append(Scored(round(float(min(rank, 1.0)), 4), reasons, self.version))
        return results

    def _flat_forest(self) -> _FlatForest:
        flat = getattr(self, "_flat", None)
        if flat is None:
            flat = self._flat = _FlatForest(self._forest)
        return flat

    def __getstate__(self) -> dict:
        # The flat copy is rebuilt after loading; the file keeps only the forest itself.
        state = self.__dict__.copy()
        state.pop("_flat", None)
        return state

    def save(self, path: Path) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open("wb") as f:
            pickle.dump(self, f)

    @staticmethod
    def load(path: Path) -> AnomalyModel:
        # Only ever our own file, built into the image by `rased_ml.train` (never user input).
        with path.open("rb") as f:
            model = pickle.load(f)  # noqa: S301
        if not isinstance(model, AnomalyModel):
            raise TypeError(f"{path} does not hold an AnomalyModel")
        return model


def _matrix(rows: list[dict[str, float]]) -> np.ndarray:
    return np.array([[float(r[f]) for f in FEATURES] for r in rows], dtype=float)


class _FlatForest:
    """The same forest as arrays, scored for all trees at once (T-6.1).

    ``IsolationForest.score_samples`` walks the 200 trees one by one in Python: about 10 ms for one
    payment, so one worker could not keep up with 100 payments a second inside the backend's 50 ms
    limit. Here every tree takes one step down per loop, for all trees together, so a payment
    costs a dozen numpy operations. The answer is the same number: ``test_model`` compares the two
    on thousands of payments.
    """

    def __init__(self, forest: IsolationForest) -> None:
        trees = [t.tree_ for t in forest.estimators_]
        if any(len(f) != forest.n_features_in_ for f in forest.estimators_features_):
            raise ValueError("trees trained on a subset of the features are not supported")
        size = max(t.node_count for t in trees)
        n = len(trees)
        self._feature = np.zeros((n, size), dtype=np.intp)
        self._threshold = np.zeros((n, size))
        self._left = np.zeros((n, size), dtype=np.intp)
        self._right = np.zeros((n, size), dtype=np.intp)
        self._path = np.zeros((n, size))
        self._columns = np.array(forest.estimators_features_, dtype=np.intp)
        depth_max = 0
        for i, t in enumerate(trees):
            k = t.node_count
            leaf = t.children_left[:k] == -1
            # A leaf points to itself, so the walk can run a fixed number of steps.
            self._feature[i, :k] = np.where(leaf, 0, t.feature[:k])
            self._threshold[i, :k] = t.threshold[:k]
            self._left[i, :k] = np.where(leaf, np.arange(k), t.children_left[:k])
            self._right[i, :k] = np.where(leaf, np.arange(k), t.children_right[:k])
            # compute_node_depths counts the root as 1; steps from the root are one less.
            depth = t.compute_node_depths()[:k]
            depth_max = max(depth_max, int(depth.max()) - 1)
            self._path[i, :k] = depth + _average_path_length(t.n_node_samples[:k]) - 1.0
        self._steps = depth_max
        self._rows = np.arange(n)
        self._denominator = n * _average_path_length(np.array([forest.max_samples_]))[0]

    def unusual(self, x: np.ndarray) -> np.ndarray:
        """``-forest.score_samples(x)``: higher means more unusual."""
        # The trees compare in float32, as scikit-learn does.
        x32 = x.astype(np.float32).astype(np.float64)
        out = np.empty(len(x32))
        for j, row in enumerate(x32):
            cols = row[self._columns]
            node = np.zeros(len(self._rows), dtype=np.intp)
            for _ in range(self._steps):
                value = cols[self._rows, self._feature[self._rows, node]]
                go_left = value <= self._threshold[self._rows, node]
                node = np.where(go_left, self._left[self._rows, node], self._right[self._rows, node])
            # Added tree by tree, in order, like scikit-learn, so the sum is the same to the last bit.
            depths = np.cumsum(self._path[self._rows, node])[-1]
            out[j] = 2.0 ** (-depths / self._denominator)
        return out


def _average_path_length(n_samples: np.ndarray) -> np.ndarray:
    """Average depth of an unsuccessful search in a binary tree of n points (scikit-learn's formula)."""
    n = np.asarray(n_samples, dtype=float)
    out = np.zeros_like(n)
    out[n == 2] = 1.0
    big = n > 2
    out[big] = 2.0 * (np.log(n[big] - 1.0) + np.euler_gamma) - 2.0 * (n[big] - 1.0) / n[big]
    return out
