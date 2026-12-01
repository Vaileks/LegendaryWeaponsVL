"""Run the existing weapon regression suites on the disposable Paper test server."""
import os
from pathlib import Path
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SERVER = ROOT/'build/season-server'
assert 'server-ip=127.0.0.1' in (SERVER/'server.properties').read_text()
JAVA = Path(os.environ['JAVA_HOME'])/'bin'
classes = ROOT/'build/regression-tests'
shutil.rmtree(classes, ignore_errors=True)
classes.mkdir(parents=True)
api = Path.home()/'.m2/repository/io/papermc/paper/paper-api/1.21.11-R0.1-SNAPSHOT/paper-api-1.21.11-R0.1-SNAPSHOT.jar'
libs = list((SERVER/'libraries').rglob('*.jar'))
libs += [next(p for p in (Path.home()/'.m2/repository/org/jetbrains/annotations').rglob('*.jar') if '-sources' not in p.name and '-javadoc' not in p.name)]
cp = os.pathsep.join(map(str, [ROOT/'LegendaryWeaponsVL.jar', api, *libs]))
sources = [p for p in (ROOT/'tests').glob('*.java') if p.name not in ('SeasonTestBoot.java','SeasonWeaponsTest.java')]
subprocess.run([str(JAVA/'javac'), '--release','21','-proc:none','-cp',cp,'-d',str(classes),*map(str,sources)],check=True)
plugins = SERVER/'plugins'
(plugins/'SeasonTest.jar').unlink(missing_ok=True)
shutil.copy2(ROOT/'LegendaryWeaponsVL.jar',plugins/'LegendaryWeaponsVL.jar')
with zipfile.ZipFile(plugins/'StandaloneSmoke.jar','w') as archive:
    archive.writestr('plugin.yml','name: StandaloneSmoke\nversion: 1\nmain: test.StandaloneSmoke\napi-version: 1.21\ndepend: [LegendaryWeaponsVL]\n')
    for p in classes.rglob('*.class'): archive.write(p,p.relative_to(classes))
with (SERVER/'regression.log').open('w') as log:
    subprocess.run([str(JAVA/'java'),'-Xms256M','-Xmx1G','-Dterminal.jline=false','-Dterminal.ansi=false','-jar','paper.jar','--nogui'],cwd=SERVER,stdout=log,stderr=subprocess.STDOUT,timeout=300,check=True)
text=(SERVER/'regression.log').read_text(errors='replace')
print('\n'.join(line for line in text.splitlines() if '_PASS' in line or '_FAIL' in line))
assert 'STANDALONE_PASS' in text and 'NATIVE_COMBAT_PASS' in text and '_FAIL' not in text
