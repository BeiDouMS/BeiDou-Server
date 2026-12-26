package org.gms.service;

import org.gms.client.Character;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.Optional;

/** 五转施法和命中是已结算事件。特殊核心扩展可独立部署，不改变技能本身的结算。 */
public final class VCoreEvents {
    private static final Listener SPECIAL = new Listener(
            () -> Class.forName("org.gms.service.VCoreSpecial", false, VCoreEvents.class.getClassLoader()));

    private VCoreEvents() {}

    public static void skill(Character owner) {
        SPECIAL.skill(owner);
    }

    public static void attack(Character owner, Map<Integer, Integer> positiveLinesByOid) {
        SPECIAL.attack(owner, positiveLinesByOid);
    }

    @FunctionalInterface
    interface Extension {
        Class<?> load() throws ClassNotFoundException;
    }

    /** 只缓存成功解析或确实不存在的结果，不把签名、链接和执行错误当作未安装。 */
    static final class Listener {
        private record Methods(MethodHandle skill, MethodHandle attack) {}

        private final Extension extension;
        private volatile Optional<Methods> resolved;

        Listener(Extension extension) {
            this.extension = extension;
        }

        private synchronized Optional<Methods> bind() {
            if (resolved != null) return resolved;
            try {
                Class<?> type = extension.load();
                var lookup = MethodHandles.publicLookup();
                var skill = lookup.findStatic(type, "skill", MethodType.methodType(void.class, Character.class));
                var attack = lookup.findStatic(type, "attack", MethodType.methodType(void.class, Character.class, Map.class));
                resolved = Optional.of(new Methods(skill, attack));
            } catch (ClassNotFoundException absent) {
                resolved = Optional.empty();
            } catch (NoSuchMethodException | IllegalAccessException invalid) {
                throw new IllegalStateException(invalid);
            }
            return resolved;
        }

        // 监听器的类初始化与回调在发布完整签名后、锁外执行，普通攻击路径只读一次 volatile。
        private Optional<Methods> methods() {
            var methods = resolved;
            return methods != null ? methods : bind();
        }

        void skill(Character owner) {
            var methods = methods();
            if (methods.isEmpty()) return;
            try {
                methods.get().skill.invokeExact(owner);
            } catch (RuntimeException | Error failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException(failure);
            }
        }

        void attack(Character owner, Map<Integer, Integer> lines) {
            var methods = methods();
            if (methods.isEmpty()) return;
            try {
                methods.get().attack.invokeExact(owner, lines);
            } catch (RuntimeException | Error failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException(failure);
            }
        }
    }
}
