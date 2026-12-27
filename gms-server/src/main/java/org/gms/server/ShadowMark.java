package org.gms.server;

import org.gms.client.NightWalkerTraining;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.util.Randomizer;

import java.awt.Point;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/** 黑暗标记归本次施法者和怪物实例所有。投掷时刷新层数和期限，不重置下一次扣血。 */
final class ShadowMark {
    static final int ELEMENT = NightWalkerTraining.ELEMENT;
    private final VSkillExpansion.Session session;
    private final Map<Monster, Mark> marks = new ConcurrentHashMap<>();

    ShadowMark(VSkillExpansion.Session session) {
        this.session = session;
    }

    record Power(int level, int chance, int limit, int damage, int ignore) {}

    private record State(int stacks, Power power, long expires) {}

    private static final class Mark {
        volatile State state;
        long next;
        ScheduledFuture<?> task;
    }

    private Power power() {
        var owner = session.owner;
        int base = NightWalkerTraining.rank(owner, ELEMENT);
        if (base == 0) return null;
        int one = NightWalkerTraining.rank(owner, NightWalkerTraining.DARK_I);
        int two = NightWalkerTraining.rank(owner, NightWalkerTraining.DARK_II);
        int three = NightWalkerTraining.rank(owner, NightWalkerTraining.DARK_III);
        int extra = Integer.signum(one) + Integer.signum(two) + Integer.signum(three);
        return new Power(base, 20 + (one + 1) / 2 + (two + 1) / 2 + (three + 1) / 2, 2 + extra,
                50 + 3 * base + 4 * one + 5 * (two + three), (base + 2) / 3 + extra);
    }

    private boolean retains(Power used) {
        var actual = power();
        return actual != null && actual.level() >= used.level() && actual.limit() >= used.limit()
                && actual.ignore() >= used.ignore() && actual.damage() >= used.damage();
    }

    // 普通攻击持有其他锁时也会查询无视；读快照，不能反向等待召唤会话锁。
    private State current(Monster target) {
        if (target == null || marks.isEmpty()) return null;
        var mark = marks.get(target);
        if (mark == null) return null;
        State state = mark.state;
        return session.time() < state.expires() && retains(state.power()) ? state : null;
    }

    int stacks(Monster target) {
        State state = current(target);
        return state == null ? 0 : state.stacks();
    }

    int ignore(Monster target) {
        State state = current(target);
        return state == null ? 0 : state.stacks() * state.power().ignore();
    }

    void proc(Monster target) {
        if (!VSkillTimeline.present(session.map, target)) return;
        Power power = power();
        if (power == null || Randomizer.nextInt(10_000) >= power.chance() * 100) return;
        int count = Math.min(power.limit(), stacks(target) + 1);
        long now = session.time();
        var state = new State(count, power, now + 15_000);
        var mark = marks.get(target);
        if (mark != null && now < mark.state.expires() && retains(mark.state.power())) {
            mark.state = state;
            return;
        }
        if (mark != null && mark.task != null) mark.task.cancel(false);
        var created = new Mark();
        created.next = now + 1000;
        created.state = state;
        marks.put(target, created);
        created.task = TimerManager.getInstance().register(() -> tick(target, created), 1000, 1000);
    }

    private boolean live(Monster target, Mark mark) {
        return marks.get(target) == mark && session.present() && ShadowBat.nightWalker(session.owner)
                && retains(mark.state.power());
    }

    private boolean valid(Monster target, Mark mark) {
        return live(target, mark) && VSkillTimeline.present(session.map, target);
    }

    private void tick(Monster target, Mark mark) {
        synchronized (session) {
            if (marks.get(target) != mark) return;
            var state = mark.state;
            long now = session.time();
            // 固定速率定时器可能追赶多个旧回调。仅取最近已到的节拍，且该节拍必须在期限内。
            long due = mark.next + Math.max(0, now - mark.next) / 1000 * 1000;
            if (now >= due && due <= state.expires() && valid(target, mark)) {
                mark.next = due + 1000;
                var impact = new VSkillImpact(ELEMENT, state.power().damage(), state.stacks(), 1,
                        0, 0, true, false, Element.DARKNESS, mob -> mob == target, mob -> {});
                new VSkillHit(session.owner, session.map, state.power().level()).applySpecial(impact,
                        new Point(target.getPosition()), () -> live(target, mark), target);
            }
            if (!valid(target, mark) || now >= mark.state.expires()) {
                if (marks.remove(target, mark) && mark.task != null) mark.task.cancel(false);
            }
        }
    }

    void close() {
        for (var mark : marks.values()) if (mark.task != null) mark.task.cancel(false);
        marks.clear();
    }
}
