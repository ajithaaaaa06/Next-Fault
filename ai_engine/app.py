"""Air-Gapped Predictive Copilot - AI engine (Flask REST API on localhost:5000).

Run:  python app.py
"""
import logging
import threading
import time

from flask import Flask, jsonify, request

import copilot
import containerlab
import db
import seed
import store
from config import CFG
from models import (Engine, HAS_TF, W, classify, if_features, link_arrays, lstm_inputs,
                    risk_label, severity_from)
from seed import LINK_BY_ID, LINKS
from store import LOCK, STATE, fmt

logging.basicConfig(level=logging.INFO, format="%(asctime)s  %(levelname)-7s %(name)s: %(message)s")
log = logging.getLogger("engine")
app = Flask(__name__)
ENGINE = Engine()
LAST_SCORED = {}
CLAB_COLLECTOR = containerlab.ContainerlabCollector() if CFG.telemetry_source == "containerlab" else None


def set_phase(phase, msg):
    with LOCK:
        STATE["phase"], STATE["message"] = phase, msg
    log.info(msg)


# ------------------------------------------------------------------ analysis
def anomaly_rows(lid, rows, df, after=None, skip_first=5):
    out = []
    u, l, p, j = link_arrays(rows, lid)
    for i, r in enumerate(rows):
        if i < skip_first or df[i] >= 0 or (after is not None and r[0] <= after):
            continue
        typ = classify(u[i], l[i], p[i], j[i])
        sev = severity_from(df[i], u[i], l[i], p[i])
        det = (f"util {u[i] * 100:.0f}%, latency {r[2]:.0f} ms, loss {p[i]:.2f}%, jitter {j[i]:.1f} ms")
        out.append((lid, r[0], typ, sev, float(-df[i]), det))
    return out


def backfill_anomalies(conn):
    if ENGINE.iforest is None:
        return
    cur = conn.cursor()
    for lid in LINK_BY_ID:
        cur.execute("SELECT ts, bandwidth_mbps, latency_ms, packet_loss_pct, jitter_ms FROM telemetry "
                    "WHERE source=%s AND link_id=%s ORDER BY ts", (CFG.telemetry_source, lid))
        rows = cur.fetchall()
        if len(rows) < 20:
            continue
        u, l, p, j = link_arrays(rows, lid)
        df = ENGINE.score(u, l, p, j)
        ins = anomaly_rows(lid, rows, df)
        cur.executemany("INSERT IGNORE INTO anomalies "
                        "(link_id, source, ts, anomaly_type, severity, score, details) "
                        "VALUES (%s,%s,%s,%s,%s,%s,%s)",
                        [(row[0], CFG.telemetry_source, *row[1:]) for row in ins])
        LAST_SCORED[lid] = rows[-1][0]
    conn.commit()
    cur.close()


def analyse_once(conn):
    conn.commit()          # end any old read snapshot so we always see the newest telemetry
    latest = store.latest_ts(conn)
    if latest is None or STATE["analysed_ts"] == latest:
        return
    cur = conn.cursor()
    windows, lids, snap = [], [], {}
    for lid in LINK_BY_ID:
        cur.execute("SELECT ts, bandwidth_mbps, latency_ms, packet_loss_pct, jitter_ms FROM telemetry "
                    "WHERE source=%s AND link_id=%s ORDER BY ts DESC LIMIT 60",
                    (CFG.telemetry_source, lid))
        rows = cur.fetchall()[::-1]
        if not rows:
            continue
        u, l, p, j = link_arrays(rows, lid)
        df = ENGINE.score(u, l, p, j) if ENGINE.iforest is not None and len(rows) >= W else None
        ins = anomaly_rows(lid, rows, df, after=LAST_SCORED.get(lid)) if df is not None else []
        if ins:
            cur.executemany("INSERT IGNORE INTO anomalies "
                            "(link_id, source, ts, anomaly_type, severity, score, details) "
                            "VALUES (%s,%s,%s,%s,%s,%s,%s)",
                            [(row[0], CFG.telemetry_source, *row[1:]) for row in ins])
        if df is not None:
            LAST_SCORED[lid] = rows[-1][0]
        if len(rows) >= W:
            windows.append(lstm_inputs(u, l, p, j)[-W:])
            lids.append(lid)
        # Severity across the last three samples is considered active.
        recent_sev = None
        for i in range(max(0, len(rows) - 3), len(rows)):
            if df is not None and i >= 5 and df[i] < 0:
                sv = severity_from(df[i], u[i], l[i], p[i])
                if recent_sev is None or store.SEV_RANK[sv] > store.SEV_RANK[recent_sev]:
                    recent_sev = sv
        link = LINK_BY_ID[lid]
        snap[lid] = {
            "link_id": lid, "alias": link[1], "name": link[2], "short_name": link[3], "capacity_mbps": link[4],
            "latest": {"ts": fmt(rows[-1][0]), "bandwidth_mbps": rows[-1][1], "latency_ms": rows[-1][2],
                       "packet_loss_pct": rows[-1][3], "jitter_ms": rows[-1][4], "utilisation": round(float(u[-1]), 3)},
            "active_severity": recent_sev,
            "anomaly_type": classify(u[-1], l[-1], p[-1], j[-1]) if recent_sev else None,
            "forecast_available": ENGINE.backend is not None and len(rows) >= W,
        }
    for snapshot in snap.values():
        if snapshot["forecast_available"]:
            continue
        severity = snapshot["active_severity"]
        snapshot.update(
            p15=None, p30=None, risk="UNAVAILABLE",
            status=("critical" if severity == "high" else
                    "degraded" if severity is not None else
                    "healthy" if ENGINE.iforest is not None else "warming"),
        )
    if windows and ENGINE.backend is not None:
        probs = ENGINE.predict(windows)
        preds = []
        for lid, (p15, p30) in zip(lids, probs):
            p15, p30 = float(p15), float(p30)
            s = snap[lid]
            risk = risk_label(p15)
            sev = s["active_severity"]
            status = ("critical" if (sev == "high" or p15 >= 0.70) else
                      "degraded" if (sev is not None or p15 >= 0.35) else "healthy")
            s.update(p15=round(p15, 3), p30=round(p30, 3), risk=risk, status=status,
                     forecast_available=True)
            preds.append((lid, CFG.telemetry_source, latest, p15, p30, risk,
                          ENGINE.meta.get("forecaster", "")[:40]))
        cur.executemany(
            "INSERT IGNORE INTO predictions (link_id, source, ts, p15, p30, risk, model) "
            "VALUES (%s,%s,%s,%s,%s,%s,%s)",
            preds,
        )
    conn.commit()
    cur.close()
    with LOCK:
        STATE["links"], STATE["sim_time"], STATE["analysed_ts"] = snap, fmt(latest), latest


