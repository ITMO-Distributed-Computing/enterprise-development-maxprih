#!/usr/bin/env python3
"""Generates all Lab 3 matplotlib figures strictly from raw CSV results in tests/results/lab3/."""

import csv
import os
import sys

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RES_DIR = os.path.join(ROOT, "tests", "results", "lab3")
IMG_DIR = os.path.join(ROOT, "docs", "rvs", "img")

COMPONENTS = [
    ("keycloak", "Keycloak", "#d62728"),
    ("postgres", "PostgreSQL (3 пода)", "#1f77b4"),
    ("book_service", "book-service (2 пода)", "#2ca02c"),
    ("cart_service", "cart-service (2 пода)", "#ff7f0e"),
    ("api_gateway", "api-gateway (2 пода)", "#9467bd"),
    ("rabbitmq", "RabbitMQ (3 пода)", "#8c564b"),
    ("nginx", "Nginx", "#17becf"),
    ("redis", "Redis", "#7f7f7f"),
]


def read_csv(path: str) -> list[dict]:
    with open(path, encoding="utf-8") as fh:
        return list(csv.DictReader(fh))


def style_axes(ax, title: str, xlabel: str, ylabel: str) -> None:
    ax.set_title(title, fontsize=11, fontweight="bold", pad=10)
    ax.set_xlabel(xlabel, fontsize=10)
    ax.set_ylabel(ylabel, fontsize=10)
    ax.grid(True, linestyle="--", alpha=0.45)


