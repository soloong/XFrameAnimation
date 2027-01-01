"""Run against an installed debug demo on an unlocked device. Stops the demo between samples."""
import argparse
import secrets
import statistics
import subprocess
import sys
import time

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("device_serial")
parser.add_argument("--memory", action="store_true", help="sample PSS separately during full playback")
args = parser.parse_args()


def adb(*command):
    return subprocess.check_output(["adb", "-s", args.device_serial, *command], text=True, timeout=30)


def sample(player):
    trial = str(secrets.randbelow(2**31))
    adb("shell", "am", "start", "-S", "-W", "-n",
        "io.github.soloong.xframe.demo/.BenchmarkActivity",
        "--es", "player", player, "--ei", "trial", trial,
        "--ez", "memory_only", str(args.memory).lower())
    time.sleep(7)
    for _ in range(12):
        time.sleep(1)
        prefix = f"{trial} {player} "
        log = adb("logcat", "-d", "-v", "raw", "-s", "XFrameBench:I", "*:S").splitlines()
        trial_lines = [line[len(prefix):] for line in log if line.startswith(prefix)]
        if args.memory:
            snapshots = [tuple(map(int, line.split()[1:])) for line in trial_lines if line.startswith("memory ")]
            # One loaded snapshot plus 15 playback samples, from 0 to 7 s.
            if len(snapshots) == 16:
                return snapshots
        else:
            for line in trial_lines:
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
if args.memory:
    print("round\tplayer\tphase\telapsed_ms\tbaseline_pss_KiB\tpss_KiB\tdelta_pss_KiB", flush=True)
else:
    print("round\tplayer\tload_ms\twindow_ms\tchanges\tprocess_cpu_ms\tdelta_pss_KiB"
          "\tchanges_per_s\tprocess_cpu_ms_per_s\tprocess_cpu_ms_per_change"
          "\tmeasured_window_frames\tlate_window_frames\tdropped_reports\twindow_jank_pct", flush=True)
for i in range(3):
    for name in players[i:] + players[:i]:
        values = sample(name)
        if args.memory:
            for elapsed_ms, baseline, pss in values:
                phase = "loaded" if elapsed_ms < 0 else "playback"
                print(display((i + 1, name, phase, elapsed_ms, baseline, pss, pss - baseline)), flush=True)
        else:
            results[name].append(values)
            print(display((i + 1, name, *values)), flush=True)
if not args.memory:
    for name, rows in results.items():
        columns = zip(*rows)
        medians = [None if None in column else statistics.median(column) for column in columns]
        print(display(("median", name, *medians)))
