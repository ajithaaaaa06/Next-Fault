"""AI models, all trained and executed locally:
   * Isolation Forest (scikit-learn)  -> anomaly detection
   * LSTM (Keras)  -> fault probability for the next 15 / 30 minutes
     (if TensorFlow is not installed a Gradient-Boosting model is used instead,
      so the project still runs everywhere; /api/health tells which one is active)
"""
import json
import logging
import time
from bisect import bisect_right
from datetime import datetime, timedelta

import joblib
import numpy as np
from sklearn.ensemble import IsolationForest, HistGradientBoostingClassifier
from sklearn.metrics import roc_auc_score

from config import CFG
from seed import LINK_BY_ID, is_fault

log = logging.getLogger("models")
W = 20          # window length (ticks) fed to the forecaster
H15 = timedelta(minutes=15)
H30 = timedelta(minutes=30)
MIN_ANOMALY_ROWS = 60
MIN_FORECAST_EXAMPLES_PER_CLASS = 20
MIN_FAULT_EPISODES = 3
MODEL_VERSION = 2
RETRAIN_RETRY_SECONDS = 60

try:  # optional
    import os
    os.environ.setdefault("TF_CPP_MIN_LOG_LEVEL", "2")
    import tensorflow as tf  # noqa
    HAS_TF = True
except Exception:  # pragma: no cover
    HAS_TF = False


# ----------------------------------------------------------------- features
def link_arrays(rows, link_id):
    """rows: list of (ts, bw, lat, loss, jit) -> util, lat_ratio, loss, jitter arrays"""
    cap, base_lat = LINK_BY_ID[link_id][4], LINK_BY_ID[link_id][5]
    a = np.array([[r[1], r[2], r[3], r[4]] for r in rows], dtype=float)
    util = a[:, 0] / cap
    lat_ratio = a[:, 1] / base_lat
    return util, lat_ratio, a[:, 2], a[:, 3]


def if_features(util, lat_ratio, loss, jit):
    slope = np.zeros_like(util)
    slope[5:] = util[5:] - util[:-5]
    return np.column_stack([util, lat_ratio, loss, jit, slope])


def lstm_inputs(util, lat_ratio, loss, jit):
    return np.column_stack([util, np.minimum(lat_ratio, 10) / 5, np.minimum(loss, 15) / 5,
                            np.minimum(jit, 20) / 5])


def window_stats(win):
    """win: (W,4) -> flat feature vector for the fallback model"""
    return np.concatenate([win[-1], win.mean(0), win.std(0), win.max(0),
                           win[-5:].mean(0) - win[:5].mean(0)])


def classify(util, lat_ratio, loss, jit):
    """Name the anomaly from the metric pattern."""
    if loss >= 1.5 and util < 0.8:
        return "Packet Loss"
    if util >= 0.85 and (lat_ratio >= 1.8 or loss >= 1.0):
        return "Congestion"
    if lat_ratio >= 2.5 and jit >= 4:
        return "Route Flap"
    if lat_ratio >= 1.8:
        return "Latency Spike"
    if jit >= 4:
        return "Jitter"
    if util >= 0.8:
        return "Bandwidth Saturation"
    return "Behaviour Drift"


def severity_from(df, util, lat_ratio, loss):
    if loss >= 2.5 or lat_ratio >= 4.0 or util >= 0.95 or df < -0.06:
        return "high"
    if df < -0.025 or loss >= 1.0 or lat_ratio >= 2.0:
        return "medium"
    return "low"


def risk_label(p):
    return "HIGH" if p >= 0.70 else ("MEDIUM" if p >= 0.35 else "LOW")


