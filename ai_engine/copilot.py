"""Natural-language copilot.
1. Builds a compact 'facts' block from live telemetry, anomalies and forecasts.
2. Asks the LOCAL Llama 3 model (Ollama, localhost:11434) to explain it in plain English.
3. If Ollama is not running, a built-in rules engine writes the explanation instead,
   so the copilot always answers - still 100% offline.
"""
import logging
import re
import time
import requests
import numpy as np

from config import CFG
from seed import LINKS, LINK_BY_ID
from store import STATE, LOCK, recent_rows, incidents, latest_ts
from models import link_arrays, classify

log = logging.getLogger(__name__)

KEYWORDS = {
    "sriharikota": ["LK-101", "LK-106"], "shar": ["LK-101", "LK-106"], "sdsc": ["LK-101", "LK-106"],
    "thiruvananthapuram": ["LK-102", "LK-105"], "trivandrum": ["LK-102", "LK-105"], "vssc": ["LK-102", "LK-105"],
    "ahmedabad": ["LK-103"], "sac": ["LK-103"],
    "hyderabad": ["LK-104", "LK-106"], "nrsc": ["LK-104", "LK-106"],
    "mahendragiri": ["LK-105"], "iprc": ["LK-105"],
}

_ollama_cache = {"t": 0, "val": (False, [])}


def ollama_status(force=False):
    """(is_running, model_names)  - cached for 8 s"""
    if not force and time.time() - _ollama_cache["t"] < 8:
        return _ollama_cache["val"]
    try:
        r = requests.get(f"{CFG.ollama_url}/api/tags", timeout=0.8)
        names = [m.get("name", "") for m in r.json().get("models", [])]
        val = (True, names)
    except Exception:
        val = (False, [])
    _ollama_cache.update(t=time.time(), val=val)
    return val


def model_ready():
    up, names = ollama_status()
    return up and any(n.split(":")[0] == CFG.ollama_model.split(":")[0] for n in names)


# ------------------------------------------------------------------ facts
def resolve_links(q):
    ql = q.lower()
    found = []
    for l in LINKS:
        lid, alias = l[0], l[1].lower()
        if (lid.lower() in ql or re.search(rf"\blk\s*-?\s*{lid[-3:]}\b", ql)
                or re.search(rf"\blink[\s-]*{alias}\b", ql)):
            found.append(lid)
    if not found:
        for word, ids in KEYWORDS.items():
            if re.search(rf"\b{word}\b", ql):
                for i in ids:
                    if i not in found:
                        found.append(i)
    return found


def parse_window_minutes(q, default=360):
    m = re.search(r"(\d+)\s*(hour|hr|h)\b", q.lower())
    if m:
        return int(m.group(1)) * 60
    m = re.search(r"(\d+)\s*(minute|min|m)\b", q.lower())
    if m:
        return max(5, int(m.group(1)))
    return default


def link_facts(conn, lid):
    rows = recent_rows(conn, lid, 60)
    if len(rows) < 10:
        return None
    u, l, p, j = link_arrays(rows, lid)
    base = LINK_BY_ID[lid][5]
    half = len(rows) // 2
    with LOCK:
        st = dict(STATE["links"].get(lid, {}))
    f = {
        "id": lid, "short": LINK_BY_ID[lid][3], "name": LINK_BY_ID[lid][2], "alias": LINK_BY_ID[lid][1],
        "cap": LINK_BY_ID[lid][4], "base_lat": base,
        "util": float(u[-1]), "lat": float(l[-1] * base), "lat_ratio": float(l[-1]),
        "loss": float(p[-1]), "jit": float(j[-1]),
        "util_prev": float(u[:half].mean()), "util_now": float(u[half:].mean()),
        "lat_prev": float(l[:half].mean() * base), "lat_now": float(l[half:].mean() * base),
        "loss_prev": float(p[:half].mean()), "loss_now": float(p[half:].mean()),
        "jit_prev": float(j[:half].mean()), "jit_now": float(j[half:].mean()),
        "status": st.get("status", "unknown"), "p15": st.get("p15"), "p30": st.get("p30"),
        "risk": st.get("risk", "n/a"),
    }
    f["type"] = classify(f["util"], f["lat_ratio"], f["loss"], f["jit"])
    return f


