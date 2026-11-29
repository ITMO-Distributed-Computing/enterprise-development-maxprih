#!/usr/bin/env python3
"""Collects container CPU (cores) and RAM working set (MiB) from Prometheus cAdvisor metrics
for an exact [start, end] Unix timestamp window."""

import argparse
import json
import sys
import urllib.parse
import urllib.request

COMPONENTS = [
    "nginx",
    "api-gateway",
    "book-service",
    "cart-service",
    "postgres",
    "rabbitmq",
    "redis",
    "keycloak",
]
COMP_REGEX = "|".join(COMPONENTS)


def prom_get(base_url: str, path: str, params: dict) -> dict:
    qs = urllib.parse.urlencode(params)
    url = f"{base_url.rstrip('/')}{path}?{qs}"
    with urllib.request.urlopen(url, timeout=15) as resp:
        data = json.loads(resp.read().decode("utf-8"))
    if data.get("status") != "success":
        raise RuntimeError(f"Prometheus error for {path}: {data}")
    return data["data"]


def detect_mode(base_url: str, ref_ts: float) -> str:
    """Detect whether cAdvisor exposes `container` labels directly or only pod-level series."""
    q = f'count(container_memory_working_set_bytes{{namespace="bookstore",container=~"{COMP_REGEX}"}})'
    res = prom_get(base_url, "/api/v1/query", {"query": q, "time": f"{ref_ts:.3f}"})
    if res.get("result") and float(res["result"][0]["value"][1]) > 0:
        return "container"
    return "pod"


def component_from_metric(metric: dict, mode: str) -> str:
    if mode == "container":
        return metric.get("container", "")
    pod = metric.get("pod", "")
    for comp in COMPONENTS:
        if pod == comp or pod.startswith(comp + "-"):
            return comp
    return ""


