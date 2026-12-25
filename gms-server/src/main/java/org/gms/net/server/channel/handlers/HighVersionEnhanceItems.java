package org.gms.net.server.channel.handlers;

/**
 * 本服采用的 192 道具用途与 197 使用条件。按道具号逐一启用，不能按 5062 前缀推断用途。
 * 参照 197 ItemConstants.PotentialConstants 及 Equip.resetPotential。
 * 调整时须一并更新客户端 Data/ItemUseRules.h。
 */
public final class HighVersionEnhanceItems {

    private HighVersionEnhanceItems() {
    }

    /** 印章、协同机等不能当作普通卷轴处理，未知编号也要拦截。 */
    public static boolean specialScroll(int id) {
        return switch (id / 100) {
            case 20482, 20483, 20484, 20487, 20495 -> true;
            default -> false;
        };
    }

    /** 返回强化动作号。0 表示不允许经本接口消耗。 */
    public static int action(int id) {
        return switch (id) {
            case 5062000, 5062002, 5062009 -> 1;
            case 5062010, 5062090 -> 2; // 主潜能，新旧二选一
            case 5062500, 5062501, 5062502 -> 4;
            case 5062503 -> 5; // 附加潜能，新旧二选一
            case 2049500, 2049501 -> 12;
            case 2048300, 2048301 -> 13;
            // 封印之锁、交换券、周年限定、单行重洗等不能借用普通魔方或印章的逻辑。
            default -> 0;
        };
    }

    /** S9 品级 1..4。超过可用上限的目标必须在付款前拒绝，避免把已有潜能降阶。 */
    public static int maxCubeRank(int id) {
        return switch (action(id)) {
            case 1, 2, 4, 5 -> id == 5062000 ? 3 : 4;
            default -> 0;
        };
    }

    /** 192 消耗品 info/success。0 不代表必败，代表未支持，不可消耗。 */
    public static int stampSuccessPercent(int id) {
        return switch (id) {
            case 2049500, 2048301 -> 80;
            case 2049501 -> 50;
            case 2048300 -> 60;
            default -> 0;
        };
    }
}
