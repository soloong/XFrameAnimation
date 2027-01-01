"""Run against an installed debug demo on an unlocked device. Stops the demo between samples."""
import secrets
import statistics
import subprocess
import sys
import time

if len(sys.argv) != 2:
    sys.exit("Usage: python3 scripts/benchmark.py DEVICE_SERIAL")


def adb(*args):
    return subprocess.check_output(["adb", "-s", sys.argv[1], *args], text=True, timeout=30)


def sample(player):
    trial = str(secrets.randbelow(2**31))
    adb("shell", "am", "start", "-S", "-W", "-n",
        "io.github.soloong.xframe.demo/.BenchmarkActivity",
        "--es", "player", player, "--ei", "trial", trial)
    time.sleep(7)
    for _ in range(12):
        time.sleep(1)
        for line in adb("logcat", "-d", "-v", "raw", "-s", "XFrameBench:I", "*:S").splitlines():
            if line.startswith(f"{trial} {player} "):
                values = list(map(float, line.split()[2:]))
                if len(values) != 8:
                    sys.exit("Unexpected benchmark output. Rebuild and reinstall the debug demo.")
                load_ms, window_ms, changes, cpu_ms, pss, frames, late, dropped = values
                rate = 100 * late / frames if frames and not dropped else None
                return (load_ms, window_ms, int(changes), int(cpu_ms), int(pss),
                        changes * 1000 / window_ms, cpu_ms * 1000 / window_ms,
                        cpu_ms / changes, int(frames), int(late), int(dropped), rate)
    sys.exit(f"No result for {player}. Check adb logcat and device lock state.")


def display(values):
    return "\t".join("NA" if value is None else f"{value:.3f}" if isinstance(value, float)
                     else str(value) for value in values)


players = ["system", "lazy", "atlas"]
results = {p: [] for p in players}
print("round\tplayer\tload_ms\twindow_ms\tchanges\tprocess_cpu_ms\tdelta_pss_KiB"
      "\tchanges_per_s\tprocess_cpu_ms_per_s\tprocess_cpu_ms_per_change"
      "\tmeasured_window_frames\tlate_window_frames\tdropped_reports\twindow_jank_pct", flush=True)
for i in range(3):
    for name in players[i:] + players[:i]:
        values = sample(name)
        results[name].append(values)
        print(display((i + 1, name, *values)), flush=True)
for name, rows in results.items():
    columns = zip(*rows)
    medians = [None if None in column else statistics.median(column) for column in columns]
    print(display(("median", name, *medians)))