def worker():
    """Prepare the selected data source, then collect and analyse its telemetry."""
    while True:
        try:
            set_phase("seeding", "Preparing MySQL database...")
            db.init_schema()
            conn = db.connect()
            seed.ensure_links(conn)
            if CFG.telemetry_source == "containerlab":
                set_phase("training", "Containerlab mode: synthetic seeding disabled; preparing real-data models...")
                ENGINE.load_or_train(conn)
                if ENGINE.iforest is not None:
                    backfill_anomalies(conn)
                set_phase("waiting_for_telemetry", ENGINE.meta.get(
                    "forecaster", "Waiting for live Containerlab telemetry"))
            else:
                cur = conn.cursor()
                cur.execute("SELECT COUNT(*) FROM telemetry WHERE source=%s", (CFG.telemetry_source,))
                n = cur.fetchone()[0]
                cur.close()
                if n < 3000:
                    set_phase("seeding", "First start: generating 36 h of simulator telemetry history...")
                    log.info("Seeded %d rows", seed.seed_history(conn, hours=36))
                set_phase("training", "Training / loading AI models (Isolation Forest + %s)..."
                          % ("LSTM" if HAS_TF else "forecaster"))
                ENGINE.load_or_train(conn)
                cur = conn.cursor()
                cur.execute("SELECT COUNT(*) FROM anomalies WHERE source=%s", (CFG.telemetry_source,))
                if cur.fetchone()[0] == 0:
                    set_phase("training", "Scanning history for anomalies...")
                    backfill_anomalies(conn)
                cur.close()
                set_phase("ready", "AI engine ready")
            while True:
                if CLAB_COLLECTOR is not None:
                    try:
                        points = CLAB_COLLECTOR.collect()
                    except RuntimeError as e:
                        log.warning("Containerlab telemetry unavailable; retrying: %s", e)
                        set_phase("waiting_for_telemetry", f"Waiting for Containerlab telemetry: {e}")
                        time.sleep(max(5.0, CFG.tick_seconds))
                        continue
                    cur = conn.cursor()
                    cur.executemany(
                        "INSERT INTO telemetry "
                        "(link_id, source, ts, bandwidth_mbps, latency_ms, packet_loss_pct, jitter_ms) "
                        "VALUES (%s,%s,%s,%s,%s,%s,%s)",
                        [(point[0], CFG.telemetry_source, *point[1:]) for point in points],
                    )
                    conn.commit()
                    cur.close()
                    ENGINE.load_or_train(conn)
                    if STATE["phase"] != "ready":
                        set_phase("ready", "AI engine connected; " + ENGINE.meta.get(
                            "forecaster", "analysing live Containerlab telemetry"))
                analyse_once(conn)
                time.sleep(max(0.5, CFG.tick_seconds / 2))
        except Exception as e:
            log.exception("Engine loop error")
            set_phase("error", f"{type(e).__name__}: {e}  (is MySQL running? check config.properties)")
            time.sleep(5)


