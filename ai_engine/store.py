"""Shared in-memory state + reusable DB queries."""
import threading
from datetime import timedelta

from config import CFG
from seed import LINK_BY_ID

LOCK = threading.Lock()
STATE = {
    "phase": "starting",      # starting | seeding | training | ready | error
    "message": "Starting AI engine...",
    "sim_time": None,
    "links": {},               # link_id -> dict (see app.analyse_once)
    "analysed_ts": None,
}

SEV_RANK = {"low": 1, "medium": 2, "high": 3}


def fmt(ts):
    return ts.strftime("%Y-%m-%d %H:%M") if ts else None


def latest_ts(conn):
    cur = conn.cursor()
    cur.execute("SELECT MAX(ts) FROM telemetry WHERE source=%s", (CFG.telemetry_source,))
    r = cur.fetchone()[0]
    cur.close()
    return r


def recent_rows(conn, link_id, n):
    cur = conn.cursor()
    cur.execute("SELECT ts, bandwidth_mbps, latency_ms, packet_loss_pct, jitter_ms FROM telemetry "
                "WHERE source=%s AND link_id=%s ORDER BY ts DESC LIMIT %s",
                (CFG.telemetry_source, link_id, n))
    rows = cur.fetchall()[::-1]
    cur.close()
    return rows


def incidents(conn, minutes=720, limit=30, link_id=None):
    """Group consecutive anomaly rows (gap <= 6 sim-minutes) into incidents."""
    latest = latest_ts(conn)
    if latest is None:
        return []
    since = latest - timedelta(minutes=minutes)
    cur = conn.cursor()
    sql = ("SELECT link_id, ts, anomaly_type, severity, score FROM anomalies "
           "WHERE source=%s AND ts >= %s")
    args = [CFG.telemetry_source, since]
    if link_id:
        sql += " AND link_id=%s"
        args.append(link_id)
    cur.execute(sql + " ORDER BY link_id, ts", args)
    rows = cur.fetchall()
    cur.close()
    out, cur_inc = [], None
    for lid, ts, typ, sev, score in rows:
        if cur_inc and cur_inc["link_id"] == lid and (ts - cur_inc["_end"]) <= timedelta(minutes=6):
            cur_inc["_end"] = ts
            cur_inc["count"] += 1
            cur_inc["_types"][typ] = cur_inc["_types"].get(typ, 0) + (2 if sev != "low" else 1)
            if SEV_RANK[sev] > SEV_RANK[cur_inc["severity"]]:
                cur_inc["severity"] = sev
            cur_inc["peak_score"] = max(cur_inc["peak_score"], score)
        else:
            if cur_inc:
                out.append(cur_inc)
            cur_inc = {"link_id": lid, "_start": ts, "_end": ts, "count": 1, "severity": sev,
                       "peak_score": score, "_types": {typ: 2 if sev != "low" else 1}}
    if cur_inc:
        out.append(cur_inc)
    res = []
    for i in out:
        if i["count"] < 2 and i["severity"] == "low":
            continue                                    # ignore one-tick noise
        typ = max(i["_types"], key=i["_types"].get)
        res.append({
            "link_id": i["link_id"], "link": LINK_BY_ID[i["link_id"]][3],
            "start": fmt(i["_start"]), "end": fmt(i["_end"]), "type": typ,
            "severity": i["severity"], "samples": i["count"],
            "peak_score": round(i["peak_score"], 3),
            "active": (latest - i["_end"]) <= timedelta(minutes=3),
        })
    res.sort(key=lambda x: (x["end"], x["link_id"]), reverse=True)
    return res[:limit]
