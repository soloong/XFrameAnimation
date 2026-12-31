"""Run against an installed debug demo on an unlocked device. Stops the demo between samples."""
import secrets
import statistics
import subprocess
import sys
import time

matrix = len(sys.argv) == 3 and sys.argv[2] == "--atlas"
if not matrix and len(sys.argv) != 2:
    sys.exit("Usage: python3 scripts/benchmark.py DEVICE_SERIAL [--atlas]")


def adb(*args):
    return subprocess.check_output(["adb", "-s", sys.argv[1], *args], text=True, timeout=30)


def sample(player, size):
    trial = str(secrets.randbelow(2**31))
    extra = []
    if matrix:
        extra = ["--es", "asset", f"bench{size}_{player}_compact", "--ei", "size", str(size)]
        player = "atlas"
    adb("shell", "am", "start", "-S", "-W", "-n",
        "io.github.soloong.xframe.demo/.BenchmarkActivity",
        "--es", "player", player, "--ei", "trial", trial, *extra)
    time.sleep(7)
    for _ in range(12):
        time.sleep(1)
        for line in adb("logcat", "-d", "-v", "raw", "-s", "XFrameBench:I", "*:S").splitlines():
            if line.startswith(f"{trial} {player} "):
                return list(map(float, line.split()[2:]))
    sys.exit(f"No result for {player}. Check adb logcat and device lock state.")


players = ["memory", "balanced", "performance"] if matrix else ["system", "lazy", "atlas"]
sizes = [256, 384, 512] if matrix else [256]
results = {}
print("round player load_ms frame_changes/s cpu_ms/s delta_pss_KiB")
for i in range(3):
    for size in sizes:
        for player in players[i:] + players[:i]:
            name = f"bench{size}_{player}" if matrix else player
            values = sample(player, size)
            results.setdefault(name, []).append(values)
            print(i + 1, name, *values, flush=True)
for name, rows in results.items():
    print("median", name, *map(statistics.median, zip(*rows)))
