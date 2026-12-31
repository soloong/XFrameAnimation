"""Exercise the public compiler and resource staging with generated PNG fixtures."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import shutil
import struct
import subprocess
import sys
import zlib

ROOT = Path(__file__).resolve().parents[1]


def chunk(kind, data):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


def frame(index):
    width = 192
    pixels = bytearray((width * 4 + 1) * width)
    for y in range(26, 58):
        offset = y * (width * 4 + 1) + 1 + 4 * (10 + index * 18)
        pixels[offset:offset + 128] = bytes([25, index * 32, 210, 255]) * 32
    header = struct.pack(">IIBBBBB", width, width, 8, 6, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(pixels)) + chunk(b"IEND", b"")


def animation(mode, count):
    items = ''.join(f'<item android:duration="80" android:drawable="@drawable/f{i}"/>' for i in range(count))
    return ('<animation-list xmlns:android="http://schemas.android.com/apk/res/android" '
            'xmlns:xf="http://schemas.android.com/apk/res-auto" android:oneshot="true" '
            f'xf:precompile="{mode}">{items}</animation-list>')


with TemporaryDirectory() as tmp:
    project = Path(tmp)
    for name in ['compiler', 'xframe', 'gradle', 'LICENSES']:
        shutil.copytree(ROOT / name, project / name, ignore=shutil.ignore_patterns('build'))
    for name in ['LICENSE', 'NOTICE', 'build.gradle', 'gradle.properties', 'xframe.gradle']:
        shutil.copy2(ROOT / name, project)
    with (project / "settings.gradle").open("w") as f:
        f.write((ROOT / "settings.gradle").read_text().replace("include ':demo'", ""))
        f.write("include ':fixture'\n")
    module = project / 'fixture'
    res = module / 'src/main/res/drawable'
    res.mkdir(parents=True)
    (module / 'build.gradle').write_text("""
apply plugin: 'com.android.application'
android {
    namespace 'org.example.fixture'
    compileSdk 32
    defaultConfig { minSdk 19 }
}
dependencies { implementation project(':xframe') }
apply from: rootProject.file('xframe.gradle')
""")
    (res.parent.parent / 'AndroidManifest.xml').write_text('<manifest><application/></manifest>')
    for i in range(8):
        (res / f'f{i}.png').write_bytes(frame(i))
    for mode, count in [('lazy', 1), ('both', 2), ('atlas', 8), ('auto', 8)]:
        (res / f'{mode}.xml').write_text(animation(mode, count))
    (res / 'short_run.xml').write_text(animation('auto', 2))
    wrapper = 'gradlew.bat' if os.name == 'nt' else 'gradlew'
    cmd = [str(ROOT / wrapper), *sys.argv[1:], ':fixture:processDebugResources', ':fixture:mergeDebugAssets']
    subprocess.run(cmd, cwd=project, check=True)
    output = module / 'build/generated/xframe'
    staged = output / 'res/drawable'
    compiled = output / 'compiled'
    report = (compiled / 'auto.txt').read_text()
    assert 'drawable_short_run lazy:' in report and 'drawable_auto atlas:' in report, report
    assert (staged / 'f1.png').exists() and not (staged / 'f2.png').exists()
    for name in ['auto', 'atlas', 'both']:
        base = compiled / 'assets/xframe' / f'drawable_{name}_compact'
        assert base.with_suffix('.png').is_file()
        assert base.with_suffix('.idx').is_file()
        xml = (staged / f'{name}.xml').read_text()
        assert ('<item' in xml) == (name == 'both') and 'xframeAtlas' in xml
    assert all((res / f'f{i}.png').read_bytes() == frame(i) for i in range(8))
    print(report, 'Verified all modes and shared frames.')
