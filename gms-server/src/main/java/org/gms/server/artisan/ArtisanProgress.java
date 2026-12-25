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
    private volatile int[] growth=new int[3];

    void load(ArtisanLedger state) {
        growth=new int[]{state.tier(),state.step(),state.marks()};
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
        var state=growth;
        int d=state[0], w=state[1], marks=state[2];
        if (d==0 && w==0 && marks==0) return NONE;
        int pos=equip.getPosition();
        int all=0, life=0, pad=0, mad=0;
        for (Hunt h:Hunt.values())
            if (pos==h.slot && (marks & (1<<h.ordinal()))!=0) all+=2;
        // 套服占上下衣两格，激活下装图纸时也只计一次。
        if (pos==-5 && equip.getItemId()/10000==105 && (marks & (1<<Hunt.H12.ordinal()))!=0) all+=2;
        if (pos==-11) {
            int type=equip.getItemId()/10000;
            boolean magic=type==137 || type==138;
            all+=ArtisanLedger.ALL[d];
            life=ArtisanLedger.LIFE[d];
            int base=magic?150:120;
            int flat=w>0?Math.max(1,base*ArtisanLedger.W[w-1][6]/1000):0;
            int extra=Math.max(0,d-4);
            if (magic) mad=flat+extra*4;
            else pad=flat+extra*2;
        }
        return new Bonus(all,life,pad,mad);
    }
}