def plot_performance(perf_rows: list[dict]) -> None:
    rates = [float(r["rate_scenarios_s"]) for r in perf_rows]
    avg_ms = [float(r["latency_avg_ms"]) for r in perf_rows]
    p50_ms = [float(r["latency_p50_ms"]) for r in perf_rows]
    p95_ms = [float(r["latency_p95_ms"]) for r in perf_rows]
    p99_ms = [float(r["latency_p99_ms"]) for r in perf_rows]
    actual_rps = [float(r["actual_rps"]) for r in perf_rows]
    ok_rps = [float(r["ok_rps"]) for r in perf_rows]
    err_pct = [float(r["failed_rate_pct"]) for r in perf_rows]

    # 1. Latency & Throughput
    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(13.5, 5.2), dpi=180)
    ax1.plot(rates, p50_ms, marker="o", linewidth=2, label="p50 (медиана)", color="#1f77b4")
    ax1.plot(rates, avg_ms, marker="s", linewidth=2, label="avg (среднее)", color="#2ca02c")
    ax1.plot(rates, p95_ms, marker="^", linewidth=2, label="p95", color="#ff7f0e")
    ax1.plot(rates, p99_ms, marker="D", linewidth=2, label="p99", color="#d62728")
    style_axes(ax1, "Время отклика от интенсивности нагрузки", "Заданная нагрузка (сценариев/с)", "Время отклика, мс")
    ax1.legend(loc="upper left", fontsize=9)
    ax1.set_xticks(rates)

    l1 = ax2.plot(rates, actual_rps, marker="o", linewidth=2, label="Фактический RPS (всего)", color="#1f77b4")
    l2 = ax2.plot(rates, ok_rps, marker="s", linewidth=2, linestyle="--", label="Успешный RPS", color="#2ca02c")
    style_axes(ax2, "Пропускная способность и доля ошибок", "Заданная нагрузка (сценариев/с)", "Пропускная способность, RPS")
    ax2.set_xticks(rates)

    ax2_r = ax2.twinx()
    l3 = ax2_r.plot(rates, err_pct, marker="^", linewidth=2, color="#d62728", label="Доля ошибок, %")
    ax2_r.set_ylabel("Доля ошибок запросов, %", fontsize=10, color="#d62728")
    ax2_r.tick_params(axis="y", labelcolor="#d62728")
    max_err = max(err_pct) if err_pct else 1.0
    ax2_r.set_ylim(0, max(5.0, max_err * 1.25))

    lines = l1 + l2 + l3
    labels = [l.get_label() for l in lines]
    ax2.legend(lines, labels, loc="upper left", fontsize=9)

    fig.tight_layout()
    fig.savefig(os.path.join(IMG_DIR, "lab3-perf-latency-rps.png"))
    plt.close(fig)

    # 2. CPU usage by component and total
    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(13.5, 5.4), dpi=180)
    cpu_series = [[float(r[f"cpu_{key}_cores"]) for r in perf_rows] for key, _, _ in COMPONENTS]
    cpu_total = [float(r["cpu_total_cores"]) for r in perf_rows]

    ax1.stackplot(
        rates,
        *cpu_series,
        labels=[label for _, label, _ in COMPONENTS],
        colors=[color for _, _, color in COMPONENTS],
        alpha=0.82,
    )
    ax1.plot(rates, cpu_total, color="black", linewidth=2.2, marker="o", markersize=4, label="Суммарно (8 комп.)")
    style_axes(ax1, "Суммарное потребление CPU по компонентам", "Заданная нагрузка (сценариев/с)", "CPU, ядра")
    ax1.set_xticks(rates)
    ax1.legend(loc="upper left", fontsize=8, ncol=2)

    for (key, label, color), vals in zip(COMPONENTS, cpu_series):
        ax2.plot(rates, vals, marker="o", linewidth=1.9, markersize=4.5, label=label, color=color)
    style_axes(ax2, "Потребление CPU отдельных компонентов", "Заданная нагрузка (сценариев/с)", "CPU, ядра")
    ax2.set_xticks(rates)
    ax2.set_ylim(0, max(max(v) for v in cpu_series) * 1.25)
    ax2.legend(loc="upper left", fontsize=8, ncol=2)

    fig.tight_layout()
    fig.savefig(os.path.join(IMG_DIR, "lab3-perf-cpu.png"))
    plt.close(fig)

    # 3. Memory working set by component and total
    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(13.5, 5.4), dpi=180)
    ram_series = [[float(r[f"ram_{key}_mib"]) for r in perf_rows] for key, _, _ in COMPONENTS]
    ram_total = [float(r["ram_total_mib"]) for r in perf_rows]

    ax1.stackplot(
        rates,
        *ram_series,
        labels=[label for _, label, _ in COMPONENTS],
        colors=[color for _, _, color in COMPONENTS],
        alpha=0.82,
    )
    ax1.plot(rates, ram_total, color="black", linewidth=2.2, marker="o", markersize=4, label="Суммарно (8 комп.)")
    style_axes(ax1, "Суммарное потребление RAM (working set)", "Заданная нагрузка (сценариев/с)", "Память, МиБ")
    ax1.set_xticks(rates)
    ax1.set_ylim(0, max(ram_total) * 1.28)
    ax1.legend(loc="upper left", fontsize=8, ncol=2)

    for (key, label, color), vals in zip(COMPONENTS, ram_series):
        ax2.plot(rates, vals, marker="o", linewidth=1.9, markersize=4.5, label=label, color=color)
    style_axes(ax2, "Потребление RAM по компонентам", "Заданная нагрузка (сценариев/с)", "Память, МиБ")
    ax2.set_xticks(rates)
    ax2.set_ylim(0, max(max(v) for v in ram_series) * 1.26)
    ax2.legend(loc="upper left", fontsize=8, ncol=2)

    fig.tight_layout()
    fig.savefig(os.path.join(IMG_DIR, "lab3-perf-memory.png"))
    plt.close(fig)


