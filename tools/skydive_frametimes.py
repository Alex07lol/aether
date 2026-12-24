"""Summarize per-frame intervals in milliseconds from a CSV file.
This analyzes intervals, not periodic FPS-counter samples.
"""

import argparse
import csv
import math
import statistics
import sys


def load_intervals(path, column):
    with open(path, newline="", encoding="utf-8-sig") as source:
        reader = csv.DictReader(source)
        if not reader.fieldnames or reader.fieldnames.count(column) != 1:
            raise ValueError("CSV must contain exactly one column named " + column)
        values = []
        for row_number, row in enumerate(reader, start=2):
            try:
                value = float(row[column])
            except (TypeError, ValueError):
                raise ValueError(f"row {row_number}: invalid interval") from None
            if not math.isfinite(value) or value <= 0:
                raise ValueError(f"row {row_number}: interval must be finite and positive")
            values.append(value)
    return values


def summarize(values):
    if not values:
        raise ValueError("no frame intervals after warm-up")
    if any(not math.isfinite(v) or v <= 0 for v in values):
        raise ValueError("intervals must be finite and positive")
    ordered = sorted(values)
    n = len(ordered)
    worst = ordered[-math.ceil(n / 100):]
    return {
        "frames": n,
        "duration_ms": math.fsum(ordered),
        "avg_fps": 1000 * n / math.fsum(ordered),
        "p50_ms": statistics.median(ordered),
        "p95_ms": ordered[math.ceil(n * 0.95) - 1],
        "p99_ms": ordered[math.ceil(n * 0.99) - 1],
        "low1_fps": 1000 * len(worst) / math.fsum(worst) if n >= 100 else None,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv_path", help="CSV with individual frame intervals in ms")
    parser.add_argument("--column", default="frame_ms")
    parser.add_argument("--skip", type=int, default=0, help="warm-up frames to omit")
    args = parser.parse_args()
    if args.skip < 0:
        parser.error("--skip must be non-negative")
    try:
        values = load_intervals(args.csv_path, args.column)
        result = summarize(values[args.skip:])
    except (OSError, ValueError) as error:
        parser.error(str(error))
    print(f"source={args.csv_path} column={args.column} skipped={args.skip}")
    print(f"frames={result['frames']} duration_ms={result['duration_ms']:.3f}")
    for key in ("avg_fps", "p50_ms", "p95_ms", "p99_ms"):
        print(f"{key}={result[key]:.3f}")
    if result["frames"] >= 100:
        print(f"low1_fps={result['low1_fps']:.3f}")
    else:
        print("low1_fps unavailable: fewer than 100 frames")
    print("p95/p99 use nearest rank; low1 is 1000 / mean of slowest 1% intervals")
    print("Compare only runs with matched scene, settings and capture method.")

if __name__ == "__main__":
    main()
