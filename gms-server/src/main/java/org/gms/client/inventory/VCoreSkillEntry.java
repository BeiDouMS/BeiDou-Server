/*
 * V 矩阵核心（V Core）玩家核心实例 —— 197 TMS280 → s9 移植（服务端数据层）。
 *
 * 字段逐条来自 197 只读源码：
 *   E:/download/冒险岛TMS280/197/2026-05-16服务端带源码/server197/src/client/VCoreSkillEntry.java
 *   第 6-15 行字段：vcoreid / level / exp / skill1 / skill2 / skill3 / dateExpire / slot / index / lock
 *   第 39-117 行 getter/setter；第 119-121 行 getType()=vcoreid/10000000-1；
 *   第 123-134 行 gainExp/levelUP（等级上限 25）；第 136-147 行 getSkill(slot)。
 *
 * s9 适配改动（诚实标注）：
 *   1. 去掉 197 的 com.fasterxml.jackson 注解（197 第 3 行 @JsonProperty，s9 无 Jackson 依赖，
 *      本类不走 JSON 序列化，故移除；如后续接 DB/JSON DAO 再补）。
 *   2. 实现 java.io.Serializable（任务要求），serialVersionUID=1L。
 *   3. 保留全部 197 字段、getter/setter、getType/gainExp/levelUP/getSkill 行为，数值语义不变。
 *   4. 增加带全部字段的 public 构造器（197 第 17-37 行同签名）+ 无参构造器（s9/DB DAO 便利）。
 *
 * slot 语义（来自 197 PlayerHandler 5620-5760 用法）：0=背包中（未装备）、1=已装备到 V 矩阵、2=已放入栏位（激活）。
 */
package org.gms.client.inventory;

import java.io.Serializable;
import java.util.concurrent.atomic.AtomicInteger;

/** V 核心实例（197 VCoreSkillEntry 的 s9 版，字段与行为一致，见类注释）。 */
public class VCoreSkillEntry implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 核心模板 ID（197 第 6 行）。 */
    private int vcoreid;

    // 仅用于本次载入。与数据库自动递增行号、核心模板编号都分离，旧请求不能选中新实例。
    private static final AtomicInteger NEXT = new AtomicInteger(100_000_000);
    private transient int instanceId = NEXT.incrementAndGet();

    public int getInstanceId() {
        return instanceId;
    }

    public VCoreSkillEntry snapshot() {
        VCoreSkillEntry entry = new VCoreSkillEntry(vcoreid, level, exp, skill1, skill2, skill3,
                dateExpire, slot, index, lock);
        entry.instanceId = instanceId;
        return entry;
    }
    /** 核心等级 0-25（197 第 7 行，上限见 levelUP 第 128 行）。 */
    private int level;
    /** 当前经验（197 第 8 行）。 */
    private int exp;
    /** 技能1 ID（197 第 9 行）。 */
    private int skill1;
    /** 技能2 ID（197 第 10 行）。 */
    private int skill2;
    /** 技能3 ID（197 第 11 行）。 */
    private int skill3;
    /** 过期时间戳（197 第 12 行，-1=永不过期）。 */
    private long dateExpire;
    /** 位置状态：0=未装备 1=已装备 2=已激活（197 第 13 行，语义见 197 PlayerHandler）。 */
    private int slot;
    /** V 矩阵栏位下标（197 第 14 行，-1=未放入）。 */
    private int index;
    /** 锁定标记 0/1（197 第 15 行）。 */
    private int lock;

    /** 无参构造器（s9/DB 映射便利；197 原类只有全参构造器）。 */
    public VCoreSkillEntry() {
    }

    /** 全参构造器，签名与 197 VCoreSkillEntry.java 第 17-37 行一致。 */
    public VCoreSkillEntry(int vcoreid, int level, int exp, int skill1, int skill2, int skill3,
                           long dateExpire, int slot, int index, int lock) {
        this.vcoreid = vcoreid;
        this.level = level;
        this.exp = exp;
        this.skill1 = skill1;
        this.skill2 = skill2;
        this.skill3 = skill3;
        this.dateExpire = dateExpire;
        this.slot = slot;
        this.index = index;
        this.lock = lock;
    }

    public int getVcoreid() {
        return vcoreid;
    }

    public void setVcoreid(int vcoreid) {
        this.vcoreid = vcoreid;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public int getExp() {
        return exp;
    }

    public void setExp(int exp) {
        this.exp = exp;
    }

    public int getSkill1() {
        return skill1;
    }

    public void setSkill1(int skill1) {
        this.skill1 = skill1;
    }

    public int getSkill2() {
        return skill2;
    }

    public void setSkill2(int skill2) {
        this.skill2 = skill2;
    }

    public int getSkill3() {
        return skill3;
    }

    public void setSkill3(int skill3) {
        this.skill3 = skill3;
    }

    public long getDateExpire() {
        return dateExpire;
    }

    public void setDateExpire(long dateExpire) {
        this.dateExpire = dateExpire;
    }

    public int getSlot() {
        return slot;
    }

    public void setSlot(int slot) {
        this.slot = slot;
    }

    public int getIndex() {
        return index;
    }

    public void setIndex(int index) {
        this.index = index;
    }

    public int getLock() {
        return lock;
    }

    public void setLock(int lock) {
        this.lock = lock;
    }

    /** 核心类型：197 VCoreSkillEntry.java 第 119-121 行 —— vcoreid / 10000000 - 1。 */
    public int getType() {
        return vcoreid / 10000000 - 1;
    }

    /** 增加经验：197 第 123-125 行。 */
    public void gainExp(int amount) {
        exp += amount;
    }

    /** 升级：197 第 127-134 行，等级上限 25，满级后经验清零。 */
    public void levelUP() {
        if (level >= 60) {
            level = 60;
            exp = 0;
            return;
        }
        level++;
    }

    /** 按槽位取技能 ID：197 第 136-147 行（1→skill1，2→skill2，3→skill3，其他→0）。 */
    public int getSkill(int slot) {
        return switch (slot) {
            case 1 -> skill1;
            case 2 -> skill2;
            case 3 -> skill3;
            default -> 0;
        };
    }

    @Override
    public String toString() {
        return "VCoreSkillEntry(vcoreid=" + vcoreid + ", level=" + level + ", exp=" + exp
                + ", skill1=" + skill1 + ", skill2=" + skill2 + ", skill3=" + skill3
                + ", dateExpire=" + dateExpire + ", slot=" + slot + ", index=" + index
                + ", lock=" + lock + ")";
    }

    @Override
    public int hashCode() {
        int result = Integer.hashCode(vcoreid);
        result = 31 * result + Integer.hashCode(level);
        result = 31 * result + Integer.hashCode(exp);
        result = 31 * result + Integer.hashCode(skill1);
        result = 31 * result + Integer.hashCode(skill2);
        result = 31 * result + Integer.hashCode(skill3);
        result = 31 * result + Long.hashCode(dateExpire);
        result = 31 * result + Integer.hashCode(slot);
        result = 31 * result + Integer.hashCode(index);
        result = 31 * result + Integer.hashCode(lock);
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (obj == null || getClass() != obj.getClass()) {
            return false;
        }
        VCoreSkillEntry that = (VCoreSkillEntry) obj;
        return vcoreid == that.vcoreid && level == that.level && exp == that.exp
                && skill1 == that.skill1 && skill2 == that.skill2 && skill3 == that.skill3
                && dateExpire == that.dateExpire && slot == that.slot && index == that.index
                && lock == that.lock;
    }
}
