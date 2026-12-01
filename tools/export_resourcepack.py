"""Build one resource-pack overlay containing storm effects and weapon tooltip styles."""
from pathlib import Path
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
for script in ('export_storm_models.py', 'export_tooltip_styles.py'):
    subprocess.run([sys.executable, str(ROOT/'tools'/script)], check=True)
output = ROOT/'dist/LegendaryWeaponsVL-RP.zip'
with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED) as archive:
    seen = set()
    for name in ('Gungnir-Storm-RP.zip', 'LegendaryWeaponsVL-Tooltips-RP.zip'):
        with zipfile.ZipFile(ROOT/'dist'/name) as source:
            for member in source.namelist():
                assert member not in seen, 'Duplicate asset: ' + member
                seen.add(member)
                archive.writestr(member, source.read(member))
print(output)