# ------------------------------------------------------------------ engine
class Engine:
    def __init__(self):
        self.iforest = None
        self.backend = None          # 'lstm' | 'hgb'
        self.lstm = None
        self.hgb15 = self.hgb30 = None
        self.meta = {}
        self.last_train_attempt = 0.0
        CFG.model_dir.mkdir(exist_ok=True)

    # ---------------- training
    def _dataset(self, conn):
        cur = conn.cursor()
        series = {}
        for lid in LINK_BY_ID:
            cur.execute("SELECT ts, bandwidth_mbps, latency_ms, packet_loss_pct, jitter_ms FROM telemetry "
                        "WHERE source=%s AND link_id=%s ORDER BY ts DESC LIMIT 4000",
                        (CFG.telemetry_source, lid))
            rows = cur.fetchall()[::-1]
            if len(rows) >= MIN_ANOMALY_ROWS:
                series[lid] = rows
        cur.close()
        return series

    def train(self, conn):
        self.last_train_attempt = time.monotonic()
        t0 = datetime.now()
        series = self._dataset(conn)
        row_count = sum(len(rows) for rows in series.values())
        if row_count < MIN_ANOMALY_ROWS:
            self.iforest = None
            self.backend = None
            self.lstm = self.hgb15 = self.hgb30 = None
            self.meta = {
                "model_version": MODEL_VERSION,
                "training_source": CFG.telemetry_source,
                "forecast_state": "collecting_baseline",
                "anomaly_model_ready": False,
                "forecaster": "Collecting live telemetry baseline",
                "dataset_rows": row_count,
            }
            forest_path = CFG.model_dir / "isolation_forest.joblib"
            if forest_path.exists():
                forest_path.unlink()
            self._save_meta()
            return False

        Xif, Xw, Y15, Y30 = [], [], [], []
        fault_episodes = 0
        for lid, rows in series.items():
            u, l, p, j = link_arrays(rows, lid)
            Xif.append(if_features(u, l, p, j))
            fault = np.array([is_fault(u[i], l[i] * LINK_BY_ID[lid][5], p[i]) for i in range(len(u))])
            fault_episodes += int(np.count_nonzero(fault & np.r_[True, ~fault[:-1]]))
            seq = lstm_inputs(u, l, p, j)
            timestamps = [row[0] for row in rows]
            n = len(u)
            for t in range(W - 1, n):
                horizon15 = timestamps[t] + H15
                horizon30 = timestamps[t] + H30
                if timestamps[-1] < horizon30:
                    continue
                end15 = bisect_right(timestamps, horizon15, lo=t + 1)
                end30 = bisect_right(timestamps, horizon30, lo=t + 1)
                Xw.append(seq[t - W + 1:t + 1])
                Y15.append(int(fault[t + 1:end15].any()))
                Y30.append(int(fault[t + 1:end30].any()))
        Xif = np.vstack(Xif)
        Xw = np.array(Xw, dtype="float32")
        Y = np.column_stack([Y15, Y30]).astype("float32")

        # --- anomaly detector
        self.iforest = IsolationForest(n_estimators=200, contamination=0.04, random_state=42, n_jobs=1)
        self.iforest.fit(Xif)
        joblib.dump(self.iforest, CFG.model_dir / "isolation_forest.joblib")

        cut = int(len(Xw) * 0.8)
        class_counts = [
            {"fault": int(np.count_nonzero(Y[:, i])), "normal": int(len(Y) - np.count_nonzero(Y[:, i]))}
            for i in range(2)
        ]
        train_has_both_classes = all(
            np.unique(Y[:cut, i]).size == 2 for i in range(2)
        )
        enough_examples = all(
            counts["fault"] >= MIN_FORECAST_EXAMPLES_PER_CLASS
            and counts["normal"] >= MIN_FORECAST_EXAMPLES_PER_CLASS
            for counts in class_counts
        ) and fault_episodes >= MIN_FAULT_EPISODES
        metrics = {"auc_15min": None, "auc_30min": None}
        if enough_examples and train_has_both_classes and cut > 0 and cut < len(Xw):
            if HAS_TF:
                self.backend = "lstm"
                self.lstm = self._train_lstm(Xw[:cut], Y[:cut])
                self.lstm.save(CFG.model_dir / "lstm_forecaster.keras")
                pv = self.lstm.predict(Xw[cut:], verbose=0)
            else:
                self.backend = "hgb"
                F = np.array([window_stats(w) for w in Xw])
                self.hgb15 = HistGradientBoostingClassifier(max_iter=150, learning_rate=0.1, random_state=1).fit(F[:cut], Y[:cut, 0])
                self.hgb30 = HistGradientBoostingClassifier(max_iter=150, learning_rate=0.1, random_state=1).fit(F[:cut], Y[:cut, 1])
                joblib.dump((self.hgb15, self.hgb30), CFG.model_dir / "gb_forecaster.joblib")
                pv = np.column_stack([
                    self.hgb15.predict_proba(F[cut:])[:, 1],
                    self.hgb30.predict_proba(F[cut:])[:, 1],
                ])
            for i, name in enumerate(("auc_15min", "auc_30min")):
                try:
                    metrics[name] = round(float(roc_auc_score(Y[cut:, i], pv[:, i])), 3)
                except ValueError:
                    metrics[name] = None
            forecast_state = "ready"
            forecaster = "LSTM (Keras)" if self.backend == "lstm" else "Gradient Boosting (LSTM fallback)"
        else:
            self.backend = None
            self.lstm = self.hgb15 = self.hgb30 = None
            forecast_state = "awaiting_real_fault_examples"
            forecaster = "Collecting real fault examples; forecast unavailable"

        self.meta = {
            "model_version": MODEL_VERSION,
            "training_source": CFG.telemetry_source,
            "forecast_state": forecast_state,
            "anomaly_model_ready": True,
            "backend": self.backend,
            "forecaster": forecaster,
            "trained_at": datetime.now().isoformat(timespec="seconds"),
            "train_rows": int(len(Xif)), "train_windows": int(len(Xw)),
            "fault_examples": class_counts, "fault_episodes": fault_episodes,
            "train_seconds": round((datetime.now() - t0).total_seconds(), 1),
            "validation": metrics,
        }
        self._save_meta()
        log.info("Models trained: %s", self.meta)
        return self.backend is not None

    def _save_meta(self):
        (CFG.model_dir / "meta.json").write_text(json.dumps(self.meta, indent=2))

    @staticmethod
    def _train_lstm(X, Y):
        from tensorflow import keras
        keras.utils.set_random_seed(3)
        m = keras.Sequential([
            keras.layers.Input((W, X.shape[2])),
            keras.layers.LSTM(32),
            keras.layers.Dropout(0.1),
            keras.layers.Dense(16, activation="relu"),
            keras.layers.Dense(2, activation="sigmoid"),
        ])
        m.compile(optimizer=keras.optimizers.Adam(0.003), loss="binary_crossentropy")
        m.fit(X, Y, epochs=10, batch_size=128, verbose=0, shuffle=True)
        return m

    def load_or_train(self, conn):
        """Load source-matched models, or periodically retry a real-data warm-up."""
        meta_f = CFG.model_dir / "meta.json"
        want = "lstm" if HAS_TF else "hgb"
        if (self.meta.get("model_version") == MODEL_VERSION
                and self.meta.get("training_source") == CFG.telemetry_source):
            if self.backend is not None:
                return True
            if time.monotonic() - self.last_train_attempt < RETRAIN_RETRY_SECONDS:
                return False
            return self.train(conn)

        try:
            meta = json.loads(meta_f.read_text())
            if (meta.get("model_version") == MODEL_VERSION
                    and meta.get("training_source") == CFG.telemetry_source):
                backend = meta.get("backend")
                if backend == want:
                    self.iforest = joblib.load(CFG.model_dir / "isolation_forest.joblib")
                    if want == "lstm":
                        from tensorflow import keras
                        self.lstm = keras.models.load_model(CFG.model_dir / "lstm_forecaster.keras")
                    else:
                        self.hgb15, self.hgb30 = joblib.load(CFG.model_dir / "gb_forecaster.joblib")
                    self.backend = want
                elif backend is None and meta.get("forecast_state") in (
                        "collecting_baseline", "awaiting_real_fault_examples"):
                    forest_path = CFG.model_dir / "isolation_forest.joblib"
                    self.iforest = (joblib.load(forest_path)
                                    if meta.get("anomaly_model_ready") and forest_path.exists() else None)
                    self.backend = None
                else:
                    raise ValueError("saved model backend changed")
                self.meta = meta
                self.last_train_attempt = time.monotonic()
                return self.backend is not None
        except Exception:
            log.info("Saved model does not match the current telemetry source; retraining")

        return self.train(conn)

    # ---------------- inference
    def score(self, util, lat_ratio, loss, jit):
        """decision_function: < 0 means anomalous (more negative = worse)."""
        return self.iforest.decision_function(if_features(util, lat_ratio, loss, jit))

    def predict(self, windows):
        """windows: list of (W,4) arrays -> array (n,2) of probabilities"""
        if self.backend is None:
            raise RuntimeError("Forecast model is waiting for enough real fault examples")
        X = np.array(windows, dtype="float32")
        if self.backend == "lstm":
            p = self.lstm.predict(X, verbose=0)
        else:
            F = np.array([window_stats(w) for w in X])
            p = np.column_stack([self.hgb15.predict_proba(F)[:, 1], self.hgb30.predict_proba(F)[:, 1]])
        p[:, 1] = np.maximum(p[:, 1], p[:, 0])
        return np.clip(p, 0.0, 1.0)
