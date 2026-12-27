package org.gms.dao.entity;

import lombok.Getter;
import lombok.Setter;

import java.util.UUID;
import java.util.function.Predicate;

/** 本次读写的独立快照。生成的物品主键只用于关联装备、商店明细，不提前写回游戏对象。 */
@Getter
@Setter
public class ItemStoreRow {
    /** 迁移保留较低号段，运行中新实例使用高区，数据库主键负责拒绝极小概率的碰撞。 */
    public static long newInstanceId() {
        return (UUID.randomUUID().getLeastSignificantBits() & Long.MAX_VALUE) | (1L << 62);
    }

    private long inventoryItemId;
    private long instanceId;
    private String claimKey;
    private int storeType;
    private int storeOwner;
    private transient Predicate<String> transferFrom;
    private int characterId;
    private int bundles;
    private int itemId;
    private int inventoryType;
    private int position;
    private int quantity;
    private String owner;
    private Integer petId;
    private int flag;
    private long expiration;
    private String giftFrom;
    private int upgradeSlots;
    private int equipLevel;
    private int str;
    private int dex;
    private int intelligence;
    private int luk;
    private int hp;
    private int mp;
    private int watk;
    private int matk;
    private int wdef;
    private int mdef;
    private int acc;
    private int avoid;
    private int hands;
    private int speed;
    private int jump;
    private int vicious;
    private int itemLevel;
    private int itemExp;
    private int ringId;
    private int potential1;
    private int potential2;
    private int potential3;
    private int bonusPotential1;
    private int bonusPotential2;
    private int bonusPotential3;
    private int potState;
    private int addState;
    private int spark;
    private int soul;
    private int starForce;
    private int anvilItemId;
    private int androidAppearance;
    private long limitBreak;
    private long addLimitPoint;
    private int addLimitNum;
    private int arcLevel;
    private int arcExp;
    private int autLevel;
    private int autExp;
    private int nstr;
    private int ndex;
    private int nint;
    private int nluk;
    private int nhp;
    private int nmp;
    private int nwatk;
    private int nmatk;
    private int nwdef;
    private int nmdef;
    private int nacc;
    private int navoid;
    private int nhands;
    private int nspeed;
    private int njump;
    private int nbossDamage;
    private int nignorePDR;
    private int ntotalDamage;
    private int nallStat;
    private int sfBonusStreak;
    private int sfTrace;
    private int potOptionLevel;
    private int addOptionLevel;
    private int soulEnchanter;
    private int soulOption;
    private int soulSkill;
}
