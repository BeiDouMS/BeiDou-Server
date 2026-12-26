import json
import re

def validate(o,log):
    # The image predates every money, inventory and receipt write.
    b,a,t=o['base'],o['armed'],o['before']
    x,d,v=o['cut'],o['observed'],o['verify']
    assert b['current']==b['flushed']==a['current']==a['flushed']<t['current']<=x['current']<=d['current']
    assert b['checkpoint']==a['checkpoint']==x['checkpoint']==v['checkpoint']==d['checkpoint']
    assert d['flushed']==v['flushed']==d['current']==v['current']
    assert v['dirty']>0
    assert o['filesStable']>50 and o['filesRedo']>0
    assert any('Starting crash recovery.' in l for l in log)
    scan=[int(m[1]) for l in log if (m:=re.search('scanned up to log sequence number ([0-9]+)',l))]
    ck=[int(m[1]) for l in log if (m:=re.search('latest found checkpoint is at lsn = ([0-9]+)',l))]
    assert scan and max(scan)==d['flushed'],scan
    assert ck and max(ck)==d['checkpoint'],ck
    undone=[int(m[1]) for l in log if (m:=re.search(r'Rolling back trx with id \d+, (\d+) rows to undo',l))]
    committed=o['stage']=='after'
    if not committed:
        assert undone and min(undone)>0 and any('Rollback of trx with id' in l and 'completed' in l for l in log)
    else:
        assert x['flushed']>t['current'] and not undone
    assert not any('[ERROR]' in l for l in log)
    signals=[l for l in o['results'] if l.startswith('PASS ')]
    assert len(signals)==2
    assert signals[0]=='PASS '+o['room']+' committed='+str(committed).lower()+' logs='+('2' if committed else '0')+' conservation=true'
    other='cash' if o['room']=='ordinary' else 'ordinary'
    assert signals[1]=='PASS '+other+' committed=false logs=0 conservation=true'
    o.update(replayed=max(scan),rows_to_undo=sum(undone),extra_lsn=d['flushed']-x['flushed'])

def offline(folder):
    if not __debug__:
        raise RuntimeError("Verification requires enabled checks")
    records = json.loads((folder/'evidence.json').read_text(encoding='utf8'))
    assert len(records) == 4
    initial = {}
    for record in records:
        validate(record, record['recovery'])
        key = (record['room'], record['stage'])
        assert key not in initial
        observed = [line for line in record['results'] if line.startswith('OBSERVE ')]
        assert len(observed) == 4
        roles = {}
        for line in observed:
            fields = line.split()
            row = dict(field.split('=', 1) for field in fields[2:])
            cid = int(row['cid'])
            assert cid not in roles and int(row['uid']) > 0
            roles[cid] = row
            assert fields[1] == ('cash' if cid > 1100 else 'ordinary')
        assert set(roles) == {1001, 1002, 1101, 1102}
        initial[key] = roles
    assert set(initial) == {(m, q) for m in ('cash', 'ordinary') for q in ('before', 'after')}
    for room, low in [('ordinary',1001), ('cash',1101)]:
        before = initial[(room,'before')]
        after = initial[(room,'after')]
        assert len({r['uid'] for r in before.values()}) == 4
        for cid in before:
            if cid not in (low, low+1):
                assert before[cid] == after[cid]
                continue
            i = cid-low
            old, new = before[cid], after[cid]
            assert int(old['equipOwner']) == cid and int(new['equipOwner']) == low+1-i
            assert new['uid'] == before[low+1-i]['uid']
            assert old['bound'] == 'false' and new['bound'] == str(room == 'cash').lower()
            assert int(old['stackQuantity']) == 7+i and int(new['stackQuantity']) == 8-i
            assert int(old['rev']) == 1 and int(new['rev']) == 2
            assert int(old['balance']) == (9876543210123, 4567891234567)[i]
            assert int(new['balance']) == (9873544192005, 4570710234678)[i]
    print('Verified four recorded storage images. No database started.')
