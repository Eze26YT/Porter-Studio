# Ghidra Headless worker image

This is the first engine-specific worker adapter for Porter Studio. It performs **static reverse-engineering analysis** through Ghidra's `analyzeHeadless`; it does not translate machine code into an Android application and does not produce an APK.

## Build

Use an official multi-platform Ghidra release archive and its published SHA-256. Supply both at build time; the Dockerfile deliberately refuses to build without a checksum.

```sh
docker build \
  --build-arg GHIDRA_ARCHIVE_URL="$GHIDRA_ARCHIVE_URL" \
  --build-arg GHIDRA_SHA256="$GHIDRA_SHA256" \
  -f backend/runner/ghidra/Dockerfile \
  -t porter-ghidra-worker .
```

The image uses Java 25 because current Ghidra 12.2 documentation specifies JDK 25. Select a release archive whose checksum and Java requirement have been verified before building the image. Do not use a floating `latest` download in production.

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