def explain_link(f):
    s = []
    s.append(f"{f['id']} ({f['short']}) is {f['status'].upper()}: latency {f['lat']:.0f} ms "
             f"({f['lat_ratio']:.1f}x its {f['base_lat']:.0f} ms baseline), packet loss {f['loss']:.2f}%, "
             f"jitter {f['jit']:.1f} ms, utilisation {f['util'] * 100:.0f}%.")
    changed = []
    if abs(f["lat_now"] - f["lat_prev"]) > max(3, 0.15 * f["lat_prev"]):
        changed.append(f"latency {'rose' if f['lat_now'] > f['lat_prev'] else 'fell'} from {f['lat_prev']:.0f} to {f['lat_now']:.0f} ms")
    if abs(f["loss_now"] - f["loss_prev"]) > 0.3:
        changed.append(f"packet loss {'rose' if f['loss_now'] > f['loss_prev'] else 'fell'} from {f['loss_prev']:.2f}% to {f['loss_now']:.2f}%")
    if abs(f["util_now"] - f["util_prev"]) > 0.08:
        changed.append(f"utilisation {'climbed' if f['util_now'] > f['util_prev'] else 'dropped'} from {f['util_prev'] * 100:.0f}% to {f['util_now'] * 100:.0f}%")
    if changed:
        s.append("Across the sampled window (second half vs first half) " + ", ".join(changed) + ".")
    else:
        s.append("Metrics have been stable across the sampled window.")
    t = f["type"]
    if f["status"] == "healthy" and (f["p15"] or 0) < 0.35:
        t = "Normal"
    if t == "Congestion":
        s.append("This is a congestion pattern: traffic is close to link capacity, queues are building and latency/loss follow.")
        act = "Re-route or rate-limit non-critical traffic (QoS/TE) and check for a bulk transfer on this path."
    elif t == "Packet Loss":
        s.append("Loss is high while the link is not saturated, which points to a physical or interface fault (bad optic, cable or CRC errors).")
        act = "Inspect interface error counters and the optic/cable on both ends; schedule a switch-over to the backup LSP."
    elif t in ("Route Flap", "Latency Spike"):
        s.append("Latency has jumped without matching saturation, which looks like a path change or LSP re-optimisation in the MPLS core.")
        act = "Check recent LSP/IGP changes and routing stability on the path; pin traffic to the primary LSP if the flap continues."
    elif t in ("Jitter", "Bandwidth Saturation", "Behaviour Drift"):
        s.append(f"The pattern ({t.lower()}) is an early warning sign rather than an outage.")
        act = "Keep watching this link and prepare the backup path in case the trend continues."
    else:
        s.append("All metrics are inside their normal range.")
        act = None
    if f["p15"] is not None:
        s.append(f"Forecast: {f['p15'] * 100:.0f}% fault probability in the next 15 min and {f['p30'] * 100:.0f}% in 30 min ({f['risk']} risk).")
    elif f["status"] != "unknown":
        s.append("A fault forecast is not available yet; the model is waiting for enough real lab fault examples.")
    if act and (f["status"] != "healthy" or (f["p15"] or 0) >= 0.35):
        s.append("Recommended action: " + act)
    return " ".join(s)


def network_summary_lines():
    with LOCK:
        links = [dict(v) for v in STATE["links"].values()]
    if not links:
        return ["No analysed data yet."]
    healthy = sum(1 for x in links if x["status"] == "healthy")
    lines = [f"{healthy} of {len(links)} links are healthy."]
    worst = sorted(links, key=lambda x: -(x.get("p15") or 0))[:3]
    for w in worst:
        forecast = (f"15-min fault risk {(w['p15']) * 100:.0f}%, "
                    f"30-min {(w['p30']) * 100:.0f}%"
                    if w.get("p15") is not None else
                    "forecast unavailable while collecting real fault examples")
        lines.append(f"{w['link_id']} ({w['short_name']}): status {w['status']}, {forecast}, "
                     f"latency {w['latest']['latency_ms']:.0f} ms, loss {w['latest']['packet_loss_pct']:.2f}%.")
    return lines


def incident_lines(incs):
    if not incs:
        return ["No anomalies were detected in that period."]
    return [f"{i['link_id']} ({i['link']}): {i['type']}, severity {i['severity']}, {i['start']} to {i['end']}"
            f"{' (still active)' if i['active'] else ' (resolved)'}." for i in incs]


# ------------------------------------------------------------------ answers
def rule_based(q, conn, focus):
    ql = q.lower()
    if focus:
        parts = []
        for lid in focus[:3]:
            f = link_facts(conn, lid)
            if f:
                parts.append(explain_link(f))
        if parts:
            return "\n\n".join(parts)
    if re.search(r"anomal|top|incident|alert|worst|problem|issue|show me", ql):
        mins = parse_window_minutes(q)
        incs = incidents(conn, mins, 6)
        hrs = f"{mins // 60} hours" if mins >= 120 else f"{mins} minutes"
        return f"Top anomalies in the last {hrs}:\n" + "\n".join("- " + x for x in incident_lines(incs))
    if re.search(r"risk|predict|fail|forecast|next", ql):
        return "Fault outlook:\n" + "\n".join("- " + x for x in network_summary_lines()[1:]) + "\n" + network_summary_lines()[0]
    return "Network summary:\n" + "\n".join("- " + x for x in network_summary_lines())


