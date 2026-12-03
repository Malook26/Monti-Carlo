"""Plots for the Monte Carlo pi report. Usage: python scripts/plot_results.py [results_dir]

Reads the CSV files written by pi.PiExperimentRunner and writes PNG figures into the same folder.
"""
import csv
import math
import os
import sys
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402

OUT = Path(sys.argv[1] if len(sys.argv) > 1 else "results")
BLUE, ORANGE, GREEN, GREY = "#2a6fdb", "#e8833a", "#2e9e6a", "#8a8f98"
SERIES = ["#9ecae1", "#6baed6", "#3182bd", "#08519c", "#08306b"]

plt.rcParams.update({
    "figure.dpi": 150, "font.size": 9, "axes.spines.top": False, "axes.spines.right": False,
    "axes.grid": True, "grid.alpha": 0.25, "legend.frameon": False,
})


def read(name):
    with open(OUT / name, newline="", encoding="utf-8") as f:
        return list(csv.DictReader(f))


def fmt_n(n):
    exp = round(math.log10(n))
    return f"$10^{{{exp}}}$" if 10 ** exp == n else f"{n:,}"


def save(fig, name):
    fig.tight_layout()
    fig.savefig(OUT / name)
    plt.close(fig)
    print("wrote", OUT / name)


def scaling_plots():
    rows = read("scaling.csv")
    sizes = sorted({int(r["points"]) for r in rows})
    big = [n for n in sizes if n >= 1_000_000] or sizes

    # Speedup vs threads, one line per N
    fig, ax = plt.subplots(figsize=(5.2, 3.4))
    max_t = 1
    for i, n in enumerate(sizes):
        par = [r for r in rows if int(r["points"]) == n and r["estimator"] == "parallel"]
        t = [int(r["threads"]) for r in par]
        max_t = max(max_t, *t)
        ax.plot(t, [float(r["speedup"]) for r in par], marker="o", ms=3.5, lw=1.6,
                color=SERIES[i % len(SERIES)], label=f"N = {fmt_n(n)}")
    cpus = os.cpu_count() or max_t
    ideal_x = sorted({1, min(cpus, max_t), max_t})
    ax.plot(ideal_x, [min(x, cpus) for x in ideal_x], ls="--", lw=1, color=GREY,
            label=f"ideal: min(threads, {cpus} HW threads)")
    ax.set_xscale("log", base=2)
    ax.set_xticks(sorted({int(r["threads"]) for r in rows}))
    ax.get_xaxis().set_major_formatter(matplotlib.ticker.ScalarFormatter())
    ax.set_xlabel("threads in fixed pool")
    ax.set_ylabel("speedup  $T_{seq} / T_{par}$")
    ax.set_title("Speedup vs threads")
    ax.legend(fontsize=7.5)
    save(fig, "fig_speedup.png")

    # Runtime vs N (log-log) for sequential and a few thread counts
    fig, ax = plt.subplots(figsize=(5.2, 3.4))
    seq = [r for r in rows if r["estimator"] == "sequential"]
    ax.plot([int(r["points"]) for r in seq], [float(r["median_ms"]) for r in seq],
            marker="s", ms=3.5, color=ORANGE, lw=1.8, label="sequential")
    thread_counts = sorted({int(r["threads"]) for r in rows if r["estimator"] == "parallel"})
    shown = [t for t in thread_counts if t in (2, 4, 8)] + [max(t for t in thread_counts if t <= 16)]
    for i, t in enumerate(dict.fromkeys(shown)):
        par = [r for r in rows if r["estimator"] == "parallel" and int(r["threads"]) == t]
        ax.plot([int(r["points"]) for r in par], [float(r["median_ms"]) for r in par],
                marker="o", ms=3, lw=1.4, color=SERIES[(i + 1) % len(SERIES)], label=f"parallel, {t} threads")
    ax.set_xscale("log")
    ax.set_yscale("log")
    ax.set_xlabel("N (points)")
    ax.set_ylabel("median wall time (ms)")
    ax.set_title("Runtime vs problem size")
    ax.legend(fontsize=7.5)
    save(fig, "fig_runtime.png")

    # Efficiency at the largest N
    n = big[-1]
    par = [r for r in rows if int(r["points"]) == n and r["estimator"] == "parallel"]
    fig, ax = plt.subplots(figsize=(5.2, 3.0))
    labels = [r["threads"] for r in par]
    ax.bar(labels, [float(r["efficiency"]) for r in par], color=BLUE, width=0.6)
    ax.axhline(1.0, ls="--", lw=1, color=GREY)
    ax.set_xlabel("threads")
    ax.set_ylabel("efficiency  (speedup / threads)")
    ax.set_title(f"Parallel efficiency, N = {fmt_n(n)}")
    ax.grid(axis="x", visible=False)
    save(fig, "fig_efficiency.png")


