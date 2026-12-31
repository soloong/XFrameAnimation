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
                return list(map(float, line.split()[2:]))
    sys.exit(f"No result for {player}. Check adb logcat and device lock state.")


players = ["system", "lazy", "atlas"]
results = {p: [] for p in players}
print("round player load_ms frame_changes/s cpu_ms/s delta_pss_KiB")
for i in range(3):
    for name in players[i:] + players[:i]:
        values = sample(name)
        results[name].append(values)
        print(i + 1, name, *values, flush=True)
for name, rows in results.items():
    print("median", name, *map(statistics.median, zip(*rows)))
