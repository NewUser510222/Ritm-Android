"""Проверяет комплектность проекта без Android SDK. Не заменяет сборку."""
from pathlib import Path
import xml.etree.ElementTree as ET
import zipfile
import subprocess
p = Path(__file__).resolve().parents[1]
checks = []
def check(name, condition):
    checks.append((name, bool(condition)))
    print(('PASS ' if condition else 'FAIL ') + name)
for name in ['gradlew', 'gradlew.bat', 'gradle/wrapper/gradle-wrapper.jar', 'settings.gradle.kts', 'app/build.gradle.kts']:
    check('Файл ' + name, (p/name).is_file())
with zipfile.ZipFile(p/'gradle/wrapper/gradle-wrapper.jar') as z:
    check('Класс запуска Gradle', 'org/gradle/wrapper/GradleWrapperMain.class' in z.namelist())
n = '{http://schemas.android.com/apk/res/android}'
m = ET.parse(p/'app/src/main/AndroidManifest.xml').getroot()
perms = {x.get(n+'name') for x in m.findall('uses-permission')}
check('Нет сетевого разрешения', 'android.permission.INTERNET' not in perms)
check('Автоматическое резервирование отключено', m.find('application').get(n+'allowBackup') == 'false')
for x in m.iter():
    if x.tag in ['application', 'activity', 'receiver']:
        cls = x.get(n+'name', '').lstrip('.')
        check('Компонент ' + cls, any(('class '+cls) in f.read_text() for f in (p/'app/src/main/java').rglob('*.kt')))
for f in (p/'app/src').rglob('*.xml'): ET.parse(f)
check('XML читается', True)
if (p / '.git').exists():
    tracked = subprocess.check_output(['git', 'ls-files', '--', 'local.properties'], cwd=p)
    check('Git не отслеживает local.properties', not tracked)
else:
    check('В архиве нет local.properties', not (p / 'local.properties').exists())
check('Нет TODO и заглушек', all('TODO(' not in f.read_text() and 'NotImplementedError' not in f.read_text() for f in (p/'app/src').rglob('*.kt')))
print(f'{sum(v for _,v in checks)}/{len(checks)} проверок комплектности пройдено')
raise SystemExit(0 if all(v for _,v in checks) else 1)
