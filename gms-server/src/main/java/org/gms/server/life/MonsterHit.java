package org.gms.server.life;

/**
 * 在本次扣血的同步点生成。damage 为本次真实扣血，不含溢出或触发自爆时怪物自行损失的余血。
 * accepted 仅兼容旧地图布尔入口（包括 MISS、扎昆手臂保护等不扣血的情况）。
 */
public record MonsterHit(long damage, boolean killed, boolean accepted) {
    public static final MonsterHit NONE = new MonsterHit(0, false, false);
    public static final MonsterHit BLOCKED = new MonsterHit(0, false, true);

    public static MonsterHit applied(long damage, boolean killed) {
        return damage > 0 ? new MonsterHit(damage, killed, true) : BLOCKED;
    }
}
