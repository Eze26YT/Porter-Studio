import json
from pathlib import Path
from types import SimpleNamespace

import pytest

from app.engines import ghidra


def setup_ghidra(tmp_path):
    home = tmp_path / "ghidra"
    headless = home / "support" / "analyzeHeadless"
    headless.parent.mkdir(parents=True)
    headless.write_text("#!/bin/sh\nexit 0\n", encoding="utf-8")
    headless.chmod(0o755)
    source = tmp_path / "fixture.exe"
    source.write_bytes(b"MZ" + b"\x00" * 64)
    return home, source


def test_runs_headless_with_fixed_args_and_writes_report(tmp_path, monkeypatch):
    home, source = setup_ghidra(tmp_path)
    output = tmp_path / "output"
    captured = {}

    def fake_run(command, **kwargs):
        captured["command"] = command
        captured["kwargs"] = kwargs
        reverse_path = Path(command[-1])
        reverse_path.write_text(json.dumps({
            "program": {"name": "fixture.exe"},
            "summary": {"function_count": 2},
            "functions": [{"name": "main"}],
            "memory_blocks": [],
            "strings": [],
            "symbols": [],
        }), encoding="utf-8")
        return SimpleNamespace(returncode=0, stdout="analysis complete", stderr="")

    monkeypatch.setattr(ghidra.subprocess, "run", fake_run)
    report = ghidra.run_analysis(source, output, home)

    assert report["status"] == "COMPLETED"
    assert report["input_sha256"]
    assert captured["kwargs"]["stdin"] is ghidra.subprocess.DEVNULL
    assert captured["kwargs"]["timeout"] == 1920
    assert "-import" in captured["command"]
    assert "-max-cpu" in captured["command"]
    assert "-postScript" in captured["command"]
    assert "PorterReport.java" in captured["command"]
    assert report["reverse_engineering"]["summary"]["function_count"] == 2
    assert captured["kwargs"].get("shell", False) is False
    assert json.loads((output / "report.json").read_text())["status"] == "COMPLETED"
    assert (output / "stdout.log").read_text() == "analysis complete"


def test_rejects_symlink_input(tmp_path):
    home, source = setup_ghidra(tmp_path)
    alias = tmp_path / "alias.exe"
    alias.symlink_to(source)
    with pytest.raises(ghidra.GhidraAnalysisError, match="symlinks"):
        ghidra.run_analysis(alias, tmp_path / "output", home)


def test_rejects_oversized_input(tmp_path):
    home, source = setup_ghidra(tmp_path)
    with pytest.raises(ghidra.GhidraAnalysisError, match="size limit"):
        ghidra.run_analysis(source, tmp_path / "output", home, max_input_bytes=10)


def test_rejects_nonempty_output_directory(tmp_path):
    home, source = setup_ghidra(tmp_path)
    output = tmp_path / "output"
    output.mkdir()
    (output / "existing.txt").write_text("do not overwrite")
    with pytest.raises(ghidra.GhidraAnalysisError, match="must be empty"):
        ghidra.run_analysis(source, output, home)


def test_timeout_is_recorded_as_failure(tmp_path, monkeypatch):
    home, source = setup_ghidra(tmp_path)
    output = tmp_path / "output"

    def fake_run(command, **kwargs):
        raise ghidra.subprocess.TimeoutExpired(command, kwargs["timeout"], output=b"partial")

    monkeypatch.setattr(ghidra.subprocess, "run", fake_run)
    with pytest.raises(ghidra.GhidraAnalysisError, match="timeout"):
        ghidra.run_analysis(source, output, home)
    report = json.loads((output / "report.json").read_text())
    assert report["status"] == "FAILED"
    assert "timeout" in report["error"].lower()
