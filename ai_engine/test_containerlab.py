import subprocess
import unittest
from unittest.mock import patch

import containerlab


class ContainerlabTests(unittest.TestCase):
    @patch("containerlab.subprocess.run")
    @patch("containerlab.platform.system", return_value="Windows")
    def test_ping_uses_bounded_full_size_in_lab_probe(self, _system, run):
        run.return_value = subprocess.CompletedProcess(
            args=[],
            returncode=0,
            stdout="",
            stderr="",
        )

        containerlab.ContainerlabCollector._ping("srl1", "10.101.0.2")

        command = run.call_args.args[0]
        self.assertIn("clab-mpls-lab-srl1", command)
        self.assertEqual(
            command[-8:],
            ["-s", "1400", "-i", "0.01", "-c", "120", "-W", "1"],
        )
        self.assertEqual(run.call_args.kwargs["timeout"], 8)


if __name__ == "__main__":
    unittest.main()
