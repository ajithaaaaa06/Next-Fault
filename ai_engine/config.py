"""Reads ../config.properties (shared with the Java dashboard).
Any value can be overridden with an environment variable, e.g. MPLS_DB_PASSWORD."""
import os
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def _load():
    props = {}
    p = ROOT / "config.properties"
    if p.exists():
        for line in p.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            props[k.strip()] = v.strip()
    return props


_P = _load()


def _get(key, default):
    env = "MPLS_" + key.upper().replace(".", "_")
    return os.environ.get(env, _P.get(key, default))


class CFG:
    db_host = _get("db.host", "localhost")
    db_port = int(_get("db.port", "3306"))
    db_name = _get("db.name", "mpls_copilot")
    db_user = _get("db.user", "root")
    db_password = _get("db.password", "")
    ai_host = _get("ai.host", "127.0.0.1")
    ai_port = int(_get("ai.port", "5000"))
    ollama_url = _get("ollama.url", "http://localhost:11434").rstrip("/")
    ollama_model = _get("ollama.model", "llama3")
    ollama_timeout = int(_get("ollama.timeout_seconds", "180"))
    telemetry_source = _get("telemetry.source", "simulator").lower()
    containerlab_gnmi_host = _get("containerlab.gnmi_host", "127.0.0.1")
    containerlab_gnmi_user = _get("containerlab.gnmi_user", "admin")
    containerlab_gnmi_password = _get("containerlab.gnmi_password", "")
    containerlab_wsl_distro = _get("containerlab.wsl_distro", "Ubuntu-20.04")
    tick_seconds = float(_get("sim.tick_seconds", "2"))
    minutes_per_tick = int(_get("sim.minutes_per_tick", "1"))
    schema_file = ROOT / "database" / "schema.sql"
    model_dir = Path(__file__).resolve().parent / "models"
