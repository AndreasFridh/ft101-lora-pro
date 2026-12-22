"""Run from repository root with Python 3, Node and JDK 8+."""
from pathlib import Path
import subprocess,shutil,os,sys
root=Path(__file__).parents[3];app=root/'work/ft101-app'
node=os.environ.get('NODE_EXE') or shutil.which('node')
if not node:raise SystemExit('Node.js is required to run the JavaScript tests.')
def jdk(name):
 home=os.environ.get('JAVA_HOME')
 return Path(home)/'bin'/(name+('.exe' if os.name=='nt' else '')) if home else name
out=root/'work/android-build/test-classes';out.mkdir(parents=True,exist_ok=True)
jar=Path(os.environ.get('ANDROID_JAR',str(root/'work/android-build/platform/android-12/android.jar')))
sources=[app/'src/se/ft101/walktest'/f'{n}.java' for n in ['Protocol','PacketWindows','LocationPacket','RadioPacket','LocationExchange','RawRadio','AndreasTest','SfPacket','SfTest','TerrainClip']]
def run(a):subprocess.run(list(map(str,a)),cwd=root,check=True)
run([jdk('javac'),'-encoding','UTF-8','-cp',jar,'-d',out,*sources,*[p for p in app.glob('tests/*Test.java') if p.name not in ('ServiceLifecycleTest.java','SavedWalksTest.java')]])
for name in ['ProtocolTest','PacketWindowsTest','LocationPacketTest','RadioPacketTest','LocationExchangeTest','RawRadioTest','AndreasTestTest','SfTestTest','TerrainClipTest']:
 run([jdk('java'),'-cp',os.pathsep.join(map(str,[out,jar])),'se.ft101.walktest.'+name])
for name in ['ui-test','signal-test','offline-test','search-test','bundled-map-test']:run([node,app/'tests'/(name+'.js')])
for p in app.glob('assets/*.js'):run([node,'--check',p])
run([sys.executable,app/'tests/service_test.py'])

# Optional host copy of Android's org.json for testing full JSONL file scans.
if os.environ.get('FT101_JSON_JAR'):
 json_jar=Path(os.environ['FT101_JSON_JAR'])
 run([jdk('javac'),'-encoding','UTF-8','-cp',json_jar,'-d',out,*[app/'src/se/ft101/walktest'/f'{n}.java' for n in ('WalkHistory','SavedWalks')],app/'tests/SavedWalksTest.java'])
 run([jdk('java'),'-Xmx64m','-cp',os.pathsep.join(map(str,[out,json_jar])),'se.ft101.walktest.SavedWalksTest',app/'tests/signal-fixture.json'])
