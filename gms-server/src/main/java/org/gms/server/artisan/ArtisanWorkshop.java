package org.gms.server.artisan;

import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.manager.ServerManager;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.server.artisan.ArtisanLedger.Result;
import org.gms.util.I18nUtil;

import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import org.gms.server.artisan.ArtisanCraft.Recipe;
import org.gms.server.artisan.ArtisanCraft.Outcome;

import java.util.function.Consumer;
import java.util.LinkedHashMap;
import java.util.List;

import static org.gms.server.artisan.ArtisanLedger.*;

/** S9 各频道在同一 JVM。锁在事务代理之外，禁止第二个角色读到尚未提交的同账号状态。 */
@Slf4j
public final class ArtisanWorkshop {
    private static final Object[] LOCKS=new Object[256];
    static { for (int i=0;i<LOCKS.length;i++) LOCKS[i]=new Object(); }

    private ArtisanWorkshop() {}

    static Object lock(int account) { return LOCKS[account & 255]; }
    private static Object lock(Character chr) { return lock(chr.getAccountId()); }

    private static ArtisanPayouts payouts() {
        return ServerManager.getApplicationContext().getBean(ArtisanPayouts.class);
    }
    private static ArtisanStore store() {
        return ServerManager.getApplicationContext().getBean(ArtisanStore.class);
    }

    public static boolean enabled() { return !Boolean.getBoolean("xy083.artisan.disabled"); }
    private static void failure(Character chr, RuntimeException ex) {
        log.error(I18nUtil.getLogMessage("Artisan.failed", chr.getId()),ex);
    }

    public static void restore(Character chr) {
        if (!enabled() || chr==null || chr.getId()<=0 || chr.getAccountId()<=0) return;
        try {
            synchronized (lock(chr)) {
                try { payouts().recover(chr.getAccountId()); }
                catch (RuntimeException ex) { failure(chr,ex); }
                chr.getArtisan().load(store().load(chr.getAccountId(),chr.getId(),Instant.now()));
            }
        } catch (RuntimeException ex) {
            failure(chr,ex);
        }
    }

    private static ArtisanLedger update(Character chr,Instant now,Consumer<ArtisanLedger> change) {
        payouts().recover(chr.getAccountId());
        return store().change(chr.getAccountId(),chr.getId(),now,change);
    }

    static boolean selected(Character chr,Hunt hunt) {
        try {
            synchronized (lock(chr)) {
                return store().load(chr.getAccountId(),chr.getId(),Instant.now()).chosen(hunt);
            }
        } catch (RuntimeException ex) {
            failure(chr,ex);
            return false;
        }
    }

    static void clear(Character chr,Hunt h,Instant at,boolean locked) {
        clearTeam(List.of(new Winner(chr,locked)),h,at);
    }

    record Winner(Character player, boolean locked) {}

    static void clearTeam(List<Winner> team,Hunt h,Instant at) {
        if (!enabled()) return;
        var tickets=new LinkedHashMap<ArtisanPayouts.Ticket,Character>();
        for (var winner:team) {
            var chr=winner.player();
            try {
                var ticket=payouts().prepare(chr.getAccountId(),chr.getId(),h,at,winner.locked());
                tickets.put(ticket,chr);
            } catch (RuntimeException ex) { failure(chr,ex); }
        }
        tickets.forEach((ticket,chr)->{
            try {
                Result result=payouts().deliver(ticket);
                if (result!=Result.LIMIT && chr.isLoggedInWorld())
                    chr.dropMessage(5,I18nUtil.getMessage("Artisan."+result, h.name()));
            } catch (RuntimeException ex) { failure(chr,ex); }
        });
    }

    private static boolean available(Character chr) {
        return enabled() && chr!=null && chr.getId()>0 && chr.getAccountId()>0 && chr.isLoggedInWorld()
                && chr.isAlive() && chr.getEventInstance()==null;
    }

    /** 交互只接受白名单动作与预览时的旧阶数。价格、职业和余量不从脚本或封包传入。 */
    public static String act(Character chr,int op,int expected) {
        if (!available(chr) || op<1 || op>16) return Result.WRONG.name();
        Result[] result=new Result[]{Result.WRONG};
        boolean changed=false;
        try {
            synchronized (lock(chr)) {
                if (!available(chr)) return Result.WRONG.name();
                var progress=chr.getArtisan();
                boolean weapon=chr.getInventory(InventoryType.EQUIPPED).getItem((short)-11) instanceof Equip;
                int level=chr.getLevel();
                var ledger=update(chr,Instant.now(),s->{
                    if (op==1) {
                        if ((s.get(DAILY)>=2 || s.get(WEEKLY)>=10) && s.contracts()>=2) result[0]=Result.LIMIT;
                        else result[0]=Result.OK;
                    } else if (op==2) {
                        result[0]=progress.count(s.get(DAY))==60 ? s.fieldDuty() : Result.SHORT;
                    } else if (op==3) result[0]=s.forge(expected,weapon);
                    else if (op==4) result[0]=s.advance(expected,level,weapon);
                    else if (op==5) result[0]=s.select(null);
                    else if (op<=10) result[0]=s.select(Hunt.values()[op-6]);
                    else if (op<=15) result[0]=s.learn(Hunt.values()[op-11]);
                    else result[0]=progress.count(s.get(DAY))==60 ? s.supply() : Result.SHORT;
                });
                if (op==1 && result[0]==Result.OK) progress.begin(ledger.get(DAY));
                if ((op==2 && result[0]==Result.DUTY) || (op==16 && result[0]==Result.OK)) progress.finish();
                changed=result[0]==Result.FORGED || result[0]==Result.ATTUNED || result[0]==Result.LEARNED;
                if (changed) progress.load(ledger);
            }
        } catch (RuntimeException ex) {
            failure(chr,ex);
            return "ERROR";
        }
        // 不在账号锁内发包或进入角色属性锁。已提交的制作不能因界面刷新失败而重扣。
        if (changed) {
            try { chr.equipChanged(); }
            catch (RuntimeException ex) { failure(chr,ex); return "REFRESH"; }
        }
        return result[0].name();
    }

