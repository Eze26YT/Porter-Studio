# Build with a verified official Ghidra distribution archive:
# docker build --build-arg GHIDRA_ARCHIVE_URL=... --build-arg GHIDRA_SHA256=... .
FROM eclipse-temurin:25-jre

ARG GHIDRA_ARCHIVE_URL
ARG GHIDRA_SHA256
ENV GHIDRA_HOME=/opt/ghidra
WORKDIR /opt/porter

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl unzip python3 \
    && rm -rf /var/lib/apt/lists/* \
    && test -n "$GHIDRA_ARCHIVE_URL" \
    && test -n "$GHIDRA_SHA256" \
    && curl --fail --location --retry 3 "$GHIDRA_ARCHIVE_URL" -o /tmp/ghidra.zip \
    && echo "$GHIDRA_SHA256  /tmp/ghidra.zip" | sha256sum --check --status \
    && mkdir -p "$GHIDRA_HOME" \
    && unzip -q /tmp/ghidra.zip -d /opt/ghidra-unpack \
    && ghidra_dir="$(find /opt/ghidra-unpack -mindepth 1 -maxdepth 1 -type d | head -n 1)" \
    && test -n "$ghidra_dir" \
    && cp -a "$ghidra_dir"/. "$GHIDRA_HOME"/ \
    && rm -rf /tmp/ghidra.zip /opt/ghidra-unpack \
    && useradd --create-home --uid 10001 --shell /usr/sbin/nologin porter \
    && mkdir -p /work && chown -R porter:porter /opt/porter /work "$GHIDRA_HOME"

COPY --chown=porter:porter backend/app/engines/ghidra.py /opt/porter/ghidra_adapter.py
USER porter
ENV HOME=/work GHIDRA_MAXMEM=2G GHIDRA_HEADLESS_MAXMEM=2G
WORKDIR /work
ENTRYPOINT ["python3", "/opt/porter/ghidra_adapter.py"]
