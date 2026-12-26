"""Compile S9's persistence code from a checkout without executing the service."""
from pathlib import Path
from shutil import copyfile,copytree
import hashlib,os,re,subprocess

HERE=Path(__file__).resolve().parent
def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()
def checked(ok,reason):
    if not ok:raise RuntimeError(reason)
def prepare(src,classes,cache,invoke):
    out=Path("compiled")
    out.mkdir()
    inp=Path("input")
    inp.mkdir()
    checked((classes/'org/gms/client/Character$TradeStorage.class').is_file(),"Compiled S9 Character.TradeStorage is required")
    copytree(classes/'org/gms',Path('fallback/org/gms'),
        ignore=lambda root,files:[n for n in files if not (Path(root)/n).is_dir() and not n.endswith('.class')])
    java=src/'main/java/org/gms'
    res=src/'main/resources'
    setup=src/'test/java/org/gms/service/CharacterSaveScratchMysqlTest.java'
    text=setup.read_text(encoding='utf8').split('public static void setup(')[1].split('private static void verifySnapshots')[0]
    steps=list(dict.fromkeys(re.findall(r'"(V1[.\d]+__[\w]+)"',text)+[
        'V1.12.111__item_container_version','V1.11.37__create_trade_log',
        'V1.12.109__equipment_instance','V1.12.110__equipment_listing']))
    Path("setup.txt").write_text('\n'.join(steps)+'\n')
    sources=[]
    def capture(origin,dest):
        dest.parent.mkdir(exist_ok=True,parents=True)
        copyfile(origin,dest)
        checked(digest(dest)==digest(origin),"Source changed while capturing")
        sources.append((digest(dest),origin.relative_to(src).as_posix()))
    for s in steps:
        part=Path('db/migration')/(s+'.sql')
        capture(res/part,out/part)
    for mapper in ['ItemStoreMapper','PlayerTradeMapper','persistence/StorageDataMapper']:
        part=Path('org/gms/dao/mapper')/(mapper+'.xml')
        capture(res/part,out/part)
    files=['server/TradePersistence','dao/mapper/PlayerTradeMapper','dao/mapper/ItemStoreMapper',
        'dao/BorrowedMapper','dao/entity/ItemStoreRow','service/ItemContainerVersion',
        'service/ItemStoreService','client/inventory/ItemFactory','client/inventory/Item',
        'client/inventory/Equip','client/inventory/InventoryType','client/inventory/InventoryTransfer',
        'util/Pair','server/Storage','service/persistence/StorageDataService',
        'service/persistence/MapperService','dao/mapper/persistence/StorageDataMapper']
    compile_inputs=[]
    for file in files:
        p=java/(file+'.java')
        capture(p,inp/p.name)
        compile_inputs.append(inp/p.name)
    p=java/'server/Trade.java'
    capture(p,Path('reference')/p.name)
    fee=Path('reference/Trade.java').read_text(encoding='utf8').split('public static long getFee(long meso) {',1)[1].split('\n    }')[0]
    (inp/'Trade.java').write_text('package org.gms.server;\npublic class Trade { public static long getFee(long meso) {'+fee+'\n    }\n}\n',encoding='utf8')
    compile_inputs.append(inp/'Trade.java')
    (inp/'ItemInformationProvider.java').write_text(
        'package org.gms.server;\npublic class ItemInformationProvider {'
        ' public static ItemInformationProvider getInstance(){return new ItemInformationProvider();}'
        ' public boolean isAccountRestricted(int id){return false;}'
        ' public int getEquipLevel(int id, boolean max){return 1;} }\n')
    Path('source.sha256').write_text(''.join(f'{sha}  {path}\n' for sha,path in sources))
    def git(*args):
        return subprocess.check_output(['git','-C',str(src),*args],text=True).strip()
    rev=git('rev-parse','HEAD')
    Path('revision.txt').write_text('HEAD='+rev+'\n')
    deps=[]
    for line in (HERE/'deps.txt').read_text().splitlines():
        path=(cache/line.strip()).resolve()
        checked(path.is_file() and path.suffix=='.jar' and path.is_relative_to(cache),'Missing Maven dependency '+line)
        deps.append(path.as_posix())
    lombok=next(p for p in deps if '/lombok/1.' in p)
    Path('cp.rsp').write_text('-cp "'+';'.join(['compiled','fallback',*deps])+'"',encoding='utf8')
    opts=['javac','-J-Djava.io.tmpdir='+str(Path('tmp').resolve()),'-encoding','UTF-8',
        '-processorpath',lombok,'-d','compiled','@cp.rsp']
    invoke([*opts,*compile_inputs,HERE/'Pipe.java',HERE/'TradeCrash.java'],'compile')
    invoke([*opts,inp/'ItemInformationProvider.java'],'template')
    return sources
def recheck(src,sources):
    for sha,file in sources:
        checked(sha==digest(src/file),"Checkout changed during test: "+file)
