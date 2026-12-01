"""Validate the blackout overlay exported for a Minecraft resource pack."""
import json
from pathlib import Path
import struct
import sys
import zipfile
import zlib

with zipfile.ZipFile(Path(sys.argv[1])) as pack:
    provider, = json.loads(pack.read('assets/minecraft/font/default.json'))['providers']
    assert provider['type'] == 'bitmap'
    assert provider['chars'] == [chr(0xF0001)], 'Do not replace ordinary font characters'
    assert 0 < provider['ascent'] < provider['height']
    # Titles scale glyphs fourfold; cover an 8K viewport even at GUI scale one.
    assert min(provider['ascent'], provider['height'] - provider['ascent']) * 4 > 4320
    assert provider['height'] * 4 > 7680
    namespace, texture = provider['file'].split(':')
    png = pack.read(f'assets/{namespace}/textures/{texture}')
    assert png[:8] == b'\x89PNG\r\n\x1a\n'
    offset, pixels = 8, b''
    while offset < len(png):
        size, = struct.unpack_from('>I', png, offset)
        kind, body = png[offset+4:offset+8], png[offset+8:offset+8+size]
        crc, = struct.unpack_from('>I', png, offset+8+size)
        assert crc == zlib.crc32(kind + body)
        if kind == b'IHDR':
            assert struct.unpack('>2I5B', body) == (1, 1, 8, 6, 0, 0, 0)
        if kind == b'IDAT':
            pixels += body
        offset += size + 12
    assert zlib.decompress(pixels) == b'\x00\x00\x00\x00\xff', 'Texture must be opaque black'
    model = json.loads(pack.read('assets/runeslegendary/models/effect/night_blackout.json'))
    plane, = model['elements']
    assert set(plane['faces']) == {'north', 'south'}, 'Both sides must render'
    assert all('cullface' not in face for face in plane['faces'].values())
    item = json.loads(pack.read('assets/runeslegendary/items/night_blackout.json'))
    assert item['model']['model'] == 'runeslegendary:effect/night_blackout'
    previous_alpha = None
    for frame in range(25):
        png = pack.read(f'assets/runeslegendary/textures/effect/eye_{frame:02d}.png')
        offset, compressed = 8, b''
        while offset < len(png):
            size, = struct.unpack_from('>I', png, offset)
            kind, body = png[offset+4:offset+8], png[offset+8:offset+8+size]
            if kind == b'IHDR':
                width, height, depth, color, _, _, _ = struct.unpack('>2I5B', body)
                assert (width, height, depth, color) == (512, 256, 8, 6)
            if kind == b'IDAT': compressed += body
            offset += size + 12
        pixels = zlib.decompress(compressed)
        stride = width * 4 + 1
        assert all(pixels[y * stride] == 0 for y in range(height))
        rgba = b''.join(pixels[y*stride+1:(y+1)*stride] for y in range(height))
        assert all(rgba[i] == 0 for i in range(len(rgba)) if i % 4 != 3)
        alpha = rgba[3::4]
        if frame == 0: assert not any(alpha), 'The eye starts open'
        if frame == 24: assert all(a == 255 for a in alpha), 'The eye closes without gaps'
        if previous_alpha is not None:
            assert all(a >= b for a, b in zip(alpha, previous_alpha)), 'Eyelids must not flicker backwards'
        assert alpha[:width] == alpha[-width:], 'Upper and lower eyelids must match'
        if 0 < frame < 24: assert alpha[(height // 2) * width + width // 2] == 0
        previous_alpha = alpha
print('BLACKOUT_ASSETS_PASS')
