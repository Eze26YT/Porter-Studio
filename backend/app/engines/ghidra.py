from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time
from pathlib import Path
from typing import Any


DEFAULT_TIMEOUT_SECONDS = 1800
DEFAULT_MAX_INPUT_BYTES = 1024 * 1024 * 1024


class GhidraAnalysisError(RuntimeError):
    pass


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def run_analysis(
    input_file: str | Path,
    output_dir: str | Path,
    ghidra_home: str | Path,
    *,
    timeout_seconds: int = DEFAULT_TIMEOUT_SECONDS,
    max_input_bytes: int = DEFAULT_MAX_INPUT_BYTES,
    max_cpu: int = 2,
) -> dict[str, Any]:
    """Run Ghidra Headless on one untrusted file; never invokes a shell.

    The caller must provide an isolated, disposable worker/container. This
    function applies application-level bounds but is not itself a sandbox.
    """
    source_arg = Path(input_file)
    if source_arg.is_symlink():
        raise GhidraAnalysisError("Input symlinks are not accepted.")
    source = source_arg.resolve(strict=True)
    if not source.is_file():
        raise GhidraAnalysisError("Input must be a regular file.")
    if source.stat().st_size <= 0:
        raise GhidraAnalysisError("Empty input files are not supported.")
    if source.stat().st_size > max_input_bytes:
        raise GhidraAnalysisError("Input exceeds the configured size limit.")
    if timeout_seconds < 1 or timeout_seconds > 7200:
        raise GhidraAnalysisError("Timeout must be between 1 and 7200 seconds.")
    if max_cpu < 1 or max_cpu > 8:
        raise GhidraAnalysisError("CPU limit must be between 1 and 8.")

    home = Path(ghidra_home).resolve(strict=True)
    headless = home / "support" / "analyzeHeadless"
    if not headless.is_file():
        raise GhidraAnalysisError("Ghidra support/analyzeHeadless was not found.")
    if not os.access(headless, os.X_OK):
        raise GhidraAnalysisError("Ghidra analyzeHeadless is not executable.")

    destination_arg = Path(output_dir)
    if destination_arg.exists() and destination_arg.is_symlink():
        raise GhidraAnalysisError("Output directory symlinks are not accepted.")
    destination = destination_arg.resolve()
    destination.mkdir(parents=True, exist_ok=True)
    if any(destination.iterdir()):
        raise GhidraAnalysisError("Output directory must be empty.")
    if destination == source.parent or source.is_relative_to(destination):
        raise GhidraAnalysisError("Input and output workspaces must be separate.")

    project_dir = destination / "project"
    project_dir.mkdir()
    project_name = "porter_analysis"
    log_path = destination / "ghidra.log"
    started = time.monotonic()
    reverse_report_path = destination / "reverse_engineering.json"
    script_path = home.parent / "porter" / "scripts"
    command = [
        str(headless), str(project_dir), project_name,
        "-import", str(source),
        "-analysisTimeoutPerFile", str(timeout_seconds),
        "-max-cpu", str(max_cpu),
        "-log", str(log_path),
        "-scriptPath", str(script_path),
        "-postScript", "PorterReport.java", str(reverse_report_path),
    ]

    java_home = os.getenv("JAVA_HOME", "")
    java_bin = str(Path(java_home) / "bin") if java_home else "/usr/bin"
    safe_env = {
        "PATH": java_bin + os.pathsep + "/usr/bin:/bin",
        "JAVA_HOME": java_home,
        "HOME": str(destination),
        "TMPDIR": str(destination),
        "LANG": "C.UTF-8",
        "GHIDRA_MAXMEM": "2G",
        "GHIDRA_HEADLESS_MAXMEM": "2G",
    }
    status = "FAILED"
    return_code: int | None = None
    error: str | None = None
    stdout = ""
    stderr = ""
    try:
        result = subprocess.run(
            command,
            cwd=destination,
            env=safe_env,
            stdin=subprocess.DEVNULL,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=timeout_seconds + 120,
            check=False,
        )
        return_code = result.returncode
        stdout, stderr = result.stdout, result.stderr
        if return_code == 0:
            status = "COMPLETED"
        else:
            error = f"Ghidra exited with code {return_code}."
    except subprocess.TimeoutExpired as exc:
        error = "Ghidra exceeded the worker timeout."
        stdout = (exc.stdout or b"").decode("utf-8", "replace") if isinstance(exc.stdout, bytes) else (exc.stdout or "")
        stderr = (exc.stderr or b"").decode("utf-8", "replace") if isinstance(exc.stderr, bytes) else (exc.stderr or "")
    except OSError as exc:
        error = f"Unable to start Ghidra: {type(exc).__name__}."

    (destination / "stdout.log").write_text(stdout, encoding="utf-8")
    (destination / "stderr.log").write_text(stderr, encoding="utf-8")
    reverse_engineering: dict[str, Any] | None = None
    reverse_report_error: str | None = None
    if status == "COMPLETED":
        try:
            if reverse_report_path.is_file():
                reverse_engineering = json.loads(reverse_report_path.read_text(encoding="utf-8"))
            else:
                reverse_report_error = "The post-analysis script did not create its JSON output."
        except (OSError, json.JSONDecodeError) as exc:
            reverse_report_error = f"Unable to read the reverse-engineering report: {type(exc).__name__}."

    report = {
        "engine": "Ghidra Headless",
        "engine_version": None,
        "status": status,
        "input_name": source.name,
        "input_size_bytes": source.stat().st_size,
        "input_sha256": sha256_file(source),
        "elapsed_seconds": round(time.monotonic() - started, 3),
        "exit_code": return_code,
        "timeout_seconds": timeout_seconds,
        "max_cpu": max_cpu,
        "log_files": ["ghidra.log", "stdout.log", "stderr.log"],
        "project_directory": "project",
        "error": error,
        "reverse_engineering_report": reverse_report_path.name if reverse_engineering else None,
        "reverse_engineering_report_error": reverse_report_error,
        "reverse_engineering": reverse_engineering,
        "limitations": [
            "Static analysis only; this does not port or rebuild the input as an Android APK.",
            "The caller must enforce container, filesystem, network, memory, CPU, and process isolation.",
        ],
    }
    (destination / "report.json").write_text(
        json.dumps(report, indent=2, ensure_ascii=False) + "\n",
        encoding="utf-8",
    )
    if status != "COMPLETED":
        raise GhidraAnalysisError(error or "Ghidra analysis failed.")
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description="Run bounded Ghidra Headless analysis.")
    parser.add_argument("--input", required=True)
    parser.add_argument("--output", required=True)
    parser.add_argument("--ghidra-home", default=os.getenv("GHIDRA_HOME", "/opt/ghidra"))
    parser.add_argument("--timeout", type=int, default=DEFAULT_TIMEOUT_SECONDS)
    parser.add_argument("--max-input-bytes", type=int, default=DEFAULT_MAX_INPUT_BYTES)
    parser.add_argument("--max-cpu", type=int, default=2)
    args = parser.parse_args()
    try:
        report = run_analysis(
            args.input, args.output, args.ghidra_home,
            timeout_seconds=args.timeout,
            max_input_bytes=args.max_input_bytes,
            max_cpu=args.max_cpu,
        )
        print(json.dumps(report, ensure_ascii=False))
        return 0
    except (GhidraAnalysisError, OSError, ValueError) as exc:
        print(json.dumps({"engine": "Ghidra Headless", "status": "FAILED", "error": str(exc)}), file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
