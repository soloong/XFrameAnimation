"""Generate optional debug benchmark assets from the repo root, using only JDK and Python."""
import shutil
import struct
import subprocess
import tempfile
import zlib
from pathlib import Path

OUT = Path('demo/build/atlasBench')
RES = Path('demo/src/main/res')


def chunk(key, data):
    return struct.pack('>I', len(data)) + key + data + struct.pack('>I', zlib.crc32(key + data))


def sprite(size, i):
    # Six separated squares moving inside the central band. Color changes every frame.
    stride = size * 4 + 1
    pixels = bytearray(size * stride)
    side = size // 16
    for k in range(6):
        x = size // 5 + (k % 3) * size // 4 + (i * (k + 1)) % side
        y = size // 3 + (k // 3) * size // 5 + (i + k) % side
        for row in range(y, y + side):
            offset = row * stride + 4 * x + 1
            pixels[offset:offset + 4 * side] = bytes([30 * k, 7 * i, 210, 255]) * side
    header = struct.pack('>IIBBBBB', size, size, 8, 6, 0, 0, 0)
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', header) +
            chunk(b'IDAT', zlib.compress(pixels)) + chunk(b'IEND', b''))


with tempfile.TemporaryDirectory() as tmp:
    work = Path(tmp)
    images = work / 'drawable-nodpi'
    images.mkdir()
    OUT.mkdir(parents=True, exist_ok=True)
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', tmp, *Path('compiler').glob('*.java')], check=True)
    for size, count in [(256, 16), (384, 24), (512, 32)]:
        xml = RES / 'drawable/orbit_atlas.xml'
        folder = RES / 'drawable-nodpi'
        if size != 256:
            folder = images
            xml = work / 'animation.xml'
            items = []
            for i in range(count):
                (images / f'f{i}.png').write_bytes(sprite(size, i))
                items.append(f'<item android:duration="60" android:drawable="@drawable/f{i}"/>')
            xml.write_text('<animation-list xmlns:android="http://schemas.android.com/apk/res/android">' +
                           ''.join(items) + '</animation-list>')
        for mode, cap in [('memory', 12), ('balanced', 4), ('performance', 1)]:
            name = f'bench{size}_{mode}'
            subprocess.run(['java', '-Djava.awt.headless=true', '-cp', tmp, 'Pack',
                            xml, folder, work, name, mode], check=True)
            index = (work / (name + '_compact.idx')).read_bytes()
            offset = 21
            for i in range(count):
                draws, = struct.unpack_from('>i', index, offset)
                assert 0 < draws <= cap
                offset += 8 + draws * 24
            assert offset == len(index)
            for ext in ('png', 'idx'):
                shutil.copy2(work / f'{name}_compact.{ext}', OUT)
