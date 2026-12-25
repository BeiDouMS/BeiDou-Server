package org.gms.server.artisan;

import com.alibaba.fastjson2.JSON;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoField;
import java.util.Arrays;
import java.util.function.IntSupplier;

/**
 * 工坊账本只认服务端提交的进度。固定长度数组是存档协议，新增字段须另作版本迁移。
 * 账号存材料、目标和保底，角色另存主手打造。没有背包扣减与账号提交分步的问题。
 */
public final class ArtisanLedger {
    public enum Hunt {
        H04("AKAYRUMBattle", 272030400, 8860000, 1, 12, 6, -17),
        H11("VONBONBattle", 105200111, 8910100, 2, 8, 8, -5),
        H12("PIERREBattle", 105200211, 8900100, 2, 8, 8, -6),
        H13("CQBattle", 105200311, 8920100, 2, 8, 8, -1),
        H14("VELLUMBattle", 105200411, 8930100, 2, 8, 8, -11);

        final String script;
        final int map, monster, family, chance, pity, slot;
        Hunt(String script, int map, int monster, int family, int chance, int pity, int slot) {
            this.script = script;
            this.map = map;
            this.monster = monster;
            this.family = family;
            this.chance = chance;
            this.pity = pity;
            this.slot = slot;
        }

        static Hunt forScript(String name) {
            for (var h : values()) if (h.script.equals(name)) return h;
            return null;
        }
    }

    public enum Result {
        OK, WRONG, LIMIT, SHORT, CHANGED, PAPER, MATERIAL, DUTY, FORGED, LEARNED, ATTUNED
    }

    // 消耗为自选邮票、枫叶和工费（万）。D5/D6 四色各 15/30，自动均摊。
    static final int[][] D = {{25,100,20},{25,200,40},{25,300,60},{25,400,90},{60,1000,140},{120,2000,200}};
    static final int[] ALL = {0,1,2,4,7,11,16}, LIFE = {0,0,10,30,60,110,160};
    static final int[][] W = {{45,4,0,0,10,40,10},{70,12,0,0,20,50,20},
            {79,24,4,0,30,50,25},{90,40,8,0,40,60,30},{105,60,16,2,50,70,40},
            {120,100,32,4,80,90,50},{130,140,50,0,105,100,55},{140,200,80,0,125,110,60},
            {145,280,120,8,140,120,70},{160,400,180,12,200,150,80},{200,580,310,16,320,200,100}};
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    static final int DAY=0, WEEK=1, DAILY=2, WEEKLY=3, BOXES=4, FAMILIES=5, TARGET=6,
            TICKETS=7, LEAVES=8, CREDIT=9, UPGRADE=10, FORGE=11, SEAL=12, STAR=13,
            ENERGY=14, CRAFTS=15, SCOUT=16, DAILY_BOSSES=17, OFFSET=18;
    // 每个目标依次为连续未中、专材、图纸。各列不随周切清空。
    private final int[] data;
    private ArtisanCraft craft=new ArtisanCraft(null,null);

    ArtisanCraft craft() { return craft; }
    void restoreCraft(String account,String role) { craft=new ArtisanCraft(account,role); }

    boolean canSpend(int energy,int credit,int stars,int seals) {
        return energy>=0 && credit>=0 && stars>=0 && seals>=0 && data[ENERGY]>=energy
                && data[CREDIT]>=credit && data[STAR]>=stars && data[SEAL]>=seals;
    }

    void spend(int energy,int credit,int stars,int seals) {
        if (!canSpend(energy,credit,stars,seals)) throw new IllegalArgumentException();
        data[ENERGY]-=energy;
        data[CREDIT]-=credit;
        data[STAR]-=stars;
        data[SEAL]-=seals;
        if (energy>0) {
            craft.add(ArtisanCraft.XP,energy);
            production();
        }
    }