def granularity_plot():
    rows = read("granularity.csv")
    fig, ax = plt.subplots(figsize=(5.2, 3.0))
    tasks = [int(r["tasks"]) for r in rows]
    med = [float(r["median_ms"]) for r in rows]
    sd = [float(r["stdev_ms"]) for r in rows]
    ax.errorbar(tasks, med, yerr=sd, marker="o", ms=4, capsize=3, color=BLUE, lw=1.6)
    for r, x, y in zip(rows, tasks, med):
        ax.annotate(f'{r["tasks_per_thread"]}/thr', (x, y), textcoords="offset points", xytext=(0, 7),
                    ha="center", fontsize=7, color=GREY)
    ax.set_xscale("log", base=2)
    ax.set_xlabel("total Callable tasks")
    ax.set_ylabel("median wall time (ms)")
    ax.set_title(f'Task granularity (N = {fmt_n(int(rows[0]["points"]))}, {rows[0]["threads"]} threads)')
    save(fig, "fig_granularity.png")


def convergence_plots():
    rows = read("convergence.csv")
    n = [int(r["points"]) for r in rows]
    fig, ax = plt.subplots(figsize=(5.2, 3.4))
    ax.plot(n, [float(r["theoretical_se"]) for r in rows], ls="--", color=GREY, lw=1.2,
            label=r"theory $1.642/\sqrt{N}$")
    ax.plot(n, [float(r["empirical_sd"]) for r in rows], marker="o", ms=4, color=BLUE, lw=1.6,
            label="empirical SD of estimates")
    ax.plot(n, [float(r["mean_abs_error"]) for r in rows], marker="s", ms=3.5, color=ORANGE, lw=1.4,
            label=r"mean $|\hat\pi - \pi|$")
    ax.set_xscale("log")
    ax.set_yscale("log")
    ax.set_xlabel("N (points)")
    ax.set_ylabel("error")
    ax.set_title(f'Error vs N ({rows[0]["repeats"]} runs per N): slope = -1/2')
    ax.legend(fontsize=7.5)
    save(fig, "fig_error_convergence.png")

    trace = read("trace.csv")
    tn = [int(r["points"]) for r in trace]
    est = [float(r["pi_estimate"]) for r in trace]
    se = [float(r["theoretical_se"]) for r in trace]
    fig, ax = plt.subplots(figsize=(5.2, 3.4))
    ax.fill_between(tn, [math.pi - 2 * s for s in se], [math.pi + 2 * s for s in se],
                    color=BLUE, alpha=0.12, lw=0, label=r"$\pi \pm 2\,$SE (95%)")
    ax.axhline(math.pi, color=GREY, lw=1, ls="--", label=r"$\pi$")
    ax.plot(tn, est, color=BLUE, lw=1.6, label="running estimate (one run)")
    ax.set_xscale("log")
    ax.set_ylim(math.pi - 0.35, math.pi + 0.35)
    ax.set_xlabel("N (points sampled so far)")
    ax.set_ylabel(r"$\hat\pi$")
    ax.set_title(r"Convergence of $\hat\pi$ toward $\pi$")
    ax.legend(fontsize=7.5, loc="upper right")
    save(fig, "fig_pi_vs_n.png")


if __name__ == "__main__":
    scaling_plots()
    granularity_plot()
    convergence_plots()