def plot_availability(avail_rows: list[dict]) -> None:
    restart_rows = sorted(
        [r for r in avail_rows if r["series"] == "restart"], key=lambda r: float(r["lambda_per_min"])
    )
    pause_rows = sorted(
        [r for r in avail_rows if r["series"] == "pause"], key=lambda r: float(r["lambda_per_min"])
    )

    r_lam = [float(r["lambda_per_min"]) for r in restart_rows]
    r_kg = [float(r["k_g"]) for r in restart_rows]
    r_kreq = [float(r["k_req"]) for r in restart_rows]
    r_err = [float(r["error_rate_pct"]) for r in restart_rows]
    r_down = [float(r["t_down_s"]) for r in restart_rows]

    p_lam = [float(r["lambda_per_min"]) for r in pause_rows]
    p_kg = [float(r["k_g"]) for r in pause_rows]
    p_kreq = [float(r["k_req"]) for r in pause_rows]
    p_err = [float(r["error_rate_pct"]) for r in pause_rows]
    p_down = [float(r["t_down_s"]) for r in pause_rows]
    p_theory = [float(r["k_theory_linear"]) for r in pause_rows]

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(13.5, 5.4), dpi=180)

    pause_total_down = sum(float(r["t_down_s"]) for r in pause_rows if int(r["fault_count"]) > 0)
    pause_total_k = sum(int(r["fault_count"]) for r in pause_rows if int(r["fault_count"]) > 0)
    mttr_avg = pause_total_down / pause_total_k if pause_total_k > 0 else 0.0

    ax1.plot(r_lam, r_kg, marker="o", linewidth=2.2, color="#1f77b4", label="Restart (с резервом): Kг = Tup/Ttotal")
    ax1.plot(r_lam, r_kreq, marker="s", linewidth=1.8, linestyle="--", color="#17becf", label="Restart (с резервом): Kзапр")
    ax1.plot(p_lam, p_kg, marker="^", linewidth=2.2, color="#d62728", label="Pause (полный отказ): Kг = Tup/Ttotal")
    ax1.plot(p_lam, p_kreq, marker="D", linewidth=1.8, linestyle="--", color="#ff7f0e", label="Pause (полный отказ): Kзапр")
    ax1.plot(
        p_lam,
        p_theory,
        linewidth=1.7,
        linestyle=":",
        color="#444444",
        label=f"Теория pause: 1 − λ·MTTRср ({mttr_avg:.1f} с)",
    )
    style_axes(
        ax1,
        "Коэффициент доступности от интенсивности отказов",
        "Интенсивность отказов λ, отк./мин",
        "Коэффициент доступности (0..1)",
    )
    min_k = min(p_kg + p_kreq + r_kg + r_kreq)
    ax1.set_ylim(max(0.0, min_k - 0.12), 1.03)
    ax1.legend(loc="lower left", fontsize=8.5)

    l1 = ax2.plot(r_lam, r_err, marker="o", linewidth=2, color="#1f77b4", label="Restart: ошибки запросов, %")
    l2 = ax2.plot(p_lam, p_err, marker="^", linewidth=2, color="#d62728", label="Pause: ошибки запросов, %")
    style_axes(
        ax2,
        "Доля ошибок и время простоя Tdown (за 180 с)",
        "Интенсивность отказов λ, отк./мин",
        "Доля ошибок запросов, %",
    )

    ax2_r = ax2.twinx()
    l3 = ax2_r.plot(r_lam, r_down, marker="s", linewidth=1.8, linestyle="--", color="#17becf", label="Restart: Tdown, с")
    l4 = ax2_r.plot(p_lam, p_down, marker="D", linewidth=1.8, linestyle="--", color="#ff7f0e", label="Pause: Tdown, с")
    ax2_r.set_ylabel("Суммарный простой Tdown, с", fontsize=10, color="#444444")

    lines = l1 + l2 + l3 + l4
    ax2.legend(lines, [l.get_label() for l in lines], loc="upper left", fontsize=8.5)

    fig.tight_layout()
    fig.savefig(os.path.join(IMG_DIR, "lab3-availability.png"))
    plt.close(fig)


def main() -> int:
    os.makedirs(IMG_DIR, exist_ok=True)
    perf_csv = os.path.join(RES_DIR, "performance_summary.csv")
    avail_csv = os.path.join(RES_DIR, "availability_summary.csv")

    if os.path.exists(perf_csv):
        plot_performance(read_csv(perf_csv))
        print("Generated performance plots in", IMG_DIR)
    else:
        print(f"Skipping performance plots ({perf_csv} not found)")

    if os.path.exists(avail_csv):
        plot_availability(read_csv(avail_csv))
        print("Generated availability plot in", IMG_DIR)
    else:
        print(f"Skipping availability plot ({avail_csv} not found)")

    return 0


if __name__ == "__main__":
    sys.exit(main())
