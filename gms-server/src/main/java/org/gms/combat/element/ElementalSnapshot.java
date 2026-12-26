package org.gms.combat.element;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 角色元素属性池不可变快照（装备穿脱/登录/附魔变更/切弹时重算）。
 * 供协议 0x374B / 0x374D 与 {@link ElementalDamageResolver} 只读消费。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class ElementalSnapshot {

    public static final int ELEM_COUNT = 7;

    public static final ElementalSnapshot EMPTY = ElementalSnapshot.builder().build();

    /** 左轮当前激活元素编码 0..6（0=物理归零）。 */
    byte activeElem;

    /** 永久解锁弹位掩码 bit0=火..bit5=暗。 */
    byte unlockedMask;

    /** 当前穿戴装备附魔元素掩码 bit0=火..bit5=暗。 */
    byte equippedMask;

    /** 有效解锁掩码 = unlockedMask | equippedMask。 */
    byte effectiveUnlockedMask;

    /** 共鸣件数 = countByElem[activeElem]（activeElem=0 时为 0）。 */
    int resonanceCount;

    /** 共鸣档位：0=<3，1=3..5，2=6..8，3=>=9。 */
    byte resonanceTier;

    /** 有效属强（激活元素属强 + 非激活元素属强 × offElementRatio）。 */
    int effectivePower;

    /** 有效属性穿透，基点 10000=100%（含 6 件共鸣 +1000bp，封顶 5000bp 单件汇总上限外再封顶 10000bp）。 */
    int effectivePenBp;

    /** 有效追伤转化率，基点 10000=100%（基础 1500 + 装备词条 + 3 件共鸣 +1000，上限 12000）。 */
    int effectiveBonusRatioBp;

    /** 有效克制倍率加成，基点 10000=100%（装备词条 + 9 件共鸣 +1500，上限 3500）。 */
    int effectiveWeakBonusBp;

    /** 各元素属强总和，下标 1..6 有效（0 恒为 0）。 */
    int[] powerByElem;

    /** 各元素穿戴附魔件数，下标 1..6 有效（0 恒为 0）。 */
    int[] countByElem;

    /** 最近一次切弹剩余冷却毫秒（仅用于 0x374B 下发，不参与伤害公式）。 */
    int cdRemainMs;

    /** 6 件及以上共鸣解锁破免能力（另有穿透阈值也可破免）。 */
    public boolean canBreakImmune() {
        return resonanceTier >= 2;
    }

    /** 拷贝数组防止外部修改破坏不可变语义。 */
    public static class ElementalSnapshotBuilder {
        public int[] powerByElem;
        public int[] countByElem;

        public ElementalSnapshotBuilder powerByElem(int[] arr) {
            this.powerByElem = arr == null ? new int[ELEM_COUNT] : arr.clone();
            return this;
        }

        public ElementalSnapshotBuilder countByElem(int[] arr) {
            this.countByElem = arr == null ? new int[ELEM_COUNT] : arr.clone();
            return this;
        }
    }
}
