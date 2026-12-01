"""Run native season-weapon scenarios on a disposable localhost Paper server."""
import os
from pathlib import Path
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SERVER = ROOT / 'build/season-server'
assert (SERVER / 'paper.jar').is_file(), 'Prepare the disposable server first'
assert 'server-ip=127.0.0.1' in (SERVER / 'server.properties').read_text()
JAVA = Path(os.environ['JAVA_HOME']) / 'bin'
classes = ROOT / 'build/season-tests'
shutil.rmtree(classes, ignore_errors=True)
classes.mkdir(parents=True)
# The test fixtures use Paper types; production gameplay compiles against Spigot.
api = Path.home()/'.m2/repository/io/papermc/paper/paper-api/1.21.11-R0.1-SNAPSHOT/paper-api-1.21.11-R0.1-SNAPSHOT.jar'
libs = list((SERVER/'libraries').rglob('*.jar'))
libs += [next(p for p in (Path.home()/'.m2/repository/org/jetbrains/annotations').rglob('*.jar') if '-sources' not in p.name and '-javadoc' not in p.name)]
cp = os.pathsep.join(map(str, [ROOT/'LegendaryWeaponsVL.jar', api, *libs]))
subprocess.run([str(JAVA/'javac'), '--release', '21', '-proc:none', '-cp', cp, '-d', str(classes),
                str(ROOT/'tests/SeasonWeaponsTest.java'), str(ROOT/'tests/SeasonTestBoot.java')], check=True)
plugins = SERVER/'plugins'
plugins.mkdir(exist_ok=True)
(plugins/'StandaloneSmoke.jar').unlink(missing_ok=True)
shutil.copy2(ROOT/'LegendaryWeaponsVL.jar', plugins/'LegendaryWeaponsVL.jar')
with zipfile.ZipFile(plugins/'LegendaryWeaponsVL.jar', 'a') as archive:
    for path in (classes/'dev').rglob('*.class'): archive.write(path, path.relative_to(classes))
with zipfile.ZipFile(plugins/'SeasonTest.jar', 'w') as archive:
    archive.writestr('plugin.yml', 'name: SeasonTest\nversion: 1\nmain: season.test.SeasonTestBoot\napi-version: 1.21\ndepend: [LegendaryWeaponsVL]\n')
    for path in (classes/'season').rglob('*.class'): archive.write(path, path.relative_to(classes))
with (SERVER/'console.log').open('w') as log:
    subprocess.run([str(JAVA/'java'), '-Xms256M', '-Xmx1G', '-Dterminal.jline=false', '-Dterminal.ansi=false',
                    '-jar', 'paper.jar', '--nogui'], cwd=SERVER, stdout=log, stderr=subprocess.STDOUT,
                    timeout=300, check=True)
text = (SERVER/'console.log').read_text(errors='replace')
print('\n'.join(line for line in text.splitlines() if 'STANDALONE_SEASON_' in line))
assert 'STANDALONE_SEASON_PASS' in text and 'STANDALONE_SEASON_FAIL' not in text
