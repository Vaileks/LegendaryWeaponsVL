"""Export Gungnir effects and the Night Blade blackout as a resource-pack overlay."""
import base64
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'dist/storm-pack/assets/runeslegendary'
for name in ('storm_ring', 'ice_crest', 'ice_shard'):
    source = json.loads((ROOT / 'storm-source' / (name + '.bbmodel')).read_text())
    width, height = (source['resolution'][k] for k in ('width', 'height'))
    elements = []
    # These java_block models use unrotated groups; cube rotations are exported below.
    def check_groups(nodes):
        for node in nodes:
            if isinstance(node, dict):
                assert not any(node.get('rotation', [])), 'Rotated group needs baking'
                check_groups(node.get('children', []))
    check_groups(source.get('outliner', []))
    for cube in source['elements']:
        if cube.get('export', True) is False:
            continue
        assert cube.get('type', 'cube') == 'cube'
        element = {k: cube[k] for k in ('from', 'to')}
        assert all(-16 <= v <= 32 for k in ('from', 'to') for v in element[k])
        faces = {}
        for side, face in cube['faces'].items():
            if face.get('texture') is None:
                continue
            assert face['texture'] == 0
            faces[side] = {'uv': [v * 16 / (width if i % 2 == 0 else height)
                                  for i, v in enumerate(face['uv'])], 'texture': '#0'}
            if face.get('rotation'):
                faces[side]['rotation'] = face['rotation']
        element['faces'] = faces
        rotation = cube.get('rotation', [0, 0, 0])
        axes = [i for i, value in enumerate(rotation) if value]
        assert len(axes) <= 1, 'Java models support one rotation axis per cube'
        if axes:
            axis = axes[0]
            assert rotation[axis] in (-45, -22.5, 22.5, 45)
            element['rotation'] = {'origin': cube['origin'], 'axis': 'xyz'[axis],
                                   'angle': rotation[axis], 'rescale': cube.get('rescale', False)}
        elements.append(element)
    texture = 'runeslegendary:effect/' + name
    model = {'textures': {'0': texture, 'particle': texture}, 'elements': elements,
             'gui_light': 'front'}
    for folder, body in [('models/effect', model),
                         ('items', {'model': {'type': 'minecraft:model', 'model': texture}})]:
        path = ASSETS / folder / (name + '.json')
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(body, separators=(',', ':')) + '\n')
    path = ASSETS / 'textures/effect' / (name + '.png')
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(base64.b64decode(source['textures'][0]['source'].split(',')[1]))
# One opaque texel scales without transparency or filtered edge gaps.
import struct
import zlib

def png_chunk(kind, data):
    return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))

black = (b'\x89PNG\r\n\x1a\n' + png_chunk(b'IHDR', struct.pack('>2I5B', 1, 1, 8, 6, 0, 0, 0))
         + png_chunk(b'IDAT', zlib.compress(b'\x00\x00\x00\x00\xff')) + png_chunk(b'IEND', b''))
(ASSETS / 'textures/effect/night_blackout.png').write_bytes(black)
(ASSETS / 'models/effect/night_blackout.json').write_text(json.dumps({
    'textures': {'0': 'runeslegendary:effect/night_blackout'},
    'elements': [{'from': [0, 0, 8], 'to': [16, 16, 8], 'faces': {
        side: {'uv': [0, 0, 16, 16], 'texture': '#0'} for side in ('north', 'south')}}]
}) + '\n')
(ASSETS / 'items/night_blackout.json').write_text(json.dumps({
    'model': {'type': 'minecraft:model', 'model': 'runeslegendary:effect/night_blackout'}
}) + '\n')
# Fonts merge providers across packs. A dedicated character leaves ordinary text intact.
font = ASSETS.parent / 'minecraft/font/default.json'
font.parent.mkdir(parents=True, exist_ok=True)
font.write_text(json.dumps({'providers': [{'type': 'bitmap',
    'file': 'runeslegendary:effect/night_blackout.png', 'height': 4096,
    'ascent': 2048, 'chars': ['\U000F0001']} ]}) + '\n')
# Camera overlays stretch to the viewport, so eyelids close at the same speed at any GUI scale.
import math
for frame in range(25):
    width, height = 512, 256
    rows = bytearray()
    for y in range(height):
        rows.append(0)
        for x in range(width):
            curve = math.sqrt(max(0, 1 - abs(2 * (x + .5) / width - 1) ** 4))
            half = (1 - frame / 24) * .5 * curve
            coverage = max(0, min(1, (abs((y + .5) / height - .5) - half) * height + .5))
            alpha = 0 if frame == 0 else 255 if frame == 24 else round(coverage * 255)
            rows.extend((0, 0, 0, alpha))
    image = (b'\x89PNG\r\n\x1a\n' + png_chunk(b'IHDR', struct.pack('>2I5B', width, height, 8, 6, 0, 0, 0))
             + png_chunk(b'IDAT', zlib.compress(rows)) + png_chunk(b'IEND', b''))
    (ASSETS / 'textures/effect' / f'eye_{frame:02d}.png').write_bytes(image)
output = ROOT / 'dist/Gungnir-Storm-RP.zip'
with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED) as archive:
    archive.writestr('README.txt',
        'Merge assets into the server resource pack.\n'
        'If assets/minecraft/font/default.json already exists, append the supplied provider\n'
        'to its providers array instead of replacing that file. Keep all existing providers.\n'
        'Reload the updated resource pack on clients; then restart the server plugin.\n')
    for path in sorted(ASSETS.parent.rglob('*')):
        if path.is_file():
            archive.write(path, path.relative_to(ASSETS.parents[1]))
print(output)
