import math
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from skydive_frametimes import load_intervals, summarize


class FrameTimesTests(unittest.TestCase):
    def test_summary(self):
        result = summarize([10.0] * 99 + [20.0, 100.0])
        self.assertEqual((result["frames"], result["p50_ms"], result["p95_ms"], result["p99_ms"]), (101, 10, 10, 20))
        self.assertAlmostEqual(result["avg_fps"], 101000 / 1110)
        self.assertAlmostEqual(result["low1_fps"], 1000 / 60)

    def test_invalid(self):
        for values in ([], [0], [-1], [math.nan], [math.inf]):
            with self.assertRaises(ValueError):
                summarize(values)

    def test_csv(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "frames.csv"
            path.write_text("frame_ms\n10\n20\n", encoding="utf-8")
            self.assertEqual(load_intervals(path, "frame_ms"), [10.0, 20.0])
            with self.assertRaises(ValueError):
                load_intervals(path, "missing")
    def test_small_sample(self):
        self.assertIsNone(summarize([10.0] * 99)["low1_fps"])
        self.assertEqual(summarize([10.0] * 99 + [20.0])["low1_fps"], 50.0)

    def test_cli(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "frames.csv"
            path.write_text("frame_ms\n10\n20\n", encoding="utf-8")
            script = Path(__file__).with_name("skydive_frametimes.py")
            args = [sys.executable, str(script), str(path), "--skip", "1"]
            run = subprocess.run(args, capture_output=True, text=True)
            self.assertEqual(run.returncode, 0)
            self.assertIn("frames=1", run.stdout)
            self.assertIn("avg_fps=50.000", run.stdout)
            self.assertIn("low1_fps unavailable", run.stdout)
            args[-1] = "-1"
            bad = subprocess.run(args, capture_output=True, text=True)
            self.assertNotEqual(bad.returncode, 0)
            self.assertIn("--skip must be non-negative", bad.stderr)
