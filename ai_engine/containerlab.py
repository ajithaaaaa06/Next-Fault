"""Live telemetry collection from the local Containerlab SR Linux ring."""
import logging
import platform
import re
import subprocess
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime

from pygnmi.client import gNMIclient

from config import CFG

log = logging.getLogger("containerlab")

LINKS = (
    ("LK-101", "srl1", 57401, "ethernet-1/1", "10.101.0.2"),
    ("LK-102", "srl2", 57402, "ethernet-1/2", "10.102.0.2"),
    ("LK-103", "srl3", 57403, "ethernet-1/2", "10.103.0.2"),
    ("LK-104", "srl4", 57404, "ethernet-1/2", "10.104.0.2"),
    ("LK-105", "srl5", 57405, "ethernet-1/2", "10.105.0.2"),
    ("LK-106", "srl6", 57406, "ethernet-1/2", "10.106.0.2"),
)

COUNTER_KEYS = ("in-octets", "out-octets")
PROBE_PACKET_COUNT = 120
PROBE_PAYLOAD_BYTES = 1400
PROBE_INTERVAL_SECONDS = "0.01"
PACKET_LOSS = re.compile(r"(\d+(?:\.\d+)?)%\s+packet loss")
RTT_STATS = re.compile(
    r"(?:rtt|round-trip) min/avg/max/(?:mdev|stddev)\s*=\s*"
    r"([\d.]+)/([\d.]+)/([\d.]+)/([\d.]+)\s*ms",
    re.IGNORECASE,
)


class ContainerlabCollector:
    def __init__(self):
        self.previous = {}
        self.last_rtt = {}

    def collect(self):
        if not CFG.containerlab_gnmi_password:
            raise RuntimeError(
                "Set MPLS_CONTAINERLAB_GNMI_PASSWORD to the SR Linux admin password."
            )

        collected = []
        with ThreadPoolExecutor(max_workers=len(LINKS)) as pool:
            futures = {pool.submit(self._collect_link, link): link[0] for link in LINKS}
            for future in as_completed(futures):
                link_id = futures[future]
                try:
                    collected.append(future.result())
                except Exception as e:
                    log.warning("Could not collect Containerlab telemetry for %s: %s", link_id, e)

        if not collected:
            raise RuntimeError("No Containerlab links returned telemetry; see collector errors.")
        return collected

    def _collect_link(self, link):
        link_id, node, port, interface, remote_ip = link
        started = time.monotonic()
        with gNMIclient(
            target=(CFG.containerlab_gnmi_host, port),
            username=CFG.containerlab_gnmi_user,
            password=CFG.containerlab_gnmi_password,
            skip_verify=True,
            gnmi_timeout=5,
        ) as client:
            response = client.get(
                path=[f"/interface[name={interface}]/statistics"],
                encoding="json_ietf",
            )
        stats = self._find_stats(response)
        counters = {key: int(stats[key]) for key in COUNTER_KEYS}
        now = time.monotonic()
        previous = self.previous.get(link_id)
        self.previous[link_id] = (now, counters)
        bandwidth_mbps = 0.0
        if previous is not None:
            elapsed = now - previous[0]
            octets = sum(counters[key] - previous[1][key] for key in COUNTER_KEYS)
            bandwidth_mbps = max(0.0, octets * 8 / elapsed / 1_000_000)

        ping = self._ping(node, remote_ip)
        rtt = RTT_STATS.search(ping)
        loss = PACKET_LOSS.search(ping)
        if loss is None:
            raise RuntimeError(f"Could not parse ping packet loss for {link_id}: {ping.strip()}")
        latency_ms = float(rtt.group(2)) if rtt else self.last_rtt.get(link_id, 0.0)
        jitter_ms = float(rtt.group(4)) if rtt else 0.0
        if rtt:
            self.last_rtt[link_id] = latency_ms
        return (
            link_id,
            datetime.now().replace(microsecond=0),
            bandwidth_mbps,
            latency_ms,
            float(loss.group(1)),
            jitter_ms,
        )

    @staticmethod
    def _find_stats(response):
        for notification in response.get("notification", []):
            for update in notification.get("update", []):
                value = update.get("val")
                if isinstance(value, dict) and all(key in value for key in COUNTER_KEYS):
                    return value
        raise RuntimeError(f"gNMI response did not contain interface octet counters: {response}")

    @staticmethod
    def _ping(node, remote_ip):
        container = f"clab-mpls-lab-{node}"
        command = [
            "docker", "exec", container, "/opt/srlinux/bin/sr_cli", "--",
            "ping", "-4", remote_ip, "network-instance", "default",
            "-s", str(PROBE_PAYLOAD_BYTES), "-i", PROBE_INTERVAL_SECONDS,
            "-c", str(PROBE_PACKET_COUNT), "-W", "1",
        ]
        if platform.system() == "Windows":
            command = [
                "wsl.exe", "-d", CFG.containerlab_wsl_distro, "--",
                *command,
            ]
        result = subprocess.run(
            command,
            capture_output=True,
            text=True,
            timeout=8,
            check=False,
        )
        output = result.stdout + result.stderr
        if result.returncode not in (0, 1):
            raise RuntimeError(f"Ping probe failed for {node} -> {remote_ip}: {output.strip()}")
        return output
