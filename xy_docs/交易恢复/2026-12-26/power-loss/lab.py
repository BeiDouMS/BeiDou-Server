"""Private helper. The launcher copies this file to a new scratch directory."""
from pathlib import Path
import contextlib
import hashlib
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import time

if not __debug__:
    raise RuntimeError("Verification requires enabled checks")
ROOT = Path(__file__).resolve().parent
assert ROOT.name.startswith('s9-trade-power-') and ROOT == Path.cwd().resolve()
config = json.loads((ROOT / 'local.json').read_text(encoding='utf-8'))
assert Path(config['work']).resolve() == ROOT and os.name == 'nt'
SRC = Path(config['src'])
MYSQL = Path(config['mysql'])
JAVAPATH = Path(config['jdk'])
DB = ROOT / 'lab'
TMP = ROOT / 'tmp'
CLS = ROOT / 'classes'
for directory in (TMP, CLS, ROOT / 'logs', ROOT / 'export', ROOT / 'results', DB):
    directory.mkdir(exist_ok=False)
for key in ('TEMP', 'TMP'):
    os.environ[key] = str(TMP)
for key in ('JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS', 'CLASSPATH',
            'MYSQL_HOME', 'MYSQL_PWD', 'MYSQL_TCP_PORT', 'MYSQL_UNIX_PORT'):
    os.environ.pop(key, None)
CREATE_NO_WINDOW = subprocess.CREATE_NO_WINDOW

def invoke(cmd,label,expected=(0,),timeout=60):
    f=ROOT/'logs'/f'{label}.log'
    with f.open('wb') as output:
        result=subprocess.run(list(map(str,cmd)),stdin=subprocess.DEVNULL,stdout=output,stderr=subprocess.STDOUT,creationflags=CREATE_NO_WINDOW,timeout=timeout)
    if result.returncode not in expected: raise RuntimeError(f'{label}: {result.returncode}, see {f.name}')


def digest(p):
    f=hashlib.sha256()
    with p.open('rb') as s:
        for b in iter(lambda:s.read(1024*1024),b''): f.update(b)
    return f.hexdigest()
def compile_current():
    deps=config['jars']
    fallback=ROOT/'support'
    source=Path(config['classes'])/'org/gms'
    assert source.is_dir() and not source.is_symlink() and not source.is_junction()
    for f in source.rglob('*.class'):
        assert not f.is_symlink() and f.resolve().is_relative_to(source.resolve())
        other=fallback/'org/gms'/f.relative_to(source)
        other.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(f,other)
    base=SRC/'main/java/org/gms'
    resources=SRC/'main/resources'
    inputs=(ROOT/'original.sha256').read_text(encoding='utf8').splitlines()
    sources=[s.split()[1].removeprefix('main/java/org/gms/') for s in inputs if s.endswith('.java')]
    sources.remove('server/Trade.java')
    assert all(re.fullmatch(r'[A-Za-z0-9_/]+\.java',q) for q in sources)
    allsrc=[base/q for q in sources]+[base/'server/Trade.java']
    allsrc += [resources/'db/migration'/(q+'.sql') for q in (ROOT/'setup.txt').read_text().splitlines()]
    allsrc += [resources/'org/gms/dao/mapper'/(q+'.xml') for q in ['PlayerTradeMapper','ItemStoreMapper']]
    hashes={p:digest(p) for p in allsrc}
    for source in allsrc:
        if source.is_relative_to(resources):
            pinned=CLS/source.relative_to(resources)
            pinned.parent.mkdir(parents=True,exist_ok=True)
            shutil.copyfile(source,pinned)
            assert digest(pinned)==hashes[source]

    (ROOT/'inputs.sha256').write_text(''.join(h+'  '+p.relative_to(SRC).as_posix()+'\n' for p,h in hashes.items()))
    (ROOT/'cp.rsp').write_text('-cp "'+';'.join([CLS.as_posix(),fallback.as_posix(),*deps])+'"')
    text=(base/'server/Trade.java').read_text(encoding='utf8')
    assert text.count('public static long getFee(long meso) {') == 1
    fee=text.split('public static long getFee(long meso) {',1)[1].split('\n    }')[0]
    assert 'return' in fee and 0<len(fee)<1300
    (ROOT/'Trade.java').write_text('package org.gms.server;\npublic class Trade { public static long getFee(long meso) {'+fee+'\n    }\n}\n',encoding='utf8')
    (ROOT/'javac.rsp').write_text('-cp "'+';'.join([fallback.as_posix(),*deps])+'"')
    common=[JAVAPATH/'javac.exe','-J-XX:ActiveProcessorCount=2','-J-XX:TieredStopAtLevel=1','-J-Djava.io.tmpdir='+str(TMP),'-encoding','UTF-8','-d',CLS,'@javac.rsp']
    invoke([*common,'-processorpath',next(p for p in deps if Path(p).name.lower().startswith('lombok-')),*[base/q for q in sources],'Pipe.java','Trade.java','Power.java'],'compile',timeout=240)
    invoke([*common,'-proc:none',ROOT/'ItemInformationProvider.java'],'templates',timeout=60)
    assert all(digest(s)==h for s,h in hashes.items())
