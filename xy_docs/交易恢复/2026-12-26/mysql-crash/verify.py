"""Check run summaries and retain only synthetic observations and hashes."""
import argparse
from pathlib import Path
from build import checked,digest
import csv,re
parser=argparse.ArgumentParser()
parser.add_argument("run_dir",type=Path)
parser.add_argument("--output",type=Path)
args=parser.parse_args()
folder=args.run_dir.resolve(strict=True)
def data(file):return (folder/file).read_text(encoding='utf8').splitlines()
def table(file):return list(csv.DictReader(data(file),delimiter='\t'))
def evidence(s):
    checked(':' not in s and '\\' not in s and '@' not in s and ' ' not in s,'Unsafe generated evidence')
    return s
modes=['ordinary','cash']
rows=table('observed.tsv')
checked(len(rows)==24,'Missing observations')
for family in modes:
    cash=family=='cash'
    for stage in ['initial','before-read1','before-read2','after-read1','after-read2','after-replay']:
        committed=stage.startswith('after-')
        for role in 'AB':
            i='AB'.index(role)
            result=[row for row in rows if row['mode']==family and row['position']==stage and row['role']==role]
            checked(len(result)==1,'Duplicated or missing result')
            original=(9876543210123,4567891234567)
            give=(3000000123,1000005)
            fee=(give[0]*60//1000,give[1]*18//1000)
            wallet=original[i]+(give[1-i]-give[i]-fee[1-i] if committed else 0)
            before=(7 if cash else 11)+i
            kept=(0 if cash else 8) if committed else before
            received=((8 if cash else 4)-i) if committed else 0
            owner='AB'[1-i if committed else i]
            flags=520 if cash and committed else 0
            want=['VERIFY',family,stage,role,str(wallet),str(1+int(committed)),owner,str(kept),
                str(received),str(flags),str(2*int(committed))]
            checked(list(result[0].values())==want,'Unexpected observation: '+stage)
outcomes=table('verdict.tsv')
checked(len(outcomes)==4,'Missing case')
for num,case in enumerate(outcomes):
    after=(num%2)==1
    checked(list(case.values())==['PASS',modes[num//2],'after' if after else 'before','UNKNOWN',
         'committed' if after else 'rolled_back','stale_rejected' if after else 'not_replayed'],'Boundary mismatch')
guards=data('isolation.tsv')
checked(len(guards)==4,'Process evidence incomplete')
facts=['event\tgeneration\tpid_and_image\tdirectory_and_uuid\thandle_exit\tmysql\tport\trecovery_begin\trecovery_end']
for num,event in enumerate(['ordinary-before','ordinary-after','cash-before','cash-after']):
    checked(guards[num].split('\t')==[event,str(num),'own_handle','pid_match','image_match','datadir_match',
       'uuid_match','named_pipe_only','flush=1','sync_binlog=1','exit=1'],'Guard mismatch')
    trace='\n'.join(data('logs/mysql-'+str(num+1)+'.log'))
    version=re.search("Version: '(8[.]0[.][0-9]+)'",trace)
    checked(version and 'port: 0 ' in trace and 'Starting XA crash recovery' in trace
         and 'XA crash recovery finished' in trace,'Missing crash recovery marker')
    facts.append(evidence('\t'.join([event,str(num+1),'match','match','1',version[1],'0','MY-010229','MY-010232'])))
checked('Shutdown complete' in '\n'.join(data('logs/mysql-4.log')),'No clean final shutdown')
log=(folder/'logs/test.log').read_text(encoding='utf8',errors='ignore')
checked(log.count('Stale or unverified item container snapshot')>=2 and 'PASS_ALL' in log,'Replay check failed')
if args.output:
    target=args.output
    target.mkdir(parents=True,exist_ok=False)
    for f in ['observed.tsv','verdict.tsv','isolation.tsv']:
        clean=[evidence(line) for line in data(f)]
        (target/f).write_text('\n'.join(clean)+'\n',encoding='utf8')
    (target/'recoveries.tsv').write_text('\n'.join(facts)+'\n',encoding='utf8')
    revision=data('revision.txt')
    checked(len(revision)==1 and re.fullmatch(r'HEAD=[a-f0-9]{40}',revision[0]),'Invalid revision')
    (target/'revision.txt').write_text(revision[0]+'\n')
    hashes=data('source.sha256')
    checked(len(hashes)>30 and all(re.fullmatch(r'[a-f0-9]{64}  main/(java|resources)/[\w/.-]+',row) for row in hashes),'Invalid manifest')
    (target/'source.sha256').write_text('\n'.join(hashes)+'\n')
print('PASS four database crashes, two stale replays rejected, 24 independent row checks, clean shutdown')
