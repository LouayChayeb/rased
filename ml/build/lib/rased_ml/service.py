"""The anomaly service (T-4.4, ADR-0011): ``POST /score``, ``GET /health`` and ``GET /metrics``.

Run: ``MODEL_PATH=data/model.pkl uvicorn rased_ml.service:app --port 8000``. The backend calls it
with a short timeout; if it is down or slow, the payment is held (fail closed, ADR-0003).
"""

from __future__ import annotations

import os
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, Request
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, ConfigDict, Field

from rased_ml.drift import DriftMonitor
from rased_ml.model import AnomalyModel


class Features(BaseModel):
    """The features of one payment, as defined in ``rased_ml.features``. Unknown fields are refused."""

    model_config = ConfigDict(extra="forbid")

    logAmount: float  # noqa: N815 (JSON field names match the backend's)
    amountVsUsual: float  # noqa: N815
    isNight: float = Field(ge=0, le=1)  # noqa: N815
    txCount1h: float = Field(ge=0)  # noqa: N815
    txCount24h: float = Field(ge=0)  # noqa: N815
    nearLimitCount6h: float = Field(ge=0)  # noqa: N815
    newCountry: float = Field(ge=0, le=1)  # noqa: N815


class ScoreRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    features: Features


class TopReason(BaseModel):
    feature: str
    contribution: float


class ScoreResponse(BaseModel):
    score: float
    topReasons: list[TopReason]  # noqa: N815
    modelVersion: str  # noqa: N815


@asynccontextmanager
async def _lifespan(app: FastAPI):
    app.state.model = AnomalyModel.load(Path(os.environ.get("MODEL_PATH", "data/model.pkl")))
    app.state.drift = DriftMonitor(app.state.model.reference)
    yield


app = FastAPI(title="Rased anomaly model", version="1.1.0", lifespan=_lifespan)


@app.post("/score", response_model=ScoreResponse)
def score(body: ScoreRequest, request: Request) -> ScoreResponse:
    model: AnomalyModel = request.app.state.model
    row = body.features.model_dump()
    result = model.score(row)
    request.app.state.drift.observe(row)
    return ScoreResponse(
        score=result.score,
        topReasons=[TopReason(feature=r.feature, contribution=r.contribution) for r in result.top_reasons],
        modelVersion=result.model_version,
    )


@app.get("/health")
def health(request: Request) -> dict[str, str]:
    return {"status": "UP", "modelVersion": request.app.state.model.version}


@app.get("/metrics", response_class=PlainTextResponse)
def metrics(request: Request) -> str:
    """Prometheus text format: payments scored and the drift (PSI) of each feature."""
    return request.app.state.drift.prometheus(request.app.state.model.version)
