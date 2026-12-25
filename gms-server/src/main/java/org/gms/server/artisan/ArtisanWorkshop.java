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
import java.util.function.Consumer;

import static org.gms.server.artisan.ArtisanLedger.*;

/** S9 各频道在同一 JVM。锁在事务代理之外，禁止第二个角色读到尚未提交的同账号状态。 */
@Slf4j
public final class ArtisanWorkshop {
    private static final Object[] LOCKS=new Object[256];
    static { for (int i=0;i<LOCKS.length;i++) LOCKS[i]=new Object(); }

    private ArtisanWorkshop() {}

    private static Object lock(Character chr) { return LOCKS[chr.getAccountId() & 255]; }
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
                chr.getArtisan().load(store().load(chr.getAccountId(),chr.getId(),Instant.now()));
            }
        } catch (RuntimeException ex) {
            failure(chr,ex);
        }
    }

    private static ArtisanLedger update(Character chr,Instant now,Consumer<ArtisanLedger> change) {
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
        if (!enabled()) return;
        try {
            Result[] result=new Result[1];
            synchronized (lock(chr)) {
                update(chr,at,state->result[0]=state.clear(h,()->ThreadLocalRandom.current().nextInt(100),locked));
            }
            if (result[0]!=Result.LIMIT)
                chr.dropMessage(5,I18nUtil.getMessage("Artisan."+result[0], h.name()));
        } catch (RuntimeException ex) {
            failure(chr,ex);
        }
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
