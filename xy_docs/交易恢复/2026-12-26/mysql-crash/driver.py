"""Run only against fresh scratch storage on Windows. No network or service management."""
from pathlib import Path
import argparse,ctypes,os,secrets,shutil,subprocess,sys,time
from ctypes import wintypes
from build import prepare,recheck,checked,HERE

parser=argparse.ArgumentParser()
parser.add_argument('--server',required=True,type=Path,help='S9 gms-server module')
parser.add_argument('--mysql',required=True,type=Path,help='MySQL 8.0 unpacked home directory')
parser.add_argument('--repository',required=True,type=Path,help='Maven dependency cache')
parser.add_argument('--classes',type=Path,help='Compiled S9 classes containing org/gms')
parser.add_argument('--scratch',type=Path,default=HERE)
args=parser.parse_args()
checked(os.name=='nt' and sys.version_info>=(3,12),'Windows and Python 3.12+ required')
mysql=args.mysql.resolve(strict=True)
image=(mysql/'bin/mysqld.exe').resolve(strict=True)
src=(args.server/'src').resolve(strict=True)
cache=args.repository.resolve(strict=True)
classes=(args.classes or args.server/'target/classes').resolve(strict=True)
jobs=args.scratch.resolve(strict=True)
checked(not jobs.is_junction() and not jobs.is_symlink(),'Invalid scratch directory')
nonce=secrets.token_hex(12)
pipe='s9_dbtest_'+nonce
root=jobs/('run-'+nonce)
root.mkdir(exist_ok=False)
print('Private lab',root.name,flush=True)
os.chdir(root)
data=root/'mysql-data'
temp=root/'tmp'
log=root/'logs'
pidfile=root/'test.pid'
for d in (data,temp,log):d.mkdir(exist_ok=False)
for k in ('TEMP','TMP'):os.environ[k]=str(temp)
for k in ('JAVA_TOOL_OPTIONS','JDK_JAVA_OPTIONS','_JAVA_OPTIONS','CLASSPATH','MYSQL_HOME','MYSQL_PWD'):
    os.environ.pop(k,None)
jdk=Path(shutil.which('javac.exe')).resolve().parent
def launch(command,label):
    args=list(map(str,command))
    if args[0] in ['javac','java']:args[0]=str(jdk/(args[0]+'.exe'))
    with (log/(label+'.log')).open('wb') as stream:
        return subprocess.Popen(args,stdout=stream,stderr=subprocess.STDOUT,
            stdin=subprocess.DEVNULL,creationflags=subprocess.CREATE_NO_WINDOW)
def invoke(command,label):
    p=launch(command,label)
    code=p.wait(timeout=240)
    checked(code==0,'Failed '+label+' '+str(code))
k=ctypes.WinDLL('kernel32',use_last_error=True)
k.GetProcessId.argtypes=[wintypes.HANDLE]
k.GetProcessId.restype=wintypes.DWORD
k.QueryFullProcessImageNameW.argtypes=[wintypes.HANDLE,wintypes.DWORD,wintypes.LPWSTR,ctypes.POINTER(wintypes.DWORD)]
k.QueryFullProcessImageNameW.restype=wintypes.BOOL
def own(p):
    checked(p.poll() is None,'Temporary MySQL exited unexpectedly')
    handle=wintypes.HANDLE(int(p._handle))
    ident=k.GetProcessId(handle)
    checked(ident>0 and ident==p.pid and int(pidfile.read_text().strip())==ident,'Not the launched process')
    size=wintypes.DWORD(32768)
    text=ctypes.create_unicode_buffer(size.value)
    checked(k.QueryFullProcessImageNameW(handle,0,text,ctypes.byref(size))!=0,'Cannot verify image')
    checked(Path(text.value).samefile(image),'Unexpected program')
    checked(root.resolve()==root and data.resolve()==root/'mysql-data' and not data.is_junction() and
        not data.is_symlink() and not pidfile.is_symlink(),'Scratch path changed')
    checked('--datadir='+str(data) in p.args and '--socket='+pipe in p.args and
        '--skip-networking' in p.args and '--mysqlx=0' in p.args and '--no-defaults' in p.args,'Launch arguments changed')
    return ident
base=[image,'--no-defaults','--basedir='+str(mysql),'--datadir='+str(data),'--tmpdir='+str(temp),
    '--secure-file-priv=NULL','--skip-networking','--mysqlx=0','--innodb-buffer-pool-size=48M',
    '--no-monitor','--performance-schema=OFF','--max-connections=12','--console','--innodb-flush-log-at-trx-commit=1',
    '--sync-binlog=1','--innodb-redo-log-capacity=32M']
