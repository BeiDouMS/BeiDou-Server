package org.gms.server;

import org.gms.server.life.Element;
import org.gms.server.life.Monster;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** 只在服务端创建。一次攻击的面板系数、目标过滤和实际扣血回调，共用 VSkillHit 结算链。 */
record VSkillImpact(int id, int damage, int lines, int targets, int crit, int ignore, boolean noReflect,
                    boolean magic, Element element, Predicate<Monster> allowed, Consumer<Monster> landed) {
    VSkillImpact {
        if (damage <= 0 || lines < 1 || lines > 15 || targets < 1 || targets > 15) {
            throw new IllegalArgumentException(Integer.toString(id));
        }
        Objects.requireNonNull(element);
        Objects.requireNonNull(allowed);
        Objects.requireNonNull(landed);
    }

    boolean ignoresImmunity() {
        return id == 400031006 || id == 400041025 && crit == 100 && ignore == 100;
    }
}