# ------------------------------------------------------------------ REST API
@app.after_request
def no_cache(resp):
    resp.headers["Cache-Control"] = "no-store"
    return resp


@app.get("/api/health")
def health():
    up, names = copilot.ollama_status()
    with LOCK:
        phase, msg = STATE["phase"], STATE["message"]
    return jsonify({
        "phase": phase, "message": msg, "ready": phase == "ready",
        "anomaly_model": "Isolation Forest (scikit-learn)",
        "forecaster": ENGINE.meta.get("forecaster", "not trained yet"),
        "model_meta": ENGINE.meta,
        "llm": {"running": up, "model": CFG.ollama_model, "model_ready": copilot.model_ready()},
        "telemetry_source": CFG.telemetry_source,
    })


@app.get("/api/status")
def status():
    with LOCK:
        links = [dict(STATE["links"][l[0]]) for l in LINKS if l[0] in STATE["links"]]
        sim_time, phase = STATE["sim_time"], STATE["phase"]
    healthy = sum(1 for x in links if x.get("status") == "healthy")
    active = sum(1 for x in links if x.get("active_severity"))
    forecast_links = [link for link in links if link.get("forecast_available")]
    top = max(forecast_links, key=lambda x: x.get("p15", 0), default=None)
    kpis = {
        "links_total": len(links), "links_healthy": healthy, "active_anomalies": active,
        "max_risk": top.get("p15", 0) if top else None,
        "max_risk_link": top["link_id"] if top else None,
        "forecast_available": bool(forecast_links),
        "avg_latency_ms": round(sum(x["latest"]["latency_ms"] for x in links) / len(links), 1) if links else 0,
        "total_throughput_mbps": round(sum(x["latest"]["bandwidth_mbps"] for x in links), 0) if links else 0,
    }
    return jsonify({"phase": phase, "sim_time": sim_time, "links": links, "kpis": kpis})


@app.get("/api/anomalies")
def anomalies():
    conn = db.connect()
    try:
        data = store.incidents(conn, int(request.args.get("minutes", 720)), int(request.args.get("limit", 30)),
                               request.args.get("link"))
    finally:
        conn.close()
    return jsonify(data)


@app.get("/api/predictions/history")
def pred_history():
    lid = request.args.get("link", "LK-101")
    n = int(request.args.get("points", 90))
    conn = db.connect()
    try:
        cur = conn.cursor()
        cur.execute("SELECT ts, p15, p30 FROM predictions "
                    "WHERE source=%s AND link_id=%s ORDER BY ts DESC LIMIT %s",
                    (CFG.telemetry_source, lid, n))
        rows = cur.fetchall()[::-1]
        cur.close()
    finally:
        conn.close()
    return jsonify([{"ts": fmt(r[0]), "p15": r[1], "p30": r[2]} for r in rows])


@app.post("/api/ask")
def ask():
    payload = request.get_json(silent=True)
    if not isinstance(payload, dict):
        return jsonify({"error": "Request body must be a JSON object."}), 400
    q = payload.get("question", "")
    if not isinstance(q, str):
        return jsonify({"error": "question must be a string."}), 400
    link_id = payload.get("link_id")
    if link_id is not None:
        if not isinstance(link_id, str):
            return jsonify({"error": "link_id must be a string."}), 400
        link_id = link_id.strip().upper() or None
        if link_id is not None and link_id not in LINK_BY_ID:
            return jsonify({"error": f"Unknown link_id: {link_id}"}), 400
    conn = db.connect()
    try:
        res = copilot.answer(q, conn, link_id)
        cur = conn.cursor()
        cur.execute("INSERT INTO query_log (question, answer, engine) VALUES (%s,%s,%s)", (q, res["answer"], res["engine"]))
        conn.commit()
        cur.close()
    finally:
        conn.close()
    return jsonify(res)


@app.post("/api/retrain")
def retrain():
    def job():
        set_phase("training", "Re-training models on current history...")
        conn = db.connect()
        try:
            ENGINE.train(conn)
        finally:
            conn.close()
        set_phase("ready", "AI engine ready")
    threading.Thread(target=job, daemon=True).start()
    return jsonify({"started": True})


if __name__ == "__main__":
    print("=" * 62)
    print(" NEXT FAULT - AI engine")
    print(f" REST API : http://{CFG.ai_host}:{CFG.ai_port}   (localhost only)")
    print(f" MySQL    : {CFG.db_user}@{CFG.db_host}:{CFG.db_port}/{CFG.db_name}")
    print(f" Forecast : {'Keras LSTM' if HAS_TF else 'Gradient Boosting (install TensorFlow for LSTM)'}")
    print("=" * 62)
    threading.Thread(target=worker, daemon=True).start()
    app.run(host=CFG.ai_host, port=CFG.ai_port, threaded=True, use_reloader=False)