common=['java','-Djava.io.tmpdir='+str(temp),'-Dfile.encoding=UTF-8','-Duser.language=en',
    '-Duser.country=US','-XX:ActiveProcessorCount=2','@cp.rsp']
def boot(index):
    checked(data.resolve()==root/'mysql-data','Directory changed')
    label='mysql-'+str(index)
    proc=launch([*base,'--log-bin=mysql-bin','--named-pipe','--socket='+pipe,
        '--pid-file='+str(pidfile)],label)
    for _ in range(1200):
        if proc.poll() is not None:raise RuntimeError('boot failed: '+label)
        if b'ready for connections' in (log/(label+'.log')).read_bytes():
            try: own(proc)
            except Exception:
                # Never kill a separate monitor child; close only through a separately verified scratch connection.
                import re
                ident=int(pidfile.read_text().strip())
                logged=int(re.search(r'starting as process (\d+)',(log/(label+'.log')).read_text())[1])
                if ident==logged:invoke([*common,'org.gms.server.Pipe',pipe,str(ident)],'monitor-check-close')
                raise
            print('Started private generation',index,flush=True)
            return proc
        time.sleep(.1)
    raise RuntimeError('timeout on '+label)
def shutdown(p):
    if p is not None and p.poll() is None:
        ident=own(p)
        invoke([*common,'org.gms.server.Pipe',pipe,str(ident)],'private-shutdown')
        checked(p.wait(timeout=60)==0,'MySQL shutdown failed')
def stop_and_recover(proc,event,generation,identity):
    trigger=root/(event+'.ready')
    lines=trigger.read_text().splitlines()
    checked(len(lines)==3 and lines[2]==event and lines[1] and lines[1]==identity,'Wrong SQL marker')
    checked(int(lines[0])==own(proc),'SQL and process PID mismatch')
    # Windows Popen.kill uses this child's existing process handle, never a PID lookup.
    proc.kill()
    rc=proc.wait(timeout=30)
    checked(rc!=0,'Expected abrupt shutdown')
    with (root/'isolation.tsv').open('a',encoding='utf8') as f:
        print(event,generation,'own_handle','pid_match','image_match','datadir_match','uuid_match',
            'named_pipe_only','flush=1','sync_binlog=1','exit='+str(rc),sep='\t',file=f)
    print('Stopped verified test instance at',event,flush=True)
    return boot(generation+1)

captured=prepare(src,classes,cache,invoke)
print('Compiled inputs',len(captured),flush=True)
invoke([*base,'--initialize-insecure'],'init')
worker=None
server=None
try:
    server=boot(0)
    worker=launch([*common,'org.gms.server.TradeCrash',pipe],'test')
    identity=None
    events=['ordinary-before','ordinary-after','cash-before','cash-after']
    for generation,event in enumerate(events):
        marker=root/(event+'.ready')
        for _ in range(2500):
            if marker.exists():break
            checked(worker.poll() is None,'Test ended before '+event)
            checked(server.poll() is None,'MySQL exited before '+event)
            time.sleep(.1)
        else:raise RuntimeError('No marker for '+event)
        if identity is None:identity=marker.read_text().splitlines()[1]
        server=stop_and_recover(server,event,generation,identity)
        (root/(event+'.restart')).touch(exist_ok=False)
    checked(worker.wait(timeout=180)==0,'Test verification failed')
    lines=(log/'test.log').read_text(encoding='utf8',errors='replace').splitlines()
    checked(lines.count('PASS_ALL')==1 and sum(l.startswith('PASS\t') for l in lines)==4,'Partial completion')
    rows=[s for s in lines if s.startswith('VERIFY\t')]
    checked(len(rows)==24,'Incomplete inventory checks')
    Path('observed.tsv').write_text('check\tmode\tposition\trole\tmeso\tversion\tequipment_source\tkept\treceived\tflags\treceipt_count\n'+'\n'.join(rows)+'\n',encoding='utf8')
    Path('verdict.tsv').write_text('check\tmode\tboundary\tapplication\tdatabase\tstale_snapshot\n'+'\n'.join(s for s in lines if s.startswith('PASS\t'))+'\n',encoding='utf8')
finally:
    shutdown(server)
recheck(src,captured)
print('PASS all four crashes, clean final shutdown and source verification',flush=True)
