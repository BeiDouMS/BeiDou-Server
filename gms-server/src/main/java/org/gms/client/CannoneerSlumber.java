package org.gms.client;

import org.gms.client.status.MonsterStatus;
import org.gms.client.status.MonsterStatusEffect;
import org.gms.constants.string.CharsetConstants;
import org.gms.server.life.Monster;

import java.util.Map;
import java.util.ResourceBundle;
import java.util.concurrent.ThreadLocalRandom;

/** 5311004 沉睡。只在角色当前实例内保存开关，和学会即生效的三项面板被动无关。 */
public final class CannoneerSlumber {
    public static final int SKILL = 5311004;

    private volatile boolean enabled;

    // 直接用当前连接的语言查现有资源，避免服务启动早期初始化的空消息源原样返回键名。
    public static String notice(int language, boolean enabled) {
        var locale = CharsetConstants.getLanguageLocale(language);
        return ResourceBundle.getBundle("i18n.message", locale)
                .getString(enabled ? "Cannoneer.slumber.enabled" : "Cannoneer.slumber.disabled");
    }

    public synchronized boolean toggle() {
        return enabled = !enabled;
    }

    public synchronized void clear() {
        enabled = false;
    }

    public void onHit(Character source, Monster monster) {
        if (!enabled || !monster.isAlive() || !source.isAlive()) return;
        Skill skill = SkillFactory.getSkill(SKILL);
        int rank = CannoneerSkillUse.level(source, skill, false);
        apply(source, monster, skill, rank, ThreadLocalRandom.current().nextInt(100));
    }

    // 一次有效命中每个目标仅掷一次，不按弹丸数或额外伤害行数放大概率。
    boolean apply(Character source, Monster monster, Skill skill, int rank, int roll) {
        if (!enabled || rank <= 0 || rank > 15 || roll >= 40 + rank) return false;
        var status = new MonsterStatusEffect(Map.of(MonsterStatus.SPEED, -6 * rank), skill, null, false);
        return monster.applyStatus(source, status, false, 5000L);
    }

    public static boolean permitsBossSlow(MonsterStatusEffect effect) {
        return effect != null && effect.getSkill() != null && effect.getSkill().getId() == SKILL
                && effect.getStati().size() == 1
                && effect.getStati().getOrDefault(MonsterStatus.SPEED, 0) < 0;
    }
}
