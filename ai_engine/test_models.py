import tempfile
import unittest
from datetime import datetime, timedelta
from pathlib import Path
from unittest.mock import patch

import models


class TelemetryCursor:
    def __init__(self, rows):
        self.rows = rows
        self.calls = []
        self.current_rows = []

    def execute(self, query, params):
        self.calls.append((query, params))
        self.current_rows = self.rows

    def fetchall(self):
        return list(reversed(self.current_rows))

    def close(self):
        pass


class TelemetryConnection:
    def __init__(self, rows):
        self.cursor_instance = TelemetryCursor(rows)

    def cursor(self):
        return self.cursor_instance


class ModelSourceTests(unittest.TestCase):
    def _normal_rows(self):
        start = datetime(2025, 1, 1)
        return [
            (start + timedelta(minutes=i), 180.0, 20.0, 0.1, 1.0)
            for i in range(70)
        ]

    def _fault_rows(self):
        start = datetime(2025, 1, 1)
        return [
            (
                start + timedelta(minutes=i),
                180.0,
                20.0,
                3.0 if any(begin <= i < begin + 10 for begin in (50, 120, 190)) else 0.1,
                1.0,
            )
            for i in range(240)
        ]

    def _short_fault_rows(self):
        start = datetime(2025, 1, 1)
        return [
            (
                start + timedelta(seconds=5 * i),
                180.0,
                20.0,
                3.0 if 150 <= i < 180 else 0.1,
                1.0,
            )
            for i in range(240)
        ]

    def test_dataset_filters_each_link_by_configured_source(self):
        conn = TelemetryConnection(self._normal_rows())
        with patch.object(models.CFG, "telemetry_source", "containerlab"):
            engine = models.Engine()
            dataset = engine._dataset(conn)

        self.assertEqual(len(dataset), len(models.LINK_BY_ID))
        self.assertTrue(all("source=%s AND link_id=%s" in sql for sql, _ in conn.cursor_instance.calls))
        self.assertTrue(all(params[0] == "containerlab" for _, params in conn.cursor_instance.calls))

    def test_real_baseline_without_fault_examples_does_not_train_forecaster(self):
        conn = TelemetryConnection(self._normal_rows())
        with tempfile.TemporaryDirectory() as model_dir:
            with patch.object(models.CFG, "model_dir", Path(model_dir)), \
                    patch.object(models.CFG, "telemetry_source", "containerlab"), \
                    patch.object(models, "HAS_TF", False):
                engine = models.Engine()

                trained = engine.train(conn)

                self.assertFalse(trained)
                self.assertIsNotNone(engine.iforest)
                self.assertIsNone(engine.backend)
                self.assertEqual(engine.meta["training_source"], models.CFG.telemetry_source)
                self.assertEqual(engine.meta["forecast_state"], "awaiting_real_fault_examples")
                self.assertIn("fault examples", engine.meta["forecaster"])
                with self.assertRaisesRegex(RuntimeError, "real fault examples"):
                    engine.predict([])

    def test_forecaster_trains_when_real_source_has_both_label_classes(self):
        conn = TelemetryConnection(self._fault_rows())
        with tempfile.TemporaryDirectory() as model_dir:
            with patch.object(models.CFG, "model_dir", Path(model_dir)), \
                    patch.object(models.CFG, "telemetry_source", "containerlab"), \
                    patch.object(models, "HAS_TF", False):
                engine = models.Engine()

                trained = engine.train(conn)

                self.assertTrue(trained)
                self.assertEqual(engine.backend, "hgb")
                self.assertEqual(engine.meta["training_source"], "containerlab")
                self.assertEqual(engine.meta["forecast_state"], "ready")
                self.assertGreaterEqual(
                    engine.meta["fault_examples"][0]["fault"],
                    models.MIN_FORECAST_EXAMPLES_PER_CLASS,
                )
                restored = models.Engine()
                self.assertTrue(restored.load_or_train(conn))
                self.assertEqual(restored.meta["training_source"], "containerlab")
                self.assertEqual(restored.backend, "hgb")

    def test_dense_samples_under_30_minutes_do_not_count_as_forecast_horizon(self):
        conn = TelemetryConnection(self._short_fault_rows())
        with tempfile.TemporaryDirectory() as model_dir:
            with patch.object(models.CFG, "model_dir", Path(model_dir)), \
                    patch.object(models.CFG, "telemetry_source", "containerlab"), \
                    patch.object(models, "HAS_TF", False):
                engine = models.Engine()

                trained = engine.train(conn)

                self.assertFalse(trained)
                self.assertEqual(engine.meta["train_windows"], 0)
                self.assertEqual(engine.meta["forecast_state"], "awaiting_real_fault_examples")


if __name__ == "__main__":
    unittest.main()
