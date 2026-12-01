"""Build matching nine-slice tooltip sprites for the weapon resource pack."""
from pathlib import Path
import json
import struct
import zlib
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PALETTES = {
    'nature': ('0b170f', '69bd78'), 'judgement': ('1b1508', 'ecc246'),
    'railgun': ('1a110d', 'e58e4b'), 'gauntlet': ('0e161c', '79b5c9'),
    'lucky': ('17101e', 'c69be9'), 'flame': ('1c1007', 'ff9e32'),
    'shield': ('171310', 'a18b76'), 'dragon': ('160b21', 'b66af2'),
    'reaper': ('100c18', '9473bc'), 'artemis': ('101a16', 'dfd397'),
    'television': ('1c0a19', 'f044c0'), 'glitch': ('130a21', 'a55eef'),
    'midas': ('1c1606', 'ffd34e'), 'emerald': ('0d1b08', '83e54a'),
    'excalibur': ('1b170c', 'f0d68c'), 'night': ('08090d', '454c63'),
    'frost': ('071824', '69d3ff'),
}
SPRITES = ROOT / 'dist/tooltip-pack/assets/legendaryweaponsvl/textures/gui/sprites/tooltip'
SPRITES.mkdir(parents=True, exist_ok=True)

def png(path, pixels):
    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))
    body = b''.join(b'\0' + bytes(sum(row, ())) for row in pixels)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 16, 16, 8, 6, 0, 0, 0))
                     + chunk(b'IDAT', zlib.compress(body, 9)) + chunk(b'IEND', b''))

for name, (base, edge) in PALETTES.items():
    base, edge = (tuple(bytes.fromhex(v)) for v in (base, edge))
    background, frame = [], []
    for y in range(16):
        bgrow, frow = [], []
        for x in range(16):
            border = min(x, y, 15-x, 15-y)
            bgrow.append(tuple(max(0, c - y // 5) for c in base) + (246,))
            if (x, y) in [(0,0),(15,0),(0,15),(15,15)]:
                pixel = (0,0,0,0)
            elif border == 0:
                pixel = tuple(max(0, int(c * (1 - y / 48))) for c in edge) + (255,)
            elif border == 1:
                pixel = tuple(max(0, int(c * .22)) for c in edge) + (220,)
            else:
                pixel = (0,0,0,0)
            frow.append(pixel)
        background.append(bgrow); frame.append(frow)
    for suffix, image in [('background', background), ('frame', frame)]:
        path = SPRITES / (name + '_' + suffix + '.png')
        png(path, image)
        path.with_suffix('.png.mcmeta').write_text(json.dumps({'gui': {'scaling': {
            'type': 'nine_slice', 'width': 16, 'height': 16, 'border': 2, 'stretch_inner': True}}}) + '\n')
output = ROOT / 'dist/LegendaryWeaponsVL-Tooltips-RP.zip'
with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED) as archive:
    for path in sorted(SPRITES.rglob('*')):
        if path.is_file(): archive.write(path, path.relative_to(ROOT / 'dist/tooltip-pack'))
print(output)