    /** 工种菜单共用一个服务端配方表。版本号来自预览，只允许在相同库存版本上提交。 */
    public static String produce(Character chr,String name,int expected,int hunt) {
        if (!available(chr) || name==null) return Outcome.WRONG.name();
        Recipe recipe;
        try { recipe=Recipe.valueOf(name); }
        catch (IllegalArgumentException ex) { return Outcome.WRONG.name(); }
        Outcome[] result={Outcome.WRONG};
        try {
            synchronized (lock(chr)) {
                if (!available(chr) || !inStreet(chr)) return Outcome.WRONG.name();
                if (recipe==Recipe.DRINK_HP && chr.getHp()>=chr.getCurrentMaxHp()
                        || recipe==Recipe.DRINK_MP && chr.getMp()>=chr.getCurrentMaxMp()) return Outcome.WRONG.name();
                boolean weapon=chr.getInventory(InventoryType.EQUIPPED).getItem((short)-11) instanceof Equip;
                var ledger=update(chr,Instant.now(),book->result[0]=book.craft().make(book,recipe,expected,
                        hunt,weapon,()->ThreadLocalRandom.current().nextInt(100)));
                if (result[0]!=Outcome.OK) return result[0].name();
                chr.getArtisan().load(ledger);
            }
        } catch (RuntimeException ex) {
            failure(chr,ex);
            return Outcome.ERROR.name();
        }
        try {
            switch (recipe) {
                case DRINK_HP, DRINK_MP -> {
                    if (!chr.recoverArtisanPill(recipe==Recipe.DRINK_HP)) {
                        synchronized (lock(chr)) {
                            update(chr,Instant.now(),book->book.craft().add(
                                    recipe==Recipe.DRINK_HP?ArtisanCraft.HP:ArtisanCraft.MP,1));
                        }
                        return Outcome.WRONG.name();
                    }
                }
                case STAR_UP, SOCKET_UP, PENDANT, MASTER_RING -> chr.equipChanged();
                default -> { }
            }
        } catch (RuntimeException ex) {
            failure(chr,ex);
            return Outcome.REFRESH.name();
        }
        return Outcome.OK.name();
    }

    /** 只从非活动城镇出发。来源仅记当前在线会话，重登后返回射手村。 */
    public static boolean depart(Character chr) {
        if (!available(chr) || inStreet(chr) || chr.getMap()==null || !chr.getMap().isTown()
                || chr.getMap().isEventMap() || chr.getMap().getEventInstance()!=null) return false;
        int source=chr.getMapId();
        if (source<100000000 || source>=900000000) return false;
        chr.getArtisan().rememberTown(source);
        return true;
    }

    private static boolean inStreet(Character chr) {
        return chr.getMapId()==910001000;
    }

    public static int[] productionView(Character chr) {
        if (!available(chr) || !inStreet(chr)) return new int[0];
        try {
            synchronized (lock(chr)) {
                var s=store().load(chr.getAccountId(),chr.getId(),Instant.now());
                var c=s.craft();
                int[] out=new int[34];
                System.arraycopy(c.bag,0,out,0,c.bag.length);
                System.arraycopy(c.personal,0,out,18,c.personal.length);
                int star=c.personal[ArtisanCraft.STAR_LEVEL];
                if (star<10) System.arraycopy(ArtisanCraft.STARS[star],0,out,23,4);
                out[27]=s.get(ENERGY); out[28]=s.get(CREDIT); out[29]=s.get(STAR);
                out[30]=s.get(SEAL); out[31]=s.tier(); out[32]=s.step();
                return out;
            }
        } catch (RuntimeException ex) { failure(chr,ex); return new int[0]; }
    }

    /** 只读 NPC 快照。主手、追货与合成使用独立动作编号。 */
    public static int[] view(Character chr) {
        if (!available(chr)) return new int[0];
        try {
            synchronized (lock(chr)) {
                var s=store().load(chr.getAccountId(),chr.getId(),Instant.now());
                var d=s.tier()<D.length?D[s.tier()]:new int[3];
                var w=s.step()<W.length?W[s.step()]:new int[7];
                int[] out=new int[60];
                int[] head={s.tier(),s.step(),s.activity(),s.get(DAILY),s.get(WEEKLY),s.get(BOXES),
                        s.get(TICKETS),s.get(LEAVES),s.get(CREDIT),s.get(UPGRADE),s.get(FORGE),
                        s.get(SEAL),s.get(ENERGY),chr.getArtisan().count(s.get(DAY)),s.get(TARGET),s.get(STAR)};
                System.arraycopy(head,0,out,0,head.length);
                System.arraycopy(d,0,out,16,3);
                System.arraycopy(w,0,out,19,7);
                out[26]=s.contracts();
                for (var h:Hunt.values()) {
                    int k=30+h.ordinal()*6;
                    out[k]=s.miss(h); out[k+1]=s.material(h); out[k+2]=s.papers(h);
                    out[k+3]=s.locked(h)?1:0; out[k+4]=s.learned(h)?1:0;
                    out[k+5]=(s.get(DAILY_BOSSES)&(1<<h.ordinal()))!=0?1:0;
                }
                return out;
            }
        } catch (RuntimeException ex) { failure(chr,ex); return new int[0]; }
    }
}
