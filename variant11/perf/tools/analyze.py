#!/usr/bin/env python3
"""ЛР7: зводить результати k6 і JMeter в одну таблицю та перевіряє thresholds.

Вхід (папка results/, за замовчуванням):
  k6-<profile>-summary.json   — створює handleSummary у k6/store-scenario.js
  jmeter-<profile>.jtl        — CSV-результати JMeter (-l results/jmeter-<profile>.jtl)
Вихід:
  results/comparison.md       — таблиця avg / p95 / throughput / error rate / thresholds
  results/comparison.png      — графіки (лише якщо встановлено matplotlib)

Запуск (з папки perf):  python tools/analyze.py [--results results] [--fail-on-threshold]
Лише стандартна бібліотека Python 3.8+; matplotlib — необов'язково.
"""
import argparse
import csv
import json
import sys
from pathlib import Path

PROFILES = ["baseline", "load", "stress", "spike"]
# Критерії прийнятності: baseline/load — SLA, stress/spike — м'якші (мета: знайти межу).
THRESHOLDS = {
    "baseline": {"p95_ms": 500, "error_rate": 0.01},
    "load": {"p95_ms": 500, "error_rate": 0.01},
    "stress": {"p95_ms": 1500, "error_rate": 0.05},
    "spike": {"p95_ms": 1500, "error_rate": 0.05},
}


def percentile(values, q):
    """Лінійна інтерполяція між рангами (як у k6/numpy)."""
    if not values:
        return None
    data = sorted(values)
    pos = (len(data) - 1) * q
    low = int(pos)
    high = min(low + 1, len(data) - 1)
    return data[low] + (data[high] - data[low]) * (pos - low)


def from_jtl(path):
    elapsed, failures, starts, ends = [], 0, [], []
    with open(path, newline="", encoding="utf-8") as handle:
        for row in csv.DictReader(handle):
            ms = float(row["elapsed"])
            ts = float(row["timeStamp"])
            elapsed.append(ms)
            starts.append(ts)
            ends.append(ts + ms)
            if row["success"].strip().lower() != "true":
                failures += 1
    if not elapsed:
        return None
    seconds = max((max(ends) - min(starts)) / 1000.0, 0.001)
    return {
        "tool": "JMeter",
        "avg_ms": sum(elapsed) / len(elapsed),
        "p95_ms": percentile(elapsed, 0.95),
        "requests": len(elapsed),
        "throughput_rps": len(elapsed) / seconds,
        "error_rate": failures / len(elapsed),
    }


def from_k6(path):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    data["tool"] = "k6"
    return data


def verdict(profile, row):
    limit = THRESHOLDS[profile]
    ok_p95 = row["p95_ms"] is not None and row["p95_ms"] < limit["p95_ms"]
    ok_err = row["error_rate"] is not None and row["error_rate"] < limit["error_rate"]
    return ok_p95 and ok_err


def collect(results):
    rows = []
    for profile in PROFILES:
        k6_file = results / f"k6-{profile}-summary.json"
        jm_file = results / f"jmeter-{profile}.jtl"
        if k6_file.exists():
            rows.append(dict(from_k6(k6_file), profile=profile))
        if jm_file.exists():
            rows.append(dict(from_jtl(jm_file), profile=profile))
    return rows


def fmt(value, digits=1, scale=1.0, suffix=""):
    return "n/a" if value is None else f"{value * scale:.{digits}f}{suffix}"


def to_markdown(rows):
    lines = [
        "| Профіль | Інструмент | Запитів | avg, мс | p95, мс | Throughput, req/s | Error rate | Threshold (p95 / error) | Результат |",
        "|---|---|---|---|---|---|---|---|---|",
    ]
    for row in rows:
        limit = THRESHOLDS[row["profile"]]
        lines.append(
            f"| {row['profile']} | {row['tool']} | {fmt(row.get('requests'), 0)} | {fmt(row['avg_ms'])} | {fmt(row['p95_ms'])} | "
            f"{fmt(row['throughput_rps'], 2)} | {fmt(row['error_rate'], 2, 100, '%')} | "
            f"< {limit['p95_ms']} мс / < {limit['error_rate'] * 100:g}% | {'OK' if verdict(row['profile'], row) else 'FAIL'} |"
        )
    return "\n".join(lines) + "\n"


def draw_chart(rows, target):
    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
    except ImportError:
        return False
    profiles = [p for p in PROFILES if any(r["profile"] == p for r in rows)]
    tools = sorted({r["tool"] for r in rows})
    metrics = [("p95_ms", "p95, мс", 1), ("throughput_rps", "Throughput, req/s", 1), ("error_rate", "Error rate, %", 100)]
    fig, axes = plt.subplots(1, 3, figsize=(15, 4.2))
    width = 0.8 / max(len(tools), 1)
    for axis, (key, title, scale) in zip(axes, metrics):
        for index, tool in enumerate(tools):
            values = []
            for profile in profiles:
                match = [r for r in rows if r["profile"] == profile and r["tool"] == tool]
                values.append((match[0][key] or 0) * scale if match else 0)
            positions = [i + index * width for i in range(len(profiles))]
            axis.bar(positions, values, width, label=tool)
        axis.set_xticks([i + width * (len(tools) - 1) / 2 for i in range(len(profiles))])
        axis.set_xticklabels(profiles)
        axis.set_title(title)
        axis.grid(axis="y", alpha=0.3)
    axes[0].legend()
    fig.suptitle("SUT B (варіант 11): порівняння профілів навантаження")
    fig.tight_layout()
    fig.savefig(target, dpi=130)
    return True


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--results", default="results")
    parser.add_argument("--fail-on-threshold", action="store_true", help="код виходу 1, якщо будь-який threshold порушено")
    args = parser.parse_args()
    results = Path(args.results)
    rows = collect(results)
    if not rows:
        print(f"У {results}/ немає результатів (k6-*-summary.json або jmeter-*.jtl).", file=sys.stderr)
        return 2
    table = to_markdown(rows)
    (results / "comparison.md").write_text(table, encoding="utf-8")
    print(table)
    print("Збережено:", results / "comparison.md")
    if draw_chart(rows, results / "comparison.png"):
        print("Збережено:", results / "comparison.png")
    else:
        print("matplotlib не встановлено — графік comparison.png пропущено (pip install matplotlib).")
    failed = [r for r in rows if not verdict(r["profile"], r)]
    if failed and args.fail_on_threshold:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
