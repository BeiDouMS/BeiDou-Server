package org.gms.server;
import org.gms.client.inventory.*;
import org.gms.dao.mapper.PlayerTradeMapper;
import org.gms.service.ItemContainerVersion;
import org.gms.util.Pair;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import java.lang.reflect.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public final class Power {
    static final long[] BAL={9_876_543_210_123L,4_567_891_234_567L}, GIVE={3_000_000_123L,1_000_005L};
    static final short BOUND=0x208; static String name, db, mode;
    static final long expires=2_020_180_777_000L;
    static long post(int i){return BAL[i]-GIVE[i]+GIVE[1-i]-Trade.getFee(GIVE[1-i]);}
    static int offset; static int id(int i){return 1001+offset+i;}
    static int account(int i){return 2001+offset+i;}
    static void require(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static Connection open()throws Exception{
        var c=Pipe.open(name); c.setCatalog(db);
        try(var st=c.createStatement()){st.execute("SET SESSION innodb_lock_wait_timeout=5");}
        return c;
    }
    static long query(Connection c,String sql)throws Exception{
        try(var st=c.createStatement(); var r=st.executeQuery(sql)){require(r.next(),"missing row");return r.getLong(1);}
    }
    static void schema() throws Exception {
        try(var x=Pipe.open(name); var starter=x.createStatement()){ starter.execute("CREATE DATABASE "+db+" CHARACTER SET utf8mb4"); }
        try(var c=open(); var st=c.createStatement()){
            for(var step:Files.readAllLines(Path.of("setup.txt"))){
                ScriptUtils.executeSqlScript(c,new ClassPathResource("db/migration/"+step+".sql"));
            }
            st.execute("ALTER TABLE characters MODIFY COLUMN meso BIGINT NOT NULL DEFAULT 0");
            st.execute("CREATE TABLE oracle_ids(cid INT PRIMARY KEY,instance BIGINT UNIQUE NOT NULL) ENGINE=InnoDB");
            require(query(c,"select count(*) from information_schema.tables where table_schema=database() and table_name in ('characters','inventoryitems','inventoryequipment','trade_log') and engine='InnoDB'")==4,"engine");
        }
    }
    static void seed(Connection c)throws Exception{
        try(var st=c.createStatement()){
            for(int i=0;i<2;i++){
                st.execute("INSERT INTO characters(id,accountid,name,meso) VALUES ("+id(i)+","+account(i)+",'unit"+id(i)+"',"+BAL[i]+")");
                var eq=new Equip(eqId(i),(short)1,3);
                eq.setWatk((short)(26+i)); eq.setOwner("mark"+i); eq.setExpiration(expires+i);
                var it=new Item(stackId(i),(short)1,(short)(7+i));
                it.setGiftFrom("gift"+i); it.setExpiration(expires+10+i); it.setOwner("cash"+i);
                var keep=new Item(4000000+i,(short)1,(short)(21+i));keep.setOwner("untouched");
                List<Pair<Item,InventoryType>> items=List.of(new Pair<>(eq,InventoryType.EQUIP),new Pair<>(it,stack()),new Pair<>(keep,InventoryType.ETC));
                ItemFactory.INVENTORY.receive(eq,id(i));
                ItemFactory.INVENTORY.saveItems(items,id(i),c,new ItemContainerVersion(),null);
                st.execute("INSERT INTO oracle_ids(cid,instance) VALUES ("+id(i)+","+eq.getEquipmentInstanceId()+")");
            }
        }
    }
    record Holding(ItemContainerVersion version,List<Pair<Item,InventoryType>> items){}
    static Holding load(Connection c,int i)throws Exception{
        var version=new ItemContainerVersion();
        var list=ItemFactory.INVENTORY.loadItems(c,id(i),false,version);
        require(list.size()==3,"item count "+list.size());return new Holding(version,list);
    }
    static TradePersistence.Snapshot snap(int i,Holding own,Holding peer){
        List<Pair<Item,InventoryType>> out=new ArrayList<>();
        for(var p:peer.items){
            if(p.getRight()==InventoryType.ETC)continue;
            var moved=InventoryTransfer.copy(p.getLeft());moved.setFlag((short)(moved.getFlag()|flags(true)));
            ItemFactory.INVENTORY.receive(moved,id(i));out.add(new Pair<>(moved,p.getRight()));
        }
        for(var p:own.items) if(p.getRight()==InventoryType.ETC)out.add(p);
        return new TradePersistence.Snapshot(id(i),account(i),post(i),out,own.version,
            new PlayerTradeMapper.Entry(id(i),id(1-i),GIVE[i],Trade.getFee(GIVE[i]),""+mode+"-"+i,100000000));
    }
    static void check(boolean committed,boolean stale)throws Exception{
        try(var c=open()){
            long logs=query(c,"SELECT count(*) FROM trade_log WHERE charid_from in ("+id(0)+","+id(1)+")");require(logs==(committed?2:0),"log rows "+logs);
            long total=0;
            for(int i=0;i<2;i++){
                int src=committed?1-i:i;
                var h=load(c,i);
                long b=query(c,"SELECT meso FROM characters WHERE id="+id(i));
                total+=b;
                require(b==(committed?post(i):BAL[i]),"balance "+b);
                if(committed)require(query(c,"SELECT count(*) FROM trade_log WHERE charid_from="+id(i)+" and charid_to="+id(1-i)+" and meso="+GIVE[i]+" and fee="+Trade.getFee(GIVE[i]))==1,"receipt direction");
                long version=h.version.revision();
                require(version==(committed || stale&&i==1 ?2:1),"version "+version);
                var types=new HashSet<InventoryType>();long inst=0;
                for(var p:h.items){
                    var item=p.getLeft();require(types.add(p.getRight()),"duplicate inventory");
                    require(item.getPosition()==1,"slot");
                    if(p.getRight()==InventoryType.ETC){
                        require(item.getItemId()==4000000+i && item.getQuantity()==21+i && item.getFlag()==0&&item.getOwner().equals("untouched"),"unrelated");continue;
                    }
                    require(item.getFlag()==flags(committed),"binding");
                    if(p.getRight()==InventoryType.EQUIP){
                        inst=item.getEquipmentInstanceId();
                        require(inst==query(c,"SELECT instance FROM oracle_ids WHERE cid="+id(src)),"instance ownership");
                        require(item.getItemId()==eqId(src) && ((Equip)item).getWatk()==26+src && item.getQuantity()==1 && item.getOwner().equals("mark"+src)&&item.getExpiration()==expires+src,"equipment");
                    }else require(p.getRight()==stack() && item.getItemId()==stackId(src) &&item.getQuantity()==7+src &&item.getOwner().equals("cash"+src)&&item.getGiftFrom().equals("gift"+src)&&item.getExpiration()==expires+10+src,"stack terms");
                }
                System.out.printf("OBSERVE %s cid=%s balance=%s rev=%d equipOwner=%d uid=%d bound=%s stackQuantity=%d%n",mode,id(i),b,version,id(src),inst,cash&&committed,7+src);
            }
            require(total==BAL[0]+BAL[1]-(committed?(Trade.getFee(GIVE[0])+Trade.getFee(GIVE[1])):0),"conservation");
            System.out.printf("PASS %s committed=%s logs=%d conservation=true%n",mode,committed,logs);
        }
    }

    static boolean cash;
    static String stage;
    static InventoryType stack(){return cash?InventoryType.CASH:InventoryType.USE;}
    static int eqId(int i){return (cash?1002000:1002002)+i;}
    static int stackId(int i){return (cash?5050000:2000000)+i;}
    static int flags(boolean moved){return cash&&moved?BOUND:0;}
    static void lsn(Connection probe,String label)throws Exception{
        try(var stmt=probe.createStatement();var rs=stmt.executeQuery("SHOW ENGINE INNODB STATUS")){
            require(rs.next(),"engine status");String info=rs.getString(3);
            long current=-1,written=-1,flushed=-1,checkpoint=-1,dirty=-1;
            for(String ln:info.split("\\r?\\n")){
                ln=ln.trim();
                if(ln.startsWith("Log sequence number")) current=Long.parseLong(ln.substring(19).trim());
                if(ln.startsWith("Log written up to")) written=Long.parseLong(ln.substring(17).trim());
                if(ln.startsWith("Log flushed up to")) flushed=Long.parseLong(ln.substring(17).trim());
                if(ln.startsWith("Last checkpoint at")) checkpoint=Long.parseLong(ln.substring(18).trim());
                if(ln.startsWith("Modified db pages")) dirty=Long.parseLong(ln.substring(17).trim());
            }
            require(current>0&&written>0&&flushed>0&&checkpoint>0&&dirty>=0,"bad LSN");
            System.out.printf("LSN %s current=%d written=%d flushed=%d checkpoint=%d dirty=%d%n",
                  label,current,written,flushed,checkpoint,dirty);
        }
    }
    static Connection observer;
    static void barrier(String marker)throws Exception{
        var label=marker;
        lsn(observer,label); System.out.println("WAIT "+label);System.out.flush();
        int code;
        while((code=System.in.read())=='Q'){
             lsn(observer,"sample");System.out.flush();
        }
        require(code=='R',"control lost");
    }
    static Object call(Object target, Method method,Object[] args)throws Throwable {
        try{return method.invoke(target,args);}catch(InvocationTargetException e){throw e.getCause();}
    }
    static Connection intercept(Connection origin){
        return (Connection)Proxy.newProxyInstance(Power.class.getClassLoader(),new Class<?>[]{Connection.class},(obj,m,args)->{
            if(!m.getName().equals("commit")) return call(origin,m,args);
            lsn(observer,"before");
            if(stage.equals("before")){
                barrier("cut");
                // The only input up to the observation boundary was the uncommitted transaction.
                throw new SQLException("Discarding source clone after image capture");
            }
            Object result=call(origin,m,args);
            barrier("cut");
            return result;
        });
    }
    static void trade()throws Exception{
        try(var c=open();var p=open()){
            observer=p;
            var a=load(c,0);var b=load(c,1);
            var left=snap(0,a,b);var right=snap(1,b,a);
            barrier("base");
            lsn(observer,"armed");
            var rc=TradePersistence.save(intercept(c),left,right,()->true);
            require(rc==(stage.equals("before")?TradePersistence.Outcome.UNKNOWN:TradePersistence.Outcome.COMMITTED),"unexpected source outcome "+rc);
            System.out.printf("SOURCE %s %s %s%n",mode,stage,rc);
        }
    }
    public static void main(String[] argv)throws Exception{
        name=argv[0];String op=argv[1];mode=argv[2];cash=mode.equals("cash");stage=argv[3];db="s9_power100_lab";
        require(cash||mode.equals("ordinary"),"room");offset=cash?100:0;
        switch(op){
          case "seed" -> {
              schema();
              for(boolean k:new boolean[]{false,true}){
                  cash=k;offset=k?100:0;mode=k?"cash":"ordinary";
                  try(var c=open()){seed(c);}
                  check(false,false);
              }
          }
          case "trade" -> trade();
          case "lsn" -> {try(var c=open()){lsn(c,stage);}}
          case "check" -> {
              check(stage.equals("after"),false);
              cash=!cash;offset=cash?100:0;mode=cash?"cash":"ordinary";
              check(false,false);
          }
          default -> throw new IllegalArgumentException(op);
        }
    }
}
