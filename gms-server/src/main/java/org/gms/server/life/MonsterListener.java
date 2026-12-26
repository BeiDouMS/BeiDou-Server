package org.gms.server.life;

import org.gms.client.Character;
import org.gms.config.DamageLinesConfig;

import java.util.Map;

public interface MonsterListener {

    void monsterKilled(int aniTime);

    /**
     * 野外 Boss 击杀回调（2026-12-07 新增，WildBossManager 用）。
     *
     * <p>默认空实现，兼容所有既有 MonsterListener（SpawnPoint、轮回石碑等）无需改动。
     * 与 {@link #monsterKilled(int)} 同时触发；{killer} 为伤害最高者（取不到时为最后击杀者），
     * {takenDamage} 是本次击杀各玩家的真实伤害快照（cid → damage），用于逐队员记录击杀贡献。
     *
     * <p>调用点：Monster.processMonsterKilled() 的 listener 循环（Monster.java:967-969）。
     */
    default void monsterKilledBy(Monster mob, Character killer, Map<Integer, Long> takenDamage) {
        // 默认空实现：非野外 Boss 的 listener 不关心击杀者明细
    }

    void monsterDamaged(Character from, int trueDmg);

    /** 只有实际单击扣血超出 int 时调用。旧监听器仍收到一次兼容回调。 */
    default void monsterDamaged64(Character from, long damage) {
        monsterDamaged(from, DamageLinesConfig.clampToInt(damage));
    }

    void monsterHealed(int trueHeal);
}
