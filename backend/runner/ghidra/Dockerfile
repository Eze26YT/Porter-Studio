# Builds from the pinned official Ghidra 12.2 archive; checksum verification is mandatory.
FROM eclipse-temurin:25-jdk

ARG GHIDRA_VERSION=12.2
ARG GHIDRA_ARCHIVE_URL=https://github.com/NationalSecurityAgency/ghidra/releases/download/Ghidra_12.2_build/ghidra_12.2_PUBLIC_20261016.zip
ARG GHIDRA_SHA256=2c2cd776db3c1f6a097ba418922378ac3649cadd5e844a6f5f088ae628a7be67
ENV GHIDRA_HOME=/opt/ghidra GHIDRA_VERSION=${GHIDRA_VERSION}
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
COPY --chown=porter:porter backend/runner/ghidra/PorterReport.java /opt/porter/scripts/PorterReport.java
USER porter
ENV HOME=/work GHIDRA_MAXMEM=2G GHIDRA_HEADLESS_MAXMEM=2G
WORKDIR /work
ENTRYPOINT ["python3", "/opt/porter/ghidra_adapter.py"]