def build_facts(q, conn, focus):
    lines = ["NETWORK: " + " ".join(network_summary_lines()[:1])]
    lines += ["  " + x for x in network_summary_lines()[1:]]
    for lid in focus[:3]:
        f = link_facts(conn, lid)
        if f:
            pattern = f["type"]
            if pattern == "Behaviour Drift" and f["status"] == "healthy" and (f["p15"] or 0) < 0.35:
                pattern = "normal-range metrics; no specific fault pattern"
            lines.append(
                f"LINK {f['id']} ({f['name']}, capacity {f['cap']} Mbps, baseline latency {f['base_lat']:.0f} ms): "
                f"status {f['status']}; now latency {f['lat']:.0f} ms, loss {f['loss']:.2f}%, jitter {f['jit']:.1f} ms, "
                f"utilisation {f['util'] * 100:.0f}%; previous 30 min avg latency {f['lat_prev']:.0f} ms, loss {f['loss_prev']:.2f}%, "
                f"utilisation {f['util_prev'] * 100:.0f}%; last 30 min avg latency {f['lat_now']:.0f} ms, loss {f['loss_now']:.2f}%, "
                f"utilisation {f['util_now'] * 100:.0f}%; metric pattern: {pattern}; "
                f"fault probability next 15 min {((f['p15'] or 0) * 100):.0f}%, next 30 min {((f['p30'] or 0) * 100):.0f}%.")
    mins = parse_window_minutes(q)
    incs = incidents(conn, mins, 8, focus[0] if len(focus) == 1 else None)
    lines.append(f"ANOMALY INCIDENTS (last {mins} min):")
    lines += ["  " + x for x in incident_lines(incs)]
    return "\n".join(lines)


SYSTEM = ("You are the Air-Gapped Predictive Copilot for secure MPLS network operations at a space agency. "
          "Answer ONLY from the DATA block. Use plain English a duty engineer can act on, at most 6 sentences, "
          "mention link IDs and numbers with units, and end with one recommended action if something is wrong. "
          "If the data does not contain the answer, say so.")


def ask_ollama(q, facts):
    r = requests.post(f"{CFG.ollama_url}/api/chat", timeout=CFG.ollama_timeout, json={
        "model": CFG.ollama_model, "stream": False,
        "options": {"temperature": 0.2, "num_predict": 320},
        "messages": [{"role": "system", "content": SYSTEM},
                     {"role": "user", "content": f"DATA:\n{facts}\n\nQUESTION: {q}"}]})
    r.raise_for_status()
    payload = r.json()
    message = payload.get("message") if isinstance(payload, dict) else None
    content = message.get("content") if isinstance(message, dict) else None
    if not isinstance(content, str) or not content.strip():
        raise ValueError("Ollama returned an empty or invalid chat response")
    return content.strip()


def answer(q, conn, context_link=None):
    q = (q or "").strip()
    if not q:
        return {"answer": "Please type a question about the network.", "engine": "none", "seconds": 0}
    focus = resolve_links(q)
    if isinstance(context_link, str):
        context_link = context_link.strip().upper()
        if context_link in LINK_BY_ID:
            focus = [context_link] + [lid for lid in focus if lid != context_link]
    t0 = time.time()
    inference_error = None
    if model_ready():
        try:
            text = ask_ollama(q, build_facts(q, conn, focus))
            return {"answer": text, "engine": f"{CFG.ollama_model} via Ollama (local)",
                    "seconds": round(time.time() - t0, 1)}
        except (requests.RequestException, ValueError, KeyError, TypeError) as exc:
            inference_error = f"Ollama inference failed ({type(exc).__name__}: {exc})"
            log.warning("%s; using the rules engine", inference_error)
    up, _ = ollama_status()
    if inference_error:
        engine = f"Built-in rules engine ({inference_error})"
    elif up:
        engine = f"Built-in rules engine (Ollama is running but model '{CFG.ollama_model}' is not pulled yet)"
    else:
        engine = "Built-in rules engine (Ollama is not reachable at its configured local endpoint)"
    return {"answer": rule_based(q, conn, focus), "engine": engine, "seconds": round(time.time() - t0, 1)}