def collect(base_url: str, start_ts: float, end_ts: float, step: int) -> dict:
    window_sec = max(int(round(end_ts - start_ts)), 15)
    mode = detect_mode(base_url, end_ts)

    if mode == "container":
        cpu_inc_q = (
            f'sum by (container) (increase(container_cpu_usage_seconds_total{{'
            f'namespace="bookstore",container=~"{COMP_REGEX}"}}[{window_sec}s])) / {window_sec}'
        )
        cpu_rate_q = (
            f'sum by (container) (rate(container_cpu_usage_seconds_total{{'
            f'namespace="bookstore",container=~"{COMP_REGEX}"}}[35s]))'
        )
        ram_q = (
            f'sum by (container) (container_memory_working_set_bytes{{'
            f'namespace="bookstore",container=~"{COMP_REGEX}"}}) / 1048576'
        )
    else:
        pod_regex = f"({COMP_REGEX})-.*"
        cpu_inc_q = (
            f'sum by (pod) (increase(container_cpu_usage_seconds_total{{'
            f'namespace="bookstore",container="",pod=~"{pod_regex}"}}[{window_sec}s])) / {window_sec}'
        )
        cpu_rate_q = (
            f'sum by (pod) (rate(container_cpu_usage_seconds_total{{'
            f'namespace="bookstore",container="",pod=~"{pod_regex}"}}[35s]))'
        )
        ram_q = (
            f'sum by (pod) (container_memory_working_set_bytes{{'
            f'namespace="bookstore",container="",pod=~"{pod_regex}"}}) / 1048576'
        )

    inc_data = prom_get(base_url, "/api/v1/query", {"query": cpu_inc_q, "time": f"{end_ts:.3f}"})
    rate_data = prom_get(
        base_url,
        "/api/v1/query_range",
        {"query": cpu_rate_q, "start": f"{start_ts:.3f}", "end": f"{end_ts:.3f}", "step": str(step)},
    )
    ram_data = prom_get(
        base_url,
        "/api/v1/query_range",
        {"query": ram_q, "start": f"{start_ts:.3f}", "end": f"{end_ts:.3f}", "step": str(step)},
    )

    cpu_inc_by_comp = {c: 0.0 for c in COMPONENTS}
    cpu_inc_present = set()
    for item in inc_data.get("result", []):
        comp = component_from_metric(item["metric"], mode)
        if comp in cpu_inc_by_comp:
            cpu_inc_by_comp[comp] += float(item["value"][1])
            cpu_inc_present.add(comp)

    cpu_ts_by_comp = {c: {} for c in COMPONENTS}
    for item in rate_data.get("result", []):
        comp = component_from_metric(item["metric"], mode)
        if comp not in cpu_ts_by_comp:
            continue
        for ts, val in item.get("values", []):
            cpu_ts_by_comp[comp][ts] = cpu_ts_by_comp[comp].get(ts, 0.0) + float(val)

    ram_ts_by_comp = {c: {} for c in COMPONENTS}
    for item in ram_data.get("result", []):
        comp = component_from_metric(item["metric"], mode)
        if comp not in ram_ts_by_comp:
            continue
        for ts, val in item.get("values", []):
            ram_ts_by_comp[comp][ts] = ram_ts_by_comp[comp].get(ts, 0.0) + float(val)

    components_out = {}
    all_cpu_ts = set()
    all_ram_ts = set()
    for comp in COMPONENTS:
        c_vals = list(cpu_ts_by_comp[comp].values())
        r_vals = list(ram_ts_by_comp[comp].values())
        all_cpu_ts.update(cpu_ts_by_comp[comp].keys())
        all_ram_ts.update(ram_ts_by_comp[comp].keys())

        if comp in cpu_inc_present and cpu_inc_by_comp[comp] >= 0:
            cpu_avg = cpu_inc_by_comp[comp]
        else:
            cpu_avg = sum(c_vals) / len(c_vals) if c_vals else 0.0
        cpu_max = max(c_vals + [cpu_avg]) if c_vals else cpu_avg
        ram_avg = sum(r_vals) / len(r_vals) if r_vals else 0.0
        ram_max = max(r_vals) if r_vals else 0.0

        components_out[comp] = {
            "cpu_avg_cores": round(cpu_avg, 5),
            "cpu_max_cores": round(cpu_max, 5),
            "cpu_samples": len(c_vals),
            "ram_avg_mib": round(ram_avg, 2),
            "ram_max_mib": round(ram_max, 2),
            "ram_samples": len(r_vals),
        }

    total_cpu_series = [
        sum(cpu_ts_by_comp[c].get(ts, 0.0) for c in COMPONENTS) for ts in sorted(all_cpu_ts)
    ]
    total_ram_series = [
        sum(ram_ts_by_comp[c].get(ts, 0.0) for c in COMPONENTS) for ts in sorted(all_ram_ts)
    ]
    total_cpu_avg = sum(components_out[c]["cpu_avg_cores"] for c in COMPONENTS)
    total_ram_avg = sum(components_out[c]["ram_avg_mib"] for c in COMPONENTS)
    total_out = {
        "cpu_avg_cores": round(total_cpu_avg, 5),
        "cpu_max_cores": round(max(total_cpu_series + [total_cpu_avg]), 5),
        "ram_avg_mib": round(total_ram_avg, 2),
        "ram_max_mib": round(max(total_ram_series + [total_ram_avg]), 2),
    }

    return {
        "prometheus_url": base_url,
        "label_mode": mode,
        "start_ts": round(start_ts, 3),
        "end_ts": round(end_ts, 3),
        "window_sec": window_sec,
        "step_sec": step,
        "components": components_out,
        "total": total_out,
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--prom-url", default="http://localhost:9090")
    parser.add_argument("--start", type=float, required=True)
    parser.add_argument("--end", type=float, required=True)
    parser.add_argument("--step", type=int, default=5)
    parser.add_argument("--out", required=True)
    args = parser.parse_args()

    result = collect(args.prom_url, args.start, args.end, args.step)
    with open(args.out, "w", encoding="utf-8") as fh:
        json.dump(result, fh, indent=2, ensure_ascii=False)
    print(
        f"Collected Prometheus metrics ({result['label_mode']}): "
        f"total CPU={result['total']['cpu_avg_cores']:.3f} cores, "
        f"total RAM={result['total']['ram_avg_mib']:.1f} MiB -> {args.out}"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
