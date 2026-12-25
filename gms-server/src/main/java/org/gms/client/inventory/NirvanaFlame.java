/*
 * 火花（NirvanaFlame / 附加选项）20 维属性容器 —— 移植自 197 TMS280
 * 参考源码（只读）：197 src/client/inventory/NirvanaFlame.java。
 *
 * <p>197 原生结构：19 个 short 字段（nstr/ndex/.../nallStat），含 copy 构造、
 * get/set、add、序列化。本类仅移植服务端数据层（字段 + copy + get/set + add +
 * fromRoll 工厂），序列化/协议/DB 不在本次移植范围（按任务边界）。
 *
 * <p>注意：属性是「固定值」而非百分比（如 nwatk=攻击力+N），
 * 由装备基础属性层消费；百分比乘区见 FlameStatProvider。
 */
package org.gms.client.inventory;

import lombok.Getter;
import lombok.Setter;

import java.util.Map;

/**
 * 火花 20 维属性容器（19 个数值字段 + 1 个内部品质/条数记录，后者由 roll 使用）。
 *
 * <p>197 字段顺序（来源：NirvanaFlame.java）：
 * nstr, ndex, nint, nluk, nhp, nmp, nwatk, nmatk, nwdef, nmdef,
 * nacc, navoid, nhands, nspeed, njump, nbossDamage, nignorePDR, ntotalDamage, nallStat。
 */
@Getter
@Setter
public class NirvanaFlame {
    // 19 个 short 字段与 197 原生逐字对应（含命名，便于对账）
    private short nstr;
    private short ndex;
    private short nint;
    private short nluk;
    private short nhp;
    private short nmp;
    private short nwatk;
    private short nmatk;
    private short nwdef;
    private short nmdef;
    private short nacc;
    private short navoid;
    private short nhands;
    private short nspeed;
    private short njump;
    private short nbossDamage;
    private short nignorePDR;
    private short ntotalDamage;
    private short nallStat;

    /** 默认构造：全零（无火花属性），与 197 原生 new NirvanaFlame() 等价。 */
    boolean sameStats(NirvanaFlame f) {
        return f != null && nstr == f.nstr && ndex == f.ndex && nint == f.nint && nluk == f.nluk
                && nhp == f.nhp && nmp == f.nmp && nwatk == f.nwatk && nmatk == f.nmatk
                && nwdef == f.nwdef && nmdef == f.nmdef && nacc == f.nacc && navoid == f.navoid
                && nhands == f.nhands && nspeed == f.nspeed && njump == f.njump
                && nbossDamage == f.nbossDamage && nignorePDR == f.nignorePDR
                && ntotalDamage == f.ntotalDamage && nallStat == f.nallStat;
    }

    public NirvanaFlame() {
    }

    /**
     * copy 构造：逐字段复制，避免共享引用（197 NirvanaFlame 有同样的逐字段 copy）。
     */
    public NirvanaFlame(NirvanaFlame other) {
        if (other == null) {
            return;
        }
        this.nstr = other.nstr;
        this.ndex = other.ndex;
        this.nint = other.nint;
        this.nluk = other.nluk;
        this.nhp = other.nhp;
        this.nmp = other.nmp;
        this.nwatk = other.nwatk;
        this.nmatk = other.nmatk;
        this.nwdef = other.nwdef;
        this.nmdef = other.nmdef;
        this.nacc = other.nacc;
        this.navoid = other.navoid;
        this.nhands = other.nhands;
        this.nspeed = other.nspeed;
        this.njump = other.njump;
        this.nbossDamage = other.nbossDamage;
        this.nignorePDR = other.nignorePDR;
        this.ntotalDamage = other.ntotalDamage;
        this.nallStat = other.nallStat;
    }

    /**
     * 逐字段相加（197 NirvanaFlame.add 语义：就地累加，用于多条火花叠加）。
     * 结果夹取到 short 范围，防止多条高等级叠加溢出变负。
     */
    public void add(NirvanaFlame other) {
        if (other == null) {
            return;
        }
        this.nstr = clip(this.nstr + other.nstr);
        this.ndex = clip(this.ndex + other.ndex);
        this.nint = clip(this.nint + other.nint);
        this.nluk = clip(this.nluk + other.nluk);
        this.nhp = clip(this.nhp + other.nhp);
        this.nmp = clip(this.nmp + other.nmp);
        this.nwatk = clip(this.nwatk + other.nwatk);
        this.nmatk = clip(this.nmatk + other.nmatk);
        this.nwdef = clip(this.nwdef + other.nwdef);
        this.nmdef = clip(this.nmdef + other.nmdef);
        this.nacc = clip(this.nacc + other.nacc);
        this.navoid = clip(this.navoid + other.navoid);
        this.nhands = clip(this.nhands + other.nhands);
        this.nspeed = clip(this.nspeed + other.nspeed);
        this.njump = clip(this.njump + other.njump);
        this.nbossDamage = clip(this.nbossDamage + other.nbossDamage);
        this.nignorePDR = clip(this.nignorePDR + other.nignorePDR);
        this.ntotalDamage = clip(this.ntotalDamage + other.ntotalDamage);
        this.nallStat = clip(this.nallStat + other.nallStat);
    }

    private static short clip(int v) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
    }

    /**
     * 静态工厂：由「属性名 → 数值」映射构造一条火花的 20 维属性（来自 fromRoll 的成品数据）。
     * 197 原生无此工厂，是 s9 为承接 FlameRollHandler.roll() 成品而新增。
     */
    public static NirvanaFlame fromRoll(Map<String, Integer> rolled) {
        NirvanaFlame f = new NirvanaFlame();
        if (rolled == null || rolled.isEmpty()) {
            return f;
        }
        f.nstr = toShort(rolled.get("nstr"));
        f.ndex = toShort(rolled.get("ndex"));
        f.nint = toShort(rolled.get("nint"));
        f.nluk = toShort(rolled.get("nluk"));
        f.nhp = toShort(rolled.get("nhp"));
        f.nmp = toShort(rolled.get("nmp"));
        f.nwatk = toShort(rolled.get("nwatk"));
        f.nmatk = toShort(rolled.get("nmatk"));
        f.nwdef = toShort(rolled.get("nwdef"));
        f.nmdef = toShort(rolled.get("nmdef"));
        f.nacc = toShort(rolled.get("nacc"));
        f.navoid = toShort(rolled.get("navoid"));
        f.nhands = toShort(rolled.get("nhands"));
        f.nspeed = toShort(rolled.get("nspeed"));
        f.njump = toShort(rolled.get("njump"));
        f.nbossDamage = toShort(rolled.get("nbossDamage"));
        f.nignorePDR = toShort(rolled.get("nignorePDR"));
        f.ntotalDamage = toShort(rolled.get("ntotalDamage"));
        f.nallStat = toShort(rolled.get("nallStat"));
        return f;
    }

    private static short toShort(Integer v) {
        return v == null ? 0 : clip(v);
    }
}
