from lab import *
import queue,threading,time
from report import validate, verify_inputs, report
def replicate(source,dest,what):
    owned(source)
    owned(dest)
    assert source!=dest and source.is_dir()
    if what!='redo':
        dest.mkdir()
    else:
        assert dest.is_dir() and not (dest/'#innodb_redo').exists()
    manifest={}
    for f in source.rglob('*'):
        assert not f.is_symlink() and not f.is_junction()
        rel=f.relative_to(source)
        if rel.parts[0] in ('#innodb_temp','ibtmp1'):continue
        if rel.parts[0].startswith('#sql') or rel.parts[0].endswith('.pid'):continue
        if what!='all' and (rel.parts[0]=='#innodb_redo')!=(what=='redo'):continue
        target=dest/rel
        if f.is_dir():
            target.mkdir(exist_ok=True)
        else:
            assert not target.exists()
            with f.open('rb') as src,target.open('xb') as dst:
                shutil.copyfileobj(src,dst,1024*1024)
                dst.flush()
                os.fsync(dst.fileno())
            if rel.suffix not in ['.pem','.key']:
                manifest[rel.as_posix()]=digest(target)
    return manifest
def lsn(line):
    vals={k:int(v) for k,v in re.findall(r'([a-z]+)=(\d+)',line)}
    assert vals['current'] >= vals['written'] >= vals['flushed'] >= vals['checkpoint'] > 0,line
    return vals
def power(mode,stage,tag):
    src=DB/(tag+'-source'); saved=DB/(tag+'-restored')
    replicate(seed,src,'all')
    meta={'room':mode,'stage':stage}
    with mysql(src,tag+'-live') as pipe:
        child=subprocess.Popen(java(src,pipe,'Power','trade',mode,stage),
          stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,encoding='utf8',
          errors='replace',creationflags=CREATE_NO_WINDOW)
        events=queue.Queue()
        def drain():
            with (ROOT/'logs'/(tag+'-source.log')).open('w',encoding='utf8') as out:
                for line in child.stdout:
                    out.write(line)
                    out.flush()
                    if line.startswith(('LSN ','WAIT ')):events.put(line.strip())
            events.put('END')
        watcher=threading.Thread(target=drain,daemon=True)
        watcher.start()
        def wait_at(label):
            while True:
                line=events.get(timeout=180)
                assert line!='END',tag
                if line=='WAIT '+label:break
                assert line.startswith('LSN '),line
                meta[line.split()[1]]=lsn(line)
                print(tag,line,flush=True)
        def release():child.stdin.write('R');child.stdin.flush()
        try:
            wait_at('base')
            stable=replicate(src,saved,'base')
            release()
            wait_at('cut')
            def sample():
                child.stdin.write('Q');child.stdin.flush()
                line=events.get(timeout=40)
                assert line.startswith('LSN sample '),line
                return lsn(line)
            # Neither flush nor stop the server. Capture only an unchanged durable interval.
            begin=time.monotonic()
            folder=src/'#innodb_redo'
            assert folder.is_dir() and not folder.is_symlink() and not folder.is_junction()
            loops=0
            while True:
                loops+=1
                assert time.monotonic()-begin<60
                observed=sample()
                if observed['flushed']!=observed['current']:
                    time.sleep(.05)
                    continue
                frozen={p.name:p.read_bytes() for p in folder.iterdir() if p.is_file() and not p.is_symlink()}
                end=sample()
                if end['current']==end['flushed']==observed['flushed'] and observed['checkpoint']==end['checkpoint']:
                    break
            meta['observed']=observed;meta['verify']=end;meta['capture_ms']=int(1000*(time.monotonic()-begin))
            meta['attempts']=loops
            print(tag,'DURABLE',observed,meta['capture_ms'],'ms',flush=True)
            redo={}
            image=saved/'#innodb_redo'
            image.mkdir()
            for n,buf in frozen.items():
                target=image/n
                with target.open('xb') as f:
                    f.write(buf);f.flush();os.fsync(f.fileno())
                redo[target.relative_to(saved).as_posix()]=hashlib.sha256(buf).hexdigest()
            assert meta['verify']['checkpoint']==meta['armed']['checkpoint']==meta['base']['checkpoint'],meta
            assert meta['armed']['current']==meta['base']['current']==meta['base']['flushed'],meta
            assert meta['before']['current']>meta['armed']['current'],meta
            assert meta['verify']['dirty']>0
            assert meta['cut']['current']>=meta['before']['current']
            if stage=='after':assert meta['cut']['flushed']>meta['before']['current']
            meta['filesStable']=len(stable);meta['filesRedo']=len(redo)
            assert all(digest(saved/k)==v for k,v in stable.items())
            assert all(digest(saved/k)==v for k,v in redo.items())
            (ROOT/'results'/(tag+'.sha256')).write_text(''.join(v+'  '+k+'\n' for k,v in {**stable,**redo}.items()))
            # An isolated clone is already on independent files. Only now let the source finish.
            release()
            child.wait(timeout=35);watcher.join(5)
            assert child.returncode==0
        finally:
            if child.poll() is None:
                child.terminate();child.wait(timeout=40)
            (ROOT/'logs'/(tag+'-lsn.json')).write_text(json.dumps(meta,indent=2))
    assert all(digest(saved/k)==v for k,v in {**stable,**redo}.items())
    with mysql(saved,tag+'-recovery') as pipe:
        invoke(java(saved,pipe,'Power','check',mode,stage),'check-'+tag,timeout=180)
        logs=(ROOT/'logs'/('check-'+tag+'.log')).read_text(encoding='utf8',errors='replace').splitlines()
        results=[line for line in logs if line.startswith(('OBSERVE ','PASS '))]
        assert len(results)==6 and sum(l.startswith('PASS ') for l in results)==2
        meta['results']=results
        print(tag,results[2],flush=True)
    engine=(ROOT/'logs'/('mysql-'+tag+'-recovery.log')).read_text(encoding='utf8',errors='replace').splitlines()
    recovery=[line for line in engine if ('LSN' in line or 'checkpoint' in line.lower() or 'recover' in line.lower() or 'rolling back' in line.lower())]
    validate(meta,engine)
    assert not any('[ERROR]' in line for line in engine)
    verify_inputs()
    meta['recovery']=recovery
    (ROOT/'results'/(tag+'.json')).write_text(json.dumps(meta,indent=2))
    print('PASS_IMAGE',tag,flush=True)
if __name__=='__main__':
    suffix='sample'
    compile_current()
    seed=DB/('seed-'+suffix)
    with mysql(seed,'seed-'+suffix,True) as p:
        invoke(java(seed,p,'Power','seed','ordinary','all'),'seed-'+suffix,timeout=240)
    verify_inputs()
    for mode in ('ordinary','cash'):
        for stage in ('before','after'):
            power(mode,stage,mode+'-'+stage+'-'+suffix)
    report(suffix)