def owned(data):
    assert data.resolve().is_relative_to(DB.resolve()) and data.parent==DB and not data.is_symlink() and not data.is_junction()
    assert DB.resolve().parent==ROOT and not DB.is_symlink() and not DB.is_junction()
def common(data):
    owned(data)
    return [MYSQL/'bin/mysqld.exe','--no-defaults','--no-monitor','--basedir='+str(MYSQL),'--datadir='+str(data),'--tmpdir='+str(TMP),
        '--secure-file-priv='+str(ROOT/'export'),'--skip-networking','--mysqlx=0','--skip-log-bin','--innodb-buffer-pool-size=48M',
        '--innodb-redo-log-capacity=64M','--performance-schema=OFF','--max-connections=10','--console','--log-error-verbosity=3',
        '--innodb-flush-log-at-trx-commit=1','--innodb-idle-flush-pct=0','--innodb-adaptive-flushing=OFF',
        '--innodb-max-dirty-pages-pct-lwm=0','--innodb-max-dirty-pages-pct=98','--innodb-buffer-pool-dump-at-shutdown=OFF',
        '--innodb-buffer-pool-load-at-startup=OFF','--innodb-purge-threads=1']
def java(data,name,kind,*args):
    owned(data)
    return [JAVAPATH/'java.exe','-Djava.io.tmpdir='+str(TMP),'-Dpower.datadir='+str(data),'-Dfile.encoding=UTF-8',
             '-Duser.language=en','-Duser.country=US','-XX:ActiveProcessorCount=2','-XX:TieredStopAtLevel=1','@cp.rsp','org.gms.server.'+kind,name,*args]
@contextlib.contextmanager
def mysql(data,tag,create=False):
    owned(data)
    if create:
        data.mkdir()
        invoke(common(data)+['--initialize-insecure'],'mysql-init-'+tag,timeout=240)
    assert (data/'auto.cnf').is_file()
    name='s9_power100_'+secrets.token_hex(10)
    command=common(data)+['--named-pipe','--socket='+name,'--pid-file='+str(TMP/('lab-'+tag+'.pid'))]
    logpath=ROOT/'logs'/('mysql-'+tag+'.log')
    with logpath.open('wb') as log:
        proc=subprocess.Popen(command,stdin=subprocess.DEVNULL,stdout=log,stderr=subprocess.STDOUT,creationflags=CREATE_NO_WINDOW)
    try:
        for _ in range(1500):
            if proc.poll()!=None: raise RuntimeError(tag+' isolated database startup failed')
            if b'ready for connections' in logpath.read_bytes(): break
            time.sleep(.1)
        else: raise RuntimeError('isolated DB startup timeout')
        invoke(java(data,name,'Pipe'),'probe-'+tag,timeout=90)
        print('OPEN',tag,flush=True)
        yield name
    finally:
        if proc.poll() is None:
            # Never target a global service or a PID. Shut down only via the verified pipe.
            invoke(java(data,name,'Pipe','shutdown'),'shutdown-'+tag,timeout=90)
            proc.wait(timeout=90)
        assert proc.returncode==0 and 'Shutdown complete' in logpath.read_text(encoding='utf8',errors='replace'), (tag,proc.returncode)
        print('CLOSED',tag,flush=True)
