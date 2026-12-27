/*
 * StarForceHandler — 星之力强化算法（BWiki 高版本官方公式，s9 落地入口）。
 *
 * 设计约定：
 *   1) toStarForce(Equip, boolean 防爆, boolean 抓星星加成) 为纯算法：直接修改传入 Equip 的
 *      starForce / sfBonusStreak / sfTrace 字段并返回结果枚举，不发包、不消耗道具、不碰 DB。
 *   2) apply(Client, Equip, int) 为一体化入口：校验 + 扣金币 + 调用算法，解锁后由调用方同步。
 *   3) 全部数值集中在 StarForceConfig / StarForceStatTable，不在本类硬编码概率数值。
 */
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.server.ItemInformationProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Random;

/**
 * 星之力强化（BWiki 高版本公式 + s9 落地入口）。
 */
public final class StarForceHandler {
    private static final Logger log = LoggerFactory.getLogger(StarForceHandler.class);

    /** 共享随机源：千分比随机 nextInt(1000)。 */
    private static final Random RANDOM = new Random();

    /** statMode：0=普通强化，1=抓星星加成，2=防爆，3=两者叠加。 */
    public static final int MODE_NORMAL = 0;
    public static final int MODE_ADD_SUCCESS = 1;
    public static final int MODE_PROTECT = 2;
    public static final int MODE_ADD_SUCCESS_PROTECT = 3;

    /** 强化结果。 */
    public enum Result {
        /** 失败但星级不变。 */
        FAIL_SAME(3),
        /** 失败降级。 */
        FAIL_DOWN(0),
        /** 失败破坏：星级重置为 12 并标记 sfTrace。 */
        FAIL_CURSE(2),
        /** 成功升 1 星（含 Chance Time 必成功）。 */
        SUCCESS(1),
        /** 已满星或超过该装备星数上限，未发生强化。 */
        MAX_STAR(-1),
        /** 金币不足/装备无效。 */
        INVALID(-2);

        private final int protocolType;

        Result(int protocolType) {
            this.protocolType = protocolType;
        }

        public int protocolType() {
            return protocolType;
        }
    }

    private StarForceHandler() {
        // 纯工具类，禁止实例化。
    }

    /**
     * 纯算法：按 BWiki 高版本官方表执行单次星之力强化。
     *
     * <p>连续降星计数持久化于 {@code Equip.sfBonusStreak}（0~2，满 2 触发必成功 Chance Time 并清零）；
     * 破坏时置 {@code Equip.sfTrace = 1} 并重置为 12 星，保留潜能/火花/砸卷，不删除装备。</p>
     */
    public static Result toStarForce(Equip equip, boolean noDamage, boolean addSuccess) {
        if (equip == null) {
            return Result.INVALID;
        }
        final int reqLevel = ItemInformationProvider.getInstance().getReqLevel(equip.getItemId());
        final boolean superior = ItemInformationProvider.getInstance().isSuperiorEquip(equip.getItemId());
        final int maxStar = StarForceConfig.maxStar(reqLevel, superior);
        final int oldStar = equip.getStarForce();
        if (oldStar >= maxStar || oldStar >= StarForceConfig.MAX_STAR) {
            return Result.MAX_STAR;
        }

        final boolean safeguard = noDamage && StarForceConfig.canSafeguard(oldStar, superior);
        final int successRate = StarForceConfig.boostedSuccessRatePerMil(oldStar, superior, addSuccess);
        final int destroyRate = StarForceConfig.destroyRatePerMil(oldStar, superior, safeguard);
        final boolean chanceTime = equip.getSfBonusStreak() >= StarForceConfig.BONUS_TIME;
        final int rand = RANDOM.nextInt(StarForceConfig.RATE_SCALE);

        Result result;
        if (chanceTime || rand < successRate) {
            equip.setStarForce(oldStar + 1);
            equip.setSfBonusStreak(0);
            result = Result.SUCCESS;
        } else if (destroyRate > 0 && rand < successRate + destroyRate) {
            equip.setStarForce(StarForceConfig.DESTROY_RESET_STAR);
            equip.setSfTrace((byte) 1);
            equip.setSfBonusStreak(0);
            result = Result.FAIL_CURSE;
        } else if (StarForceConfig.isDropOnFail(oldStar, superior)) {
            equip.setStarForce(Math.max(0, oldStar - 1));
            equip.setSfBonusStreak(Math.min(StarForceConfig.BONUS_TIME, equip.getSfBonusStreak() + 1));
            result = Result.FAIL_DOWN;
        } else {
            equip.setSfBonusStreak(Math.min(StarForceConfig.BONUS_TIME, equip.getSfBonusStreak() + 1));
            result = Result.FAIL_SAME;
        }

        log.info("[StarForce] item={} reqLevel={} superior={} old={} new={} result={} "
                        + "successRate={} destroyRate={} rand={} chanceTime={} streak={}",
                equip.getItemId(), reqLevel, superior, oldStar, equip.getStarForce(), result,
                successRate, destroyRate, rand, chanceTime, equip.getSfBonusStreak());
        return result;
    }

    /** 一体化入口：整额扣金币并强化，调用方释放装备锁后再刷新。 */
    public static Result apply(Client c, Equip equip, int statMode) {
        if (c == null || c.getPlayer() == null || equip == null) {
            log.warn("[StarForce] apply reject: null client/player/equip");
            return Result.INVALID;
        }
        final Character player = c.getPlayer();
        final int reqLevel = ItemInformationProvider.getInstance().getReqLevel(equip.getItemId());
        final boolean superior = ItemInformationProvider.getInstance().isSuperiorEquip(equip.getItemId());
        final int oldStar = equip.getStarForce();
        if (oldStar >= StarForceConfig.maxStar(reqLevel, superior) || oldStar >= StarForceConfig.MAX_STAR) {
            log.info("[StarForce] apply reject: max star player={} item={} star={}",
                    player.getName(), equip.getItemId(), oldStar);
            return Result.MAX_STAR;
        }

        final boolean addSuccess = statMode == MODE_ADD_SUCCESS || statMode == MODE_ADD_SUCCESS_PROTECT;
        final boolean noDamage = statMode == MODE_PROTECT || statMode == MODE_ADD_SUCCESS_PROTECT;
        final boolean safeguard = noDamage && StarForceConfig.canSafeguard(oldStar, superior);
        final long cost = StarForceConfig.mesoCost(reqLevel, oldStar, superior, safeguard);
        if (!player.trySpendForStarForce(cost)) {
            log.warn("[StarForce] apply reject: insufficient meso player={} need={} have={}",
                    player.getName(), cost, player.getMeso());
            return Result.INVALID;
        }
        log.info("[StarForce] consume meso player={} cost={}", player.getName(), cost);

        final Result result = toStarForce(equip, noDamage, addSuccess);
        log.info("[StarForce] apply done player={} item={} oldStar={} newStar={} result={}",
                player.getName(), equip.getItemId(), oldStar, equip.getStarForce(), result);
        return result;
    }
}