    // 只回收已学或有余量的图纸，专材始终留一份。不会回流周限石材或远征印。
    boolean recycle(Hunt h,boolean paper) {
        int k=OFFSET+h.ordinal()*3+(paper?2:1);
        if (data[k]<=(paper && learned(h)?0:1) || data[CREDIT]>CAP-(paper?50:10)) return false;
        data[k]--;
        give(CREDIT,paper?50:10);
        return true;
    }
    private int d, w, marks;
    private static final int CONTRACTS=OFFSET+15, SIZE=CONTRACTS+1, CAP=1_000_000;

    static ArtisanLedger read(String account, String role, Instant now) {
        return new ArtisanLedger(account, role, now);
    }

    private ArtisanLedger(String account, String role, Instant now) {
        data = parse(account, SIZE);
        int[] personal = parse(role, 3);
        d=personal[0];
        w=personal[1];
        marks=personal[2];
        if (d>D.length || w>W.length || marks>31 || data[TARGET]>5 || data[ENERGY]>900
                || data[FAMILIES]>3 || data[DAILY_BOSSES]>31 || data[DAILY]>2 || data[WEEKLY]>10
                || data[BOXES]>5 || data[CRAFTS]>2 || data[SCOUT]>2) throw new IllegalStateException();
        for (Hunt h : Hunt.values()) if (miss(h) >= h.pity) throw new IllegalStateException();
        var date = now.atZone(ZONE).minusHours(4).toLocalDate();
        int day = Math.toIntExact(date.toEpochDay());
        int week = Math.toIntExact(date.with(ChronoField.DAY_OF_WEEK,1).toEpochDay());
        if (data[CONTRACTS]>2 || day<data[DAY] || week<data[WEEK]) throw new IllegalStateException();
        if (day!=data[DAY]) {
            data[ENERGY]=data[DAY]==0 ? 300 : Math.min(900,data[ENERGY]+300*(day-data[DAY]));
            data[DAY]=day;
            data[DAILY]=data[DAILY_BOSSES]=data[SCOUT]=data[CRAFTS]=0;
        }
        if (week!=data[WEEK]) {
            data[WEEK]=week;
            data[WEEKLY]=data[BOXES]=data[FAMILIES]=data[CONTRACTS]=0;
        }
    }

    static boolean alreadyAdvanced(String account,Instant at) {
        return parse(account,SIZE)[DAY]>at.atZone(ZONE).minusHours(4).toLocalDate().toEpochDay();
    }

    private static int[] parse(String text,int size) {
        if (text==null) return new int[size];
        int[] values=JSON.parseObject(text,int[].class);
        if (values==null || values.length!=size || Arrays.stream(values).anyMatch(x->x<0 || x>CAP))
            throw new IllegalStateException();
        return values;
    }
    String account() {
        String out=JSON.toJSONString(data);
        if (out.length()>255) throw new IllegalStateException();
        return out;
    }
    String role() { return JSON.toJSONString(new int[]{d,w,marks}); }
    int get(int index) { return data[index]; }
    private void give(int index,int amount) { data[index]=Math.min(CAP,data[index]+amount); }
    int miss(Hunt h) { return data[OFFSET+h.ordinal()*3]; }
    int material(Hunt h) { return data[OFFSET+h.ordinal()*3+1]; }
    int papers(Hunt h) { return data[OFFSET+h.ordinal()*3+2]; }
    int tier() { return d; }
    int step() { return w; }
    int marks() { return marks; }
    boolean learned(Hunt h) { return (marks & (1<<h.ordinal()))!=0; }
    boolean chosen(Hunt h) { return data[TARGET]==h.ordinal()+1; }
    boolean locked(Hunt h) { return (data[FAMILIES]&h.family)!=0; }
    int activity() { return Math.min(100, data[DAILY]*30+data[SCOUT]*15+data[CRAFTS]*15); }

