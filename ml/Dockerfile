# Anomaly service (T-4.4, ADR-0011). The model is trained while the image is built, from the
# seeded fake data, so every build of the same commit serves the same model version.
FROM python:3.13-slim

ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1 MODEL_PATH=/app/model/model.pkl
WORKDIR /app

COPY pyproject.toml README.md ./
COPY rased_ml ./rased_ml
RUN pip install . \
    && python -m rased_ml.train --seed 42 --data /tmp/payments.csv --out "$MODEL_PATH" \
    && rm /tmp/payments.csv \
    && useradd --uid 10001 --no-create-home rased \
    # pip is not needed to run the service, and it carries its own copies of urllib3, msgpack and
    # setuptools code that Trivy flags (T-6.4). Removing it leaves nothing to patch.
    && python -m pip uninstall --yes pip

USER rased
EXPOSE 8000
HEALTHCHECK --interval=10s --timeout=3s --retries=10 \
  CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=2)"
CMD ["uvicorn", "rased_ml.service:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1"]
