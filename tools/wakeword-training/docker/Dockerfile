FROM python:3.10.16-slim-bookworm@sha256:f9fd9a142c9e3bc54d906053b756eb7e7e386ee1cf784d82c251cf640c502512

ARG OPENWAKEWORD_COMMIT=368c03716d1e92591906a84949bc477f3a834455

ENV DEBIAN_FRONTEND=noninteractive \
    PIP_DISABLE_PIP_VERSION_CHECK=1 \
    PIP_NO_CACHE_DIR=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

RUN apt-get update \
    && apt-get install --yes --no-install-recommends ca-certificates git libgomp1 \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.lock /tmp/requirements.lock

# The CPU-only wheel avoids pulling CUDA libraries into this CPU smoke-test image.
RUN python -m pip install --extra-index-url https://download.pytorch.org/whl/cpu torch==2.2.2+cpu \
    && python -m pip install --requirement /tmp/requirements.lock

RUN git clone https://github.com/dscripka/openWakeWord.git /opt/openWakeWord \
    && git -C /opt/openWakeWord checkout --detach "${OPENWAKEWORD_COMMIT}" \
    && test "$(git -C /opt/openWakeWord rev-parse HEAD)" = "${OPENWAKEWORD_COMMIT}" \
    && python -m pip install --no-deps /opt/openWakeWord

WORKDIR /workspace

ENTRYPOINT ["python", "scripts/smoke_test.py"]
