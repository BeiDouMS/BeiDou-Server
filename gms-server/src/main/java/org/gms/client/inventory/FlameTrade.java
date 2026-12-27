package org.gms.client.inventory;

import org.gms.client.inventory.manipulator.KarmaManipulator;

import static org.gms.constants.inventory.ItemConstants.*;

/**
 * 低十二位仍属于原装备标志。最高四位写成剩余次数 + 1，避免将旧装备误读为耗尽。
 * 交易成功后继续由 KarmaManipulator 收回一次性许可，重洗不补次数。
 */
public final class FlameTrade {
    private static final int MAX_CUTS = 10;
    private static final int RESTRICTED = LOCK | SANDBOX | ACCOUNT_SHARING | MERGE_UNTRADEABLE;

    private FlameTrade() {}

    private static int code(Equip e) {
        return Short.toUnsignedInt(e.getFlag()) >>> 12;
    }

    public static int remaining(Equip e) {
        int encoded = code(e);
        return encoded > MAX_CUTS + 1 ? -1 : encoded - 1;
    }

    public static void onFlame(Equip e, boolean templateRestricted) {
        if (templateRestricted || code(e) != 0 || (e.getFlag() & (RESTRICTED | UNTRADEABLE | KARMA_EQP)) != 0) return;
        e.setFlag((short) (e.getFlag() | ((MAX_CUTS + 1) << 12)));
    }

    public static boolean bindOnEquip(Equip e) {
        if (remaining(e) < 0) return false;
        short flag = (short) ((e.getFlag() | UNTRADEABLE) & ~KARMA_EQP);
        if (flag == e.getFlag()) return false;
        e.setFlag(flag);
        return true;
    }

    public static boolean transferable(Equip e) {
        return remaining(e) < 0 || (e.getFlag() & (RESTRICTED | UNTRADEABLE)) == 0;
    }

    public static boolean mayDrop(Equip e) {
        return remaining(e) < 0 || (transferable(e) && !KarmaManipulator.hasKarmaFlag(e));
    }

    /** 调用者持有装备锁和材料锁。成功后扣一枚剪刀，不能把额度转成多次交易许可。 */
    public static boolean cut(Equip e) {
        if (remaining(e) <= 0 || (e.getFlag() & (RESTRICTED | UNTRADEABLE | KARMA_EQP)) != UNTRADEABLE) return false;
        e.setFlag((short) (e.getFlag() - 0x1000));
        KarmaManipulator.setKarmaFlag(e);
        return true;
    }
}
