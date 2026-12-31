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
    # Exercise the Gradle XML path with the same source frames for each policy.
    orbit = ROOT / 'demo/src/main/res'
    for png in (orbit / 'drawable-nodpi').glob('orbit_*.png'):
        shutil.copy2(png, res / png.name)
    original = (orbit / 'drawable/orbit_atlas.xml').read_text()
    for strategy in ('memory', 'balanced', 'performance', 'default'):
        xml = original if strategy == 'default' else original.replace(
            '<animation-list ', f'<animation-list xframe:xframeStrategy="{strategy}" ')
        (res / f'orbit_{strategy}.xml').write_text(xml)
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
    indices = {}
    for strategy, limit in [('memory', 12), ('balanced', 4), ('performance', 1), ('default', 12)]:
        xml = (staged / f'orbit_{strategy}.xml').read_text()
        assert 'xframeStrategy' not in xml and 'xframeAtlas' in xml
        index = (compiled / 'assets/xframe' / f'drawable_orbit_{strategy}_compact.idx').read_bytes()
        indices[strategy] = index
        version, once, density, w, h, count = struct.unpack_from('>i?iiii', index)
        assert (version, once, w, h, count) == (-2, False, 256, 256, 16)
        pos = 21
        for _ in range(count):
            draws, = struct.unpack_from('>i', index, pos)
            assert 0 < draws <= limit
            pos += 4 + 24 * draws
            assert struct.unpack_from('>i', index, pos)[0] == 60
            pos += 4
        assert pos == len(index)
    assert indices['default'] == indices['memory']
    assert len(indices['performance']) < len(indices['balanced']) < len(indices['memory'])
    assert all((res / f'f{i}.png').read_bytes() == frame(i) for i in range(8))
    print(report, 'Verified all modes and shared frames.')
