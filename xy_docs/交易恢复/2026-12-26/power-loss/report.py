from lab import *
from verify import validate

def verify_inputs():
    for line in (ROOT/'inputs.sha256').read_text().splitlines():
        h,rel=line.split()
        if digest(SRC/rel)!=h:raise RuntimeError('Source changed '+rel)
        if rel.startswith('main/resources/'):
            assert digest(CLS/rel.removeprefix('main/resources/'))==h

def report(suffix):
    assert re.fullmatch('[a-z0-9_]{1,20}',suffix)
    verify_inputs()
    rows=[];details=[]
    for m in ('ordinary','cash'):
        for stage in ('before','after'):
            tag=m+'-'+stage+'-'+suffix
            o=json.loads((ROOT/'results'/(tag+'.json')).read_text())
            assert o['room']==m and o['stage']==stage
            for k in ('live','recovery'):
                txt=(ROOT/'logs'/('mysql-'+tag+'-'+k+'.log')).read_text(encoding='utf8',errors='replace')
                assert 'Shutdown complete' in txt and '[ERROR]' not in txt
                assert 'skip_networking=1 mysql=8.0.39 flush_per_commit=1' in (ROOT/'logs'/('probe-'+tag+'-'+k+'.log')).read_text()
            validate(o,txt.splitlines())
            c=o['cut'];v=o['verify'];first=o['results'][:2]
            o['recovery']=[l.split('[InnoDB] ')[-1] for l in txt.splitlines() if '[InnoDB] ' in l and any(mark in l for mark in ('scanned up to log sequence number','Starting crash recovery.','Rolling back trx with id','Rollback of trx with id','latest found checkpoint is at lsn'))]
            details.append(o)
            room='普通' if m=='ordinary' else '现金'
            when='提交前' if stage=='before' else '提交后'
            expected='未成交，0 行' if stage=='before' else '成交，2 行'
            rows.append(f"| {room} | {when} | {o['armed']['current']} | {c['current']} | {c['flushed']} | {o['replayed']} | {o['extra_lsn']} | {o['rows_to_undo']} | {expected} |")
            print(o['results'][2],o['replayed'],o['extra_lsn'])
    (ROOT/'evidence.json').write_text(json.dumps(details,ensure_ascii=False,indent=2),encoding='utf8')
    (ROOT/'summary.md').write_text('| 房间 | 截断点 | 交易前 LSN | 边界当前 LSN | 边界已刷 LSN | 恢复扫描末尾 LSN | 后续刷盘增量 | 撤销行 | 结果与双向流水 |\n| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |\n'+'\n'.join(rows)+'\n',encoding='utf8')
    print('VERIFIED',len(details),flush=True)
