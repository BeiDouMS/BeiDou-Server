package org.gms.server.artisan;

import org.gms.client.inventory.Equip;
import org.gms.net.packet.OutPacket;
import org.gms.server.artisan.ArtisanLedger.Hunt;

import java.time.Instant;

/** 跟随在线角色的狩猎单。怪物死亡路径只计数，交单时才写账号账本。 */
public final class ArtisanProgress {
    public record Bonus(int all, int life, int attack, int magic) {
        public Bonus plus(Bonus b) {
            if (b==NONE) return this;
            return new Bonus(all+b.all,life+b.life,attack+b.attack,magic+b.magic);
        }

        /** 0x175 末尾独立版本块。魔攻不含智力，由接收端按原属性公式计算。 */
        public void writeTo(OutPacket out) {
            out.writeByte(0x41);
            out.writeByte(1);
            out.writeShort(all);
            out.writeShort(life);
            out.writeShort(attack);
            out.writeShort(magic);
        }
    }
    public static final Bonus NONE = new Bonus(0,0,0,0);
    private int day=-1, count;
    private volatile int streetReturn=100000000;
    void rememberTown(int map) { streetReturn=map; }
    public int streetReturn() { return streetReturn; }
    private volatile int[] growth=new int[7];

    /** 一轮穿戴统计只计算一次项链和戒指，保持六戒和双项链的实际槽号。 */
    public static final class Worn {
        private boolean pendant,ring;
        boolean include(int pos) {
            if (pos==-17 || pos==-51) {
                if (pendant) return false;
                pendant=true;
            } else if (pos==-12 || pos==-13 || pos==-15 || pos==-16 || pos==-52 || pos==-53) {
                if (ring) return false;
                ring=true;
            }
            return true;
        }
    }

    void load(ArtisanLedger state) {
        int[] p=state.craft().personal;
        growth=new int[]{state.tier(),state.step(),state.marks(),p[ArtisanCraft.STAR_LEVEL],
                p[ArtisanCraft.SOCKET],p[ArtisanCraft.APPRENTICE],p[ArtisanCraft.RING]};
    }

    public synchronized void begin(int current) {
        if (day!=current) {
            day=current;
            count=0;
        }
    }
    synchronized int count(int current) { return day==current ? count : -1; }
    synchronized void finish() { day=-1; count=0; }
    public synchronized void kill(int characterLevel,int monsterLevel) {
        if (day<0 || count>=60 || monsterLevel<Math.clamp(characterLevel-20,1,120)) return;
        int current=(int)Instant.now().atZone(ArtisanLedger.ZONE).minusHours(4).toLocalDate().toEpochDay();
        if (current==day) count++;
    }

    /** 不写入物品，也不重用星力或卷轴格。W 取同武器型校准的测试基值，禁止放大异常旧武器。 */
    public Bonus bonus(Equip equip) {
        return bonus(equip,new Worn());
    }

    public Bonus bonus(Equip equip,Worn worn) {
        var state=growth;
        int d=state[0], w=state[1], marks=state[2];
        int pos=equip.getPosition();
        if (!worn.include(pos)) return NONE;
        if (pos==-51) pos=-17;
        int all=0, life=0, pad=0, mad=0;
        for (Hunt h:Hunt.values())
            if (pos==h.slot && (marks & (1<<h.ordinal()))!=0) all+=2;
        // 套服占上下衣两格，激活下装图纸时也只计一次。
        if (pos==-5 && equip.getItemId()/10000==105 && (marks & (1<<Hunt.H12.ordinal()))!=0) all+=2;
        if (pos==-17) all+=state[5];
        if (pos==-12 || pos==-13 || pos==-15 || pos==-16 || pos==-52 || pos==-53) all+=state[6]*3;
        if (pos==-11) {
            int type=equip.getItemId()/10000;
            boolean magic=type==137 || type==138;
            all+=ArtisanLedger.ALL[d];
            life=ArtisanLedger.LIFE[d];
            int base=magic?150:120;
            int flat=w>0?Math.max(1,base*ArtisanLedger.W[w-1][6]/1000):0;
            int stars=state[3], socket=state[4];
            // 试作面板使用既有四维/物攻/魔攻；不修改物品本身或原星力。
            all+=stars+Math.max(0,stars-5)+(socket==0 ? 0:socket+1);
            flat+=(stars/2+(socket+3)/4)*(magic ? 2:1);
            int extra=Math.max(0,d-4);
            if (magic) mad=flat+extra*4;
            else pad=flat+extra*2;
        }
        return new Bonus(all,life,pad,mad);
    }
}
