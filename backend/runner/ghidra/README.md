# Ghidra Headless worker image

This is the first engine-specific worker adapter for Porter Studio. It performs **static reverse-engineering analysis** through Ghidra's `analyzeHeadless`; it does not translate machine code into an Android application and does not produce an APK.

## Build

The image is pinned to the official **Ghidra 12.2** release archive and its published SHA-256. The Dockerfile verifies the downloaded archive before extraction.

```sh
docker build -f backend/runner/ghidra/Dockerfile -t porter-ghidra-worker .
```

Pinned archive: `ghidra_12.2_PUBLIC_20261016.zip`  
Published SHA-256: `2c2cd776db3c1f6a097ba418922378ac3649cadd5e844a6f5f088ae628a7be67`

The image uses Java 25, as required by Ghidra 12.2. Do not replace the pinned archive with a floating `latest` download without updating and reviewing the checksum.

## Invoke

The container entrypoint accepts only fixed adapter arguments; it does not accept arbitrary commands or Ghidra options from a client.

```sh
docker run --rm \
  --network none \
  --read-only \
  --memory 4g --cpus 2 --pids-limit 128 \
  --tmpfs /tmp:rw,noexec,nosuid,size=512m \
  --mount type=bind,src="$INPUT_FILE",dst=/work/input.bin,readonly \
  --mount type=bind,src="$OUTPUT_DIR",dst=/work/output \
  porter-ghidra-worker \
  --input /work/input.bin --output /work/output --timeout 1800 --max-cpu 2
```

The runtime invocation above is an example hardening profile, not a deployed queue integration. Production must also enforce an external wall-clock deadline, filesystem quotas, no cloud credentials, no host sockets, no privileged mode, and cleanup after every job. Mount an empty writable output directory separately; adapt the command's output path to that mount.

## Output

- `report.json`: status, input SHA-256, size, elapsed time, limits, and error state.
- `ghidra.log`, `stdout.log`, `stderr.log`: diagnostic logs.
- `project/`: Ghidra project data for later report extraction or controlled follow-up processing.

A successful process exit means Ghidra completed its headless import/analysis command. It is not proof that every function was understood or that the file is portable. The report currently does not claim a generated APK.

## Safety and current integration boundary

- Input must be a regular non-symlink file and is size-limited.
- The adapter invokes a fixed argument vector with `shell=False`, a sanitized environment, timeout, and CPU cap.
- The adapter does not execute the target program.
- Ghidra itself parses attacker-controlled binary formats; run only in a disposable, unprivileged, network-isolated container with resource limits.
- This image is not yet connected to the API's job queue. API jobs remain `BLOCKED` until a separately authenticated worker dispatcher, queue, event channel, and artifact storage are implemented.

## Reverse-engineering report

The image also runs `PorterReport.java` after Ghidra's analysis. It writes
`reverse_engineering.json` containing the detected program format/language/compiler,
memory-block ranges and permissions, a bounded function inventory (up to 250),
function signatures and entry addresses, decompiled C for up to 10 functions
(with per-function time and output limits), a bounded list of strings, and a
bounded symbol list. The adapter embeds this JSON in `report.json` when available.
This report is intended as an initial triage artifact, not a complete disassembly
or proof of program behavior; the limits keep untrusted analysis jobs bounded.

The Android client translates the job status into a Porter Studio progress card.
Progress percentages are displayed only when the service reports them; the
analysis-complete state explicitly explains that Android adaptation and APK
build stages are not implemented by this Ghidra engine.
