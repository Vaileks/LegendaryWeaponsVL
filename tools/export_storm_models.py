"""Export the three Gungnir effects as a resource-pack overlay."""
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
output = ROOT / 'dist/Gungnir-Storm-RP.zip'
with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED) as archive:
    for path in sorted(ASSETS.rglob('*')):
        if path.is_file():
            archive.write(path, path.relative_to(ASSETS.parents[1]))
print(output)
