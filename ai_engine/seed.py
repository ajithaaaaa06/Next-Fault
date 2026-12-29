"""Link catalogue + MPLS telemetry generator (same behaviour as the Java simulator).

Used to back-fill ~36 hours of history the very first time the engine starts,
so the Isolation Forest and the forecaster have something to learn from.
"""
import math
from datetime import datetime, timedelta
import numpy as np

# link_id, alias, name, short_name, capacity Mbps, base latency ms, base utilisation, fault proneness
LINKS = [
    ("LK-101", "A", "ISTRAC Bengaluru - SDSC SHAR Sriharikota", "Bengaluru - Sriharikota", 1000, 14.0, 0.40, 0.0042),
    ("LK-102", "B", "ISTRAC Bengaluru - VSSC Thiruvananthapuram", "Bengaluru - Thiruvananthapuram", 1000, 12.0, 0.36, 0.0034),
    ("LK-103", "C", "ISTRAC Bengaluru - SAC Ahmedabad", "Bengaluru - Ahmedabad", 622, 28.0, 0.46, 0.0050),
    ("LK-104", "D", "ISTRAC Bengaluru - NRSC Hyderabad", "Bengaluru - Hyderabad", 1000, 16.0, 0.38, 0.0038),
    ("LK-105", "E", "VSSC Thiruvananthapuram - IPRC Mahendragiri", "Thiruvananthapuram - Mahendragiri", 622, 18.0, 0.42, 0.0044),
    ("LK-106", "F", "SDSC SHAR Sriharikota - NRSC Hyderabad", "Sriharikota - Hyderabad", 1000, 15.0, 0.34, 0.0036),
]
LINK_IDS = [l[0] for l in LINKS]
LINK_BY_ID = {l[0]: l for l in LINKS}

FAULT_TYPES = ("congestion", "loss_burst", "route_flap")


def is_fault(util, latency, loss):
    """Ground-truth definition of a 'fault' used for training labels."""
    return loss >= 2.5 or latency >= 80.0 or util >= 0.95


class LinkSim:
    """Per-link state machine: ok -> precursor -> fault -> recovery -> ok."""

    def __init__(self, link, rng):
        self.link_id, _, _, _, self.cap, self.base_lat, self.base_util, self.p_start = link
        self.rng = rng
        self.phase = "ok"
        self.t = 0
        self.ftype = "congestion"
        self.pre = self.fault = self.rec = 1
        self.s = 0.0
        self.s_peak = 0.0

    def force_fault(self, ftype="congestion", fast=True):
        self.ftype = ftype
        self.phase = "precursor"
        self.t = 0
        self.pre = int(self.rng.integers(12, 17)) if fast else int(self.rng.integers(12, 26))
        self.fault = int(self.rng.integers(10, 16))
        self.rec = int(self.rng.integers(6, 11))

    def _advance_phase(self):
        r = self.rng
        if self.phase == "ok":
            if r.random() < self.p_start:
                self.ftype = FAULT_TYPES[int(r.integers(0, 3))]
                self.phase, self.t = "precursor", 0
                self.pre = int(r.integers(12, 26))
                self.fault = int(r.integers(6, 15))
                self.rec = int(r.integers(5, 11))
            self.s = 0.0
        elif self.phase == "precursor":
            self.s = 0.55 * (self.t / self.pre)
            self.t += 1
            if self.t >= self.pre:
                self.phase, self.t = "fault", 0
        elif self.phase == "fault":
            ramp = min(1.0, self.t / max(1.0, self.fault * 0.4))
            self.s = 0.55 + 0.45 * ramp
            self.s_peak = self.s
            self.t += 1
            if self.t >= self.fault:
                self.phase, self.t = "recovery", 0
        else:
            self.s = self.s_peak * (1 - self.t / self.rec)
            self.t += 1
            if self.t >= self.rec:
                self.phase, self.t, self.s = "ok", 0, 0.0

    def step(self, minute_of_day):
        r = self.rng
        self._advance_phase()
        s = max(0.0, self.s)
        diurnal = 1 + 0.18 * math.sin(2 * math.pi * (minute_of_day / 1440.0 - 0.375))
        util = self.base_util * diurnal + r.normal(0, 0.025)
        loss = 0.04 + r.exponential(0.03)
        jitter = 1.1 + r.normal(0, 0.25)
        if self.ftype == "congestion":
            util += 0.50 * s; lat_mult = 1 + 0.4 * s + 6 * s ** 3; loss += 6.5 * s ** 2; jitter += 7 * s
        elif self.ftype == "loss_burst":
            util += 0.05 * s; lat_mult = 1 + 0.3 * s + 1.5 * s ** 3; loss += 9 * s ** 2; jitter += 3 * s
        else:  # route_flap
            util += 0.10 * s; lat_mult = 1 + 0.8 * s + 8 * s ** 3; loss += 3.5 * s ** 2; jitter += 9 * s
        if r.random() < 0.002:               # rare harmless blip
            lat_mult += 0.6
        util = min(0.99, max(0.02, util))
        latency = self.base_lat * lat_mult * (1 + r.normal(0, 0.05))
        return (round(util * self.cap, 2), round(max(1.0, latency), 2),
                round(max(0.0, loss), 3), round(max(0.2, jitter), 2))


def ensure_links(conn):
    cur = conn.cursor()
    cur.executemany(
        "INSERT INTO links (link_id, alias, name, short_name, capacity_mbps, base_latency_ms) "
        "VALUES (%s,%s,%s,%s,%s,%s) ON DUPLICATE KEY UPDATE name=VALUES(name), short_name=VALUES(short_name), "
        "capacity_mbps=VALUES(capacity_mbps), base_latency_ms=VALUES(base_latency_ms)",
        [(l[0], l[1], l[2], l[3], l[4], l[5]) for l in LINKS])
    conn.commit()
    cur.close()


def seed_history(conn, hours=36, seed=7):
    """Back-fill history ending just before the earliest existing row (or now).

    The history is trimmed so that it ends in a calm period - the live demo then
    starts with a healthy network and faults appear as they develop."""
    cur = conn.cursor()
    cur.execute("SELECT MIN(ts) FROM telemetry")
    earliest = cur.fetchone()[0]
    end = (earliest - timedelta(minutes=1)) if earliest else datetime.now().replace(second=0, microsecond=0)
    n = hours * 60
    extra = 240
    rng = np.random.default_rng(seed)
    sims = [LinkSim(l, rng) for l in LINKS]
    gen, calm = [], []
    run = 0
    for i in range(n + extra):
        mod = (i % 1440)
        gen.append([sim.step(mod) for sim in sims])
        run = run + 1 if all(sim.phase == "ok" for sim in sims) else 0
        calm.append(run)
    last = n + extra - 1
    while last > n and calm[last] < 15:       # latest calm tick (>= n so we keep n ticks)
        last -= 1
    if calm[last] < 15:
        last = n - 1
    first = last - n + 1
    start = end - timedelta(minutes=n - 1)
    rows = []
    for k, i in enumerate(range(first, last + 1)):
        ts = start + timedelta(minutes=k)
        for sim, (bw, lat, loss, jit) in zip(sims, gen[i]):
            rows.append((sim.link_id, ts, bw, lat, loss, jit))
    for i in range(0, len(rows), 3000):
        cur.executemany(
            "INSERT INTO telemetry (link_id, ts, bandwidth_mbps, latency_ms, packet_loss_pct, jitter_ms) "
            "VALUES (%s,%s,%s,%s,%s,%s)", rows[i:i + 3000])
    conn.commit()
    cur.close()
    return len(rows)
