package org.gms.server;
import org.gms.client.inventory.*;
import org.gms.dao.mapper.PlayerTradeMapper;
import org.gms.service.ItemContainerVersion;
import org.gms.util.Pair;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.util.*;

public final class TradeCrash {
    static final long[] BAL={9_876_543_210_123L,4_567_891_234_567L};
    static final long[] GIVE={3_000_000_123L,1_000_005L};
    static final long[] FEES={180_000_007L,18_000L};
    static final long EXPIRES=2_020_180_777_000L;
    static final short BOUND=0x208;
    static final String DB="trade_fault_fixture";
    static final long[] instance=new long[2];
    static boolean cash;
    static String kind(){return cash?"cash":"ordinary";}
    static int id(int i){return (cash?1101:1001)+i;}
    static int acc(int i){return id(i)+1000;}
    static int template(int i){return (cash?1003000:1002000)+i;}
    static int stack(int i){return (cash?5050000:2000000)+i;}
    static InventoryType page(){return cash?InventoryType.CASH:InventoryType.USE;}
    static short size(int i){return (short)((cash?7:11)+i);}
    static short offered(int i){return cash?size(i):(short)(3+i);}
    static long balance(int i){return BAL[i]-GIVE[i]+GIVE[1-i]-FEES[1-i];}
    static void must(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static Connection open()throws Exception{
        var c=Pipe.open(); c.setCatalog(DB);
        try(var st=c.createStatement()){st.execute("SET SESSION innodb_lock_wait_timeout=5");}
        return c;
    }
    static long val(Connection c,String sql)throws Exception{
        try(var st=c.createStatement();var r=st.executeQuery(sql)){
            must(r.next(),"missing scalar");return r.getLong(1);
        }
    }
    static void setup()throws Exception{
        try(var x=Pipe.open();var st=x.createStatement()){
            st.execute("CREATE DATABASE "+DB+" CHARACTER SET utf8mb4");
        }
        try(var c=open();var st=c.createStatement()){
            for(String step:Files.readAllLines(Path.of("setup.txt")))
                ScriptUtils.executeSqlScript(c,new ClassPathResource("db/migration/"+step+".sql"));
            st.execute("ALTER TABLE characters MODIFY COLUMN meso BIGINT NOT NULL DEFAULT 0");
            must(val(c,"SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=database()"
               +" AND engine='InnoDB' AND table_name IN ('characters','inventoryitems','inventoryequipment',"
               +"'bd_item_container_version','bd_equipment_instance','trade_log')")==6,"non InnoDB");
        }
    }
    static void seed()throws Exception{
        try(var c=open();var st=c.createStatement()){
            for(int i=0;i<2;i++){
                must(Trade.getFee(GIVE[i])==FEES[i],"fee mismatch");
                st.execute("INSERT INTO characters(id,accountid,name,meso) VALUES("+id(i)+","+acc(i)+",'test"+id(i)+"',"+BAL[i]+")");
                var eq=new Equip(template(i),(short)1,3);
                eq.setWatk((short)(26+i));eq.setOwner("test"+i);eq.setExpiration(EXPIRES+i);
                var item=new Item(stack(i),(short)1,size(i));
                item.setGiftFrom("fixture"+i);item.setExpiration(EXPIRES+10+i);item.setOwner("stack"+i);
                var keep=new Item(4000000+i,(short)1,(short)(21+i));
                List<Pair<Item,InventoryType>> items=List.of(new Pair<>(eq,InventoryType.EQUIP),
                    new Pair<>(item,page()),new Pair<>(keep,InventoryType.ETC));
                ItemFactory.INVENTORY.receive(eq,id(i));
                ItemFactory.INVENTORY.saveItems(items,id(i),c,new ItemContainerVersion(),null);
                instance[i]=eq.getEquipmentInstanceId();
            }
        }
        must(instance[0]!=instance[1],"seed instance collision");
    }
    record Bag(ItemContainerVersion version,List<Pair<Item,InventoryType>> items){}
    static Bag read(Connection c,int i)throws Exception{
        var version=new ItemContainerVersion();
        var items=ItemFactory.INVENTORY.loadItems(c,id(i),false,version);
        return new Bag(version,items);
    }
    static TradePersistence.Snapshot project(int i,Bag own,Bag peer){
        List<Pair<Item,InventoryType>> out=new ArrayList<>();
        for(var p:peer.items){
            var type=p.getRight();
            if(type==InventoryType.ETC)continue;
            var next=InventoryTransfer.copy(p.getLeft());
            if(type==page()){
                next.setQuantity(offered(1-i));
                if(!cash)next.setPosition((short)2);
            }
            if(cash)next.setFlag((short)(next.getFlag()|BOUND));
            ItemFactory.INVENTORY.receive(next,id(i));
            out.add(new Pair<>(next,type));
        }
        for(var p:own.items){
            if(p.getRight()==InventoryType.ETC)out.add(p);
            else if(p.getRight()==page()&&!cash){
                var rest=InventoryTransfer.copy(p.getLeft());
                rest.setQuantity((short)(size(i)-offered(i)));
                out.add(new Pair<>(rest,page()));
            }
        }
        return new TradePersistence.Snapshot(id(i),acc(i),balance(i),out,own.version,
            new PlayerTradeMapper.Entry(id(i),id(1-i),GIVE[i],Trade.getFee(GIVE[i]),kind()+"-fixture-"+i,100000000));
    }
    static int logs(Connection c)throws Exception{
        return (int)val(c,"SELECT count(*) FROM trade_log WHERE charid_from IN ("+id(0)+","+id(1)+")");
    }
    static void check(boolean committed,String stage)throws Exception{
        try(var c=open()){
            int receipts=logs(c);
            must(receipts==(committed?2:0),"receipt count");
            long total=0; int[] sums={0,0};
            for(int i=0;i<2;i++){
                var data=read(c,i);
                long wallet=val(c,"SELECT meso FROM characters WHERE id="+id(i));
                total+=wallet;
                must(wallet==(committed?balance(i):BAL[i]),"wallet");
                int src=committed?1-i:i;
                short flags=committed&&cash?BOUND:0;
                long rev=data.version.revision();
                must(rev==(committed?2:1),"revision");
                must(data.items.size()==(committed&&!cash?4:3),"item count");
                if(committed)must(val(c,"SELECT COUNT(*) FROM trade_log WHERE charid_from="+id(i)+" AND charid_to="+id(1-i)
                  +" AND meso="+GIVE[i]+" AND fee="+FEES[i]+" AND items='"+kind()+"-fixture-"+i+"'")==1,"receipt details");
                var seen=new HashSet<String>();
                int incoming=0,retained=0;
                for(var pair:data.items){
                    var type=pair.getRight();var item=pair.getLeft();
                    int slot=item.getPosition();
                    must(seen.add(type.name()+slot),"overlap");
                    if(type==InventoryType.EQUIP){
                        must(slot==1 && item.getEquipmentInstanceId()==instance[src] && item.getItemId()==template(src)
                          && item.getQuantity()==1 && ((Equip)item).getWatk()==26+src && item.getOwner().equals("test"+src)
                          && item.getExpiration()==EXPIRES+src && item.getFlag()==flags,"equipment");
                    }else if(type==page()){
                        boolean received=committed&&(cash||slot==2);
                        int from=received?1-i:i;
                        must(slot==(received&&!cash?2:1) && item.getItemId()==stack(from)
                          && item.getOwner().equals("stack"+from)&&item.getGiftFrom().equals("fixture"+from)
                          && item.getExpiration()==EXPIRES+10+from
                          && item.getQuantity()==(received?offered(from):size(from)-(committed?offered(from):0))
                          && item.getFlag()==flags,"stack");
                        sums[from]+=item.getQuantity();
                        if(received)incoming=item.getQuantity();else retained=item.getQuantity();
                    }else must(type==InventoryType.ETC&&slot==1&&item.getItemId()==4000000+i&&item.getQuantity()==21+i&&item.getFlag()==0,"other");
                }
                must(val(c,"SELECT COUNT(*) FROM bd_equipment_instance s JOIN inventoryitems i ON i.inventoryitemid=s.inventory_item_id "
                   +" JOIN inventoryequipment e ON i.inventoryitemid=e.inventoryitemid WHERE s.store_type=1 AND s.store_owner="+id(i)
                   +" AND i.characterid="+id(i)+" AND s.instance_id="+instance[src])==1,"physical owner");
                System.out.printf("VERIFY\t%s\t%s\t%s\t%d\t%d\t%s\t%d\t%d\t%d\t%d%n",kind(),stage,i==0?"A":"B",
                    wallet,rev,src==0?"A":"B",retained,incoming,flags,receipts);
            }
            must(sums[0]==size(0)&&sums[1]==size(1),"stack conservation");
            must(total==BAL[0]+BAL[1]-(committed?FEES[0]+FEES[1]:0),"meso conservation");
        }
    }
    static void pause(Connection c,String event)throws Exception{
        must(logs(c)==2,"not at expected boundary");
        Pipe.mark(c,event);
        long stop=System.nanoTime()+180_000_000_000L;
        while(!Files.isRegularFile(Path.of(event+".restart"))){
            if(System.nanoTime()>stop)throw new SQLException("restart timeout");
            Thread.sleep(60);
        }
        try{must(!c.isValid(2),"old connection survived");}catch(SQLException expected){}
    }
    static Connection atCommit(Connection original,boolean after){
        return (Connection)Proxy.newProxyInstance(TradeCrash.class.getClassLoader(),
            new Class<?>[]{Connection.class},(obj,m,args)->{
            if(!m.getName().equals("commit")){
                try{return m.invoke(original,args);}catch(InvocationTargetException err){throw err.getCause();}
            }
            if(after)original.commit();
            pause(original,kind()+(after?"-after":"-before"));
            if(!after)original.commit();
            throw new SQLNonTransientConnectionException("Simulated missing commit response","08006");
        });
    }
    static void test(boolean after)throws Exception{
        Bag a,b; TradePersistence.Snapshot left,right;
        String point=after?"after":"before";
        var c=open();
        try {
            a=read(c,0);b=read(c,1);
            left=project(0,a,b);right=project(1,b,a);
            var outcome=TradePersistence.save(atCommit(c,after),right,left,()->true);
            must(outcome==TradePersistence.Outcome.UNKNOWN,"ambiguous commit handling");
            must(a.version.revision()==1&&b.version.revision()==1,"early memory version publication");
        }finally{try{c.close();}catch(SQLException expected){}}
        check(after,point+"-read1");
        check(after,point+"-read2");
        if(after){
            try(var restart=open()){
                var replay=TradePersistence.save(restart,left,right,()->true);
                must(replay==TradePersistence.Outcome.FAILED,"replayed an old inventory revision");
            }
            check(true,"after-replay");
        }
        System.out.printf("PASS\t%s\t%s\tUNKNOWN\t%s\t%s%n",kind(),point,after?"committed":"rolled_back",after?"stale_rejected":"not_replayed");
    }
    public static void main(String[] args)throws Exception{
        Pipe.name=args[0];setup();
        for(boolean family:new boolean[]{false,true}){
            cash=family;
            seed();check(false,"initial");
            test(false);test(true);
        }
        System.out.println("PASS_ALL");
    }
}
