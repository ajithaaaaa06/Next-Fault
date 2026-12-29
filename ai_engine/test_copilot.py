import unittest
from unittest.mock import patch

import requests

import copilot


class CopilotTests(unittest.TestCase):
    def test_selected_link_is_first_in_rules_context(self):
        with patch.object(copilot, "model_ready", return_value=False), \
                patch.object(copilot, "ollama_status", return_value=(False, [])), \
                patch.object(copilot, "rule_based", return_value="rules answer") as rule_based:
            result = copilot.answer("What should I check?", object(), "lk-101")

        self.assertEqual(result["answer"], "rules answer")
        self.assertEqual(rule_based.call_args.args[2], ["LK-101"])

    def test_question_link_is_preserved_after_selected_link(self):
        with patch.object(copilot, "model_ready", return_value=False), \
                patch.object(copilot, "ollama_status", return_value=(False, [])), \
                patch.object(copilot, "rule_based", return_value="rules answer") as rule_based:
            copilot.answer("Compare LK-103 with the selected link", object(), "LK-101")

        self.assertEqual(rule_based.call_args.args[2], ["LK-101", "LK-103"])

    def test_normal_healthy_link_is_not_described_as_an_anomaly(self):
        facts = {
            "id": "LK-101", "name": "Link A", "cap": 1000, "base_lat": 14,
            "status": "healthy", "lat": 4, "loss": 0, "jit": 0.5, "util": 0,
            "lat_prev": 4, "loss_prev": 0, "util_prev": 0, "lat_now": 4,
            "loss_now": 0, "util_now": 0, "type": "Behaviour Drift", "p15": 0.01, "p30": 0.02,
        }
        with patch.object(copilot, "network_summary_lines", return_value=["6 of 6 links are healthy."]), \
                patch.object(copilot, "link_facts", return_value=facts), \
                patch.object(copilot, "incidents", return_value=[]), \
                patch.object(copilot, "incident_lines", return_value=["No anomalies were detected."]):
            context = copilot.build_facts("Summarize LK-101", object(), ["LK-101"])

        self.assertIn("metric pattern: normal-range metrics; no specific fault pattern", context)
        self.assertNotIn("detected pattern: Behaviour Drift", context)

    def test_ollama_failure_is_reported_when_rules_fallback_answers(self):
        with patch.object(copilot, "model_ready", return_value=True), \
                patch.object(copilot, "ask_ollama", side_effect=requests.Timeout("local model timed out")), \
                patch.object(copilot, "build_facts", return_value="network facts"), \
                patch.object(copilot, "ollama_status", return_value=(True, ["llama3:latest"])), \
                patch.object(copilot, "rule_based", return_value="rules answer"):
            result = copilot.answer("Summarize network health", object())

        self.assertEqual(result["answer"], "rules answer")
        self.assertIn("Ollama inference failed (Timeout", result["engine"])


if __name__ == "__main__":
    unittest.main()
