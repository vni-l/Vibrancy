"""Resume o FrameTimeline das janelas de rolagem capturadas no A06."""
import argparse
import csv
import io
import json
from pathlib import Path
from statistics import median
import subprocess


DEFAULT_PROCESSOR = Path(__file__).resolve().parents[2] / "Temporario/perf-etapa-01/trace_processor_shell"


def matched_frames(processor, trace, gfx):
    tokens = set()
    header = None
    for row in csv.reader(gfx.read_text().splitlines()):
        if row[:1] == ["Flags"]:
            header = row
        elif row[:1] == ["0"] and header:
            frame = dict(zip(header, row))
            if 0 < int(frame["IntendedVsync"]) < int(frame["FrameCompleted"]) < 2**61:
                tokens.add(int(frame["FrameTimelineVsyncId"]))
    token_list = ",".join(map(str, sorted(tokens)))
    if not token_list:
        return [], 0
    sql = f"""
        INCLUDE PERFETTO MODULE android.frames.timeline;
        SELECT DISTINCT f.frame_id AS token,
          (r.ts + r.dur - d.ts) / 1e6 AS cpu,
          (MAX(a.ts + a.dur, r.ts + r.dur) - e.ts - e.dur) / 1e6 AS overrun,
          (MAX(a.ts + a.dur, r.ts + r.dur) - e.ts) / 1e6 AS total,
          a.present_type AS apresentacao,
          a.jank_type AS jank
        FROM android_frames f
        JOIN process p ON p.upid = f.upid
        JOIN slice d ON d.id = f.do_frame_id AND d.dur > 0
        JOIN slice r ON r.id = f.draw_frame_id AND r.dur > 0
        JOIN actual_frame_timeline_slice a ON a.id = f.actual_frame_timeline_id AND a.dur > 0
        JOIN expected_frame_timeline_slice e ON e.id = f.expected_frame_timeline_id AND e.dur > 0
        WHERE p.name = 'com.vibrancy.perf.audit' AND f.frame_id IN ({token_list})
        ORDER BY f.frame_id
    """
    result = subprocess.run([processor, "--no-agent", "query", trace, sql],
                            check=True, capture_output=True, text=True)
    rows = list(csv.DictReader(io.StringIO(result.stdout)))
    counts = {}
    for row in rows:
        token = row["token"]
        counts[token] = counts.get(token, 0) + 1
    return [row for row in rows if counts[row["token"]] == 1], len(tokens)


def nearest_p95(values):
    ordered = sorted(values)
    return ordered[int((len(ordered) - 1) * .95 + .5)]


def summarize(directory, processor):
    groups = {}
    trace_details = {}
    for row in map(json.loads, (directory / "medicoes.jsonl").read_text().splitlines()):
        stem = row["janela"]
        size, _, journey = stem.split("-", 2)
        if journey.startswith("rolagem-"):
            matched, tokens = matched_frames(processor, directory / (stem + ".pftrace"),
                                               directory / (stem + "-gfx.txt"))
            trace_details[stem] = matched
            row["ft_pareados"] = len(matched)
            row["tokens_gfx_unicos"] = tokens
            if matched:
                row["ft_perdeu_pct"] = 100 * sum(float(f["overrun"]) > 0 for f in matched) / len(matched)
                row["ft_p95_total_ms"] = nearest_p95(float(f["total"]) for f in matched)
                row["ft_p95_cpu_ms"] = nearest_p95(float(f["cpu"]) for f in matched)
                row["ft_pior_ms"] = max(float(f["total"]) for f in matched)
        groups.setdefault((size, journey), []).append(row)

    summary = {}
    for (size, journey), data in groups.items():
        print(size, journey, len(data), "rodadas", end=" ")
        metrics = {
            "am_ms": [r["am_total_ms"] for r in data if "am_total_ms" in r],
            "pss_mib": [r["pss_kib"] / 1024 for r in data],
        }
        if journey.startswith("rolagem-"):
            metrics.update({
                "gfx_p95_ms": [r["duration_ms"]["p95"] for r in data if "duration_ms" in r],
                "ft_pareados": [r["ft_pareados"] for r in data],
                "tokens_gfx_unicos": [r["tokens_gfx_unicos"] for r in data],
            })
            for metric in ("ft_perdeu_pct", "ft_p95_total_ms", "ft_p95_cpu_ms", "ft_pior_ms"):
                metrics[metric] = [r[metric] for r in data if metric in r]
        result = {}
        for key, values in metrics.items():
            if values:
                result[key] = {"mediana": round(median(values), 2), "amostras": [round(v, 2) for v in values]}
        summary[f"{size}-{journey}"] = result
        print(json.dumps(result))
    (directory / "resumo.json").write_text(json.dumps(summary, indent=2) + "\n")
    (directory / "quadros-frametimeline.json").write_text(json.dumps(trace_details, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("diretorio", type=Path)
    parser.add_argument("--processor", type=Path, default=DEFAULT_PROCESSOR)
    args = parser.parse_args()
    summarize(args.diretorio, args.processor)
