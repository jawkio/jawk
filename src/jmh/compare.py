#!/usr/bin/env python3
# ╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲
# Jawk
# ჻჻჻჻჻჻
# Copyright (C) 2006 - 2026 MetricsHub
# ჻჻჻჻჻჻
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Lesser General Public License as
# published by the Free Software Foundation, either version 3 of the
# License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Lesser Public License for more details.
#
# You should have received a copy of the GNU General Lesser Public
# License along with this program.  If not, see
# <http://www.gnu.org/licenses/lgpl-3.0.html>.
# ╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱╲╱

"""Compare two or more JMH result files (-rf json), benchmark by benchmark.

Usage:
    python3 src/jmh/compare.py BASELINE.json CANDIDATE.json [MORE.json ...]

Prints a Markdown table with one row per benchmark and parameter set, and for
each file: the score with its error, and the allocation per operation when the
run used -prof gc. The last column of each candidate is the ratio of its score
to the baseline's (below 1 is faster for a time-per-operation mode). A
benchmark that exists in only some of the files shows "-" in the others.

The column headers are the file names without ".json": name the files after
what they measured (7.3.00.json, main.json).
"""

import json
import math
import os
import sys

ALLOC_METRIC = "gc.alloc.rate.norm"


def to_float(value):
    """Returns a metric as a float: JMH writes NaN and infinities as strings."""
    if value is None:
        return None
    try:
        return float(value)
    except (TypeError, ValueError):
        return float("nan")


def load(path):
    """Returns {(benchmark, params): (score, error, unit, alloc)} for one file."""
    with open(path, encoding="utf-8") as handle:
        runs = json.load(handle)
    results = {}
    for run in runs:
        name = run["benchmark"]
        if name.startswith("io.jawk."):
            name = name[len("io.jawk."):]
        params = ", ".join(f"{k}={v}" for k, v in sorted((run.get("params") or {}).items()))
        primary = run["primaryMetric"]
        alloc = (run.get("secondaryMetrics") or {}).get(ALLOC_METRIC)
        results[(name, params)] = (
            to_float(primary["score"]),
            to_float(primary.get("scoreError")),
            primary["scoreUnit"],
            to_float(alloc["score"]) if alloc else None,
        )
    return results


def number(value):
    """Formats a score with three significant digits, at least."""
    if value is None or not math.isfinite(value):
        return "?" if value is None or value != value else str(value)
    if abs(value) >= 100:
        return f"{value:,.0f}"
    return f"{value:.3g}"


def main(paths):
    if len(paths) < 2:
        sys.exit(__doc__)
    labels = [os.path.splitext(os.path.basename(path))[0] for path in paths]
    files = [load(path) for path in paths]
    keys = []
    for results in files:
        for key in results:
            if key not in keys:
                keys.append(key)
    keys.sort()

    header = ["Benchmark", "Params", "Unit"]
    for index, label in enumerate(labels):
        header.append(label)
        if index > 0:
            header.append(f"{label} / {labels[0]}")
    header.extend(f"{label} B/op" for label in labels)
    print("| " + " | ".join(header) + " |")
    print("|" + "---|" * len(header))

    for key in keys:
        units = [results[key][2] for results in files if key in results]
        row = [key[0], key[1], units[0]]
        base = files[0].get(key)
        for index, results in enumerate(files):
            value = results.get(key)
            if value is None:
                row.append("-")
            else:
                error = "" if value[1] is None or value[1] != value[1] else f" ± {number(value[1])}"
                row.append(number(value[0]) + error)
            if index > 0:
                if value is None or base is None or not base[0] or not math.isfinite(base[0]):
                    row.append("-")
                else:
                    row.append(f"{value[0] / base[0]:.2f}")
        for results in files:
            value = results.get(key)
            row.append("-" if value is None or value[3] is None else number(value[3]))
        print("| " + " | ".join(row) + " |")


if __name__ == "__main__":
    main(sys.argv[1:])