    Result select(Hunt h) {
        if (h!=null && (locked(h) || (data[DAILY_BOSSES] & (1<<h.ordinal()))!=0)) return Result.LIMIT;
        data[TARGET]=h==null ? 0 : h.ordinal()+1;
        return Result.OK;
    }
    private void box(int before) {
        if (before<60 && activity()>=60 && data[BOXES]<5) {
            data[BOXES]++;
            craft.add(ArtisanCraft.XP,10);
            give(UPGRADE,4); give(FORGE,2); give(TICKETS,4); give(LEAVES,40); give(CREDIT,30);
        }
    }
    private boolean duty() {
        if (data[DAILY]>=2 || data[WEEKLY]>=10) return false;
        data[DAILY]++; data[WEEKLY]++;
        craft.add(ArtisanCraft.GATHER,2);
        give(UPGRADE,2); give(FORGE,1); give(TICKETS,2); give(LEAVES,35); give(CREDIT,12);
        if (data[WEEKLY]%3==0) give(STAR,1);
        return true;
    }
    // 单人测试期合并 60 只适级普通怪的两段狩猎和一次勤务。账号每天至多两次。
    Result fieldDuty() {
        int before=activity();
        if (!duty()) return Result.LIMIT;
        data[SCOUT]=2;
        box(before);
        return Result.DUTY;
    }
    int contracts() { return data[CONTRACTS]; }
    Result supply() {
        if (contracts()>=2) return Result.LIMIT;
        data[CONTRACTS]++;
        give(SEAL,1);
        return Result.OK;
    }

    Result clear(Hunt h, IntSupplier roll) {
        return clear(h,roll,true);
    }

    Result clear(Hunt h, IntSupplier roll,boolean selectedOnEntry) {
        int bit=1<<h.ordinal();
        if ((data[DAILY_BOSSES]&bit)!=0) return Result.LIMIT;
        data[DAILY_BOSSES]|=bit;
        int before=activity();
        boolean paid=duty();
        box(before);
        if (!selectedOnEntry || !chosen(h) || locked(h) || Integer.bitCount(data[FAMILIES])>=2)
            return paid ? Result.DUTY : Result.LIMIT;
        data[FAMILIES]|=h.family;
        data[TARGET]=0;
        // 合同与追货分开。交过两单后勤仍可得图纸与专材，但不能重复领印。
        if (contracts()<2) {
            data[CONTRACTS]++;
            give(SEAL,2);
        }
        int k=OFFSET+h.ordinal()*3;
        give(k+1,1);
        if (++data[k]>=h.pity || roll.getAsInt()<h.chance) {
            data[k]=0;
            give(k+2,1);
            return Result.PAPER;
        }
        return Result.MATERIAL;
    }

    private void production() {
        int before=activity();
        data[CRAFTS]=Math.min(2,data[CRAFTS]+1);
        box(before);
    }
    Result forge(int expected, boolean weapon) {
        if (!weapon) return Result.WRONG;
        if (d!=expected) return Result.CHANGED;
        if (d==D.length) return Result.LIMIT;
        int[] cost=D[d];
        if (data[TICKETS]<cost[0] || data[LEAVES]<cost[1] || data[CREDIT]<cost[2]) return Result.SHORT;
        data[TICKETS]-=cost[0]; data[LEAVES]-=cost[1]; data[CREDIT]-=cost[2];
        d++;
        return Result.FORGED;
    }
    Result advance(int expected, int level, boolean weapon) {
        if (!weapon) return Result.WRONG;
        if (w!=expected) return Result.CHANGED;
        if (w==W.length) return Result.LIMIT;
        int[] c=W[w];
        if (level<c[0] || data[UPGRADE]<c[1] || data[FORGE]<c[2] || data[SEAL]<c[3]
                || data[CREDIT]<c[4] || data[ENERGY]<c[5]) return Result.SHORT;
        data[UPGRADE]-=c[1]; data[FORGE]-=c[2]; data[SEAL]-=c[3]; data[CREDIT]-=c[4]; data[ENERGY]-=c[5];
        craft.add(ArtisanCraft.XP,c[5]);
        w++;
        production();
        return Result.ATTUNED;
    }
    Result learn(Hunt h) {
        if (learned(h)) return Result.LIMIT;
        int k=OFFSET+h.ordinal()*3;
        if (data[k+1]==0 || data[k+2]==0 || data[ENERGY]<50) return Result.SHORT;
        data[k+1]--; data[k+2]--; data[ENERGY]-=50;
        marks|=1<<h.ordinal();
        craft.add(ArtisanCraft.XP,50);
        production();
        return Result.LEARNED;
    }
}
