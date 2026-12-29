"""MySQL helpers (local database only)."""
import re
import mysql.connector
from config import CFG


def connect(database=True):
    kw = dict(host=CFG.db_host, port=CFG.db_port, user=CFG.db_user,
              password=CFG.db_password, connection_timeout=10)
    if database:
        kw["database"] = CFG.db_name
    return mysql.connector.connect(**kw)


def init_schema():
    """Create tables and apply idempotent source-attribution migrations."""
    text = CFG.schema_file.read_text(encoding="utf-8")
    text = re.sub(r"--[^\n]*", "", text)
    text = text.replace("mpls_copilot", CFG.db_name)
    conn = connect(database=False)
    cur = conn.cursor()
    for stmt in [s.strip() for s in text.split(";") if s.strip()]:
        cur.execute(stmt)

    for table in ("telemetry", "anomalies", "predictions"):
        cur.execute(
            "SELECT COUNT(*) FROM information_schema.COLUMNS "
            "WHERE TABLE_SCHEMA=%s AND TABLE_NAME=%s AND COLUMN_NAME='source'",
            (CFG.db_name, table),
        )
        if cur.fetchone()[0] == 0:
            cur.execute(
                f"ALTER TABLE {table} ADD COLUMN source VARCHAR(32) "
                "NOT NULL DEFAULT 'simulator'"
            )

    cur.execute(
        "SELECT COUNT(*) FROM information_schema.STATISTICS "
        "WHERE TABLE_SCHEMA=%s AND TABLE_NAME='telemetry' AND INDEX_NAME='idx_source_link_ts'",
        (CFG.db_name,),
    )
    if cur.fetchone()[0] == 0:
        cur.execute("CREATE INDEX idx_source_link_ts ON telemetry (source, link_id, ts)")

    for table, old_index, new_index in (
        ("anomalies", "uq_anom", "uq_anom_source"),
        ("predictions", "uq_pred", "uq_pred_source"),
    ):
        cur.execute(
            "SELECT COUNT(*) FROM information_schema.STATISTICS "
            "WHERE TABLE_SCHEMA=%s AND TABLE_NAME=%s AND INDEX_NAME=%s",
            (CFG.db_name, table, old_index),
        )
        if cur.fetchone()[0] > 0:
            cur.execute(f"ALTER TABLE {table} DROP INDEX {old_index}")
        cur.execute(
            "SELECT COUNT(*) FROM information_schema.STATISTICS "
            "WHERE TABLE_SCHEMA=%s AND TABLE_NAME=%s AND INDEX_NAME=%s",
            (CFG.db_name, table, new_index),
        )
        if cur.fetchone()[0] == 0:
            cur.execute(
                f"ALTER TABLE {table} ADD UNIQUE KEY {new_index} (link_id, source, ts)"
            )
    conn.commit()
    cur.close()
    conn.close()
