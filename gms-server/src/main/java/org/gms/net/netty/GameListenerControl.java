package org.gms.net.netty;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 所有入口仅操作本进程已登记的游戏监听。启动、频道增减、手动切换和最终销毁共用一把锁。
 * 不读写账号、不触发存档、不关闭连接池、Spring 或游戏世界。
 */
public final class GameListenerControl {
    public enum State { RUNNING, STOPPED, PARTIAL, UNAVAILABLE }
    public record Status(State state, String revision, int active, int total) {}
    public static final class Conflict extends RuntimeException {}

    private static final GameListenerControl LIVE = new GameListenerControl();
    private final List<AbstractServer> listeners = new ArrayList<>();
    private boolean accepting = true;
    private String revision = UUID.randomUUID().toString();

    GameListenerControl() {}

    public static GameListenerControl live() {
        return LIVE;
    }

    synchronized void register(AbstractServer listener) {
        if (listeners.contains(listener)) throw new Conflict();
        try {
            // 停止监听后动态增加的频道也必须保持关闭。
            if (accepting) listener.bind();
            listeners.add(listener);
            revision = UUID.randomUUID().toString();
        } catch (RuntimeException e) {
            listener.dispose();
            throw e;
        }
    }

    synchronized void remove(AbstractServer listener) {
        if (!listeners.remove(listener)) return;
        revision = UUID.randomUUID().toString();
        if (listeners.isEmpty()) accepting = true;
        listener.dispose();
    }

    public synchronized Status status(int expectedChannels) {
        int active = 0;
        int logins = 0;
        for (var listener : listeners) {
            if (listener.active()) active++;
            if (listener.login) logins++;
        }
        int total = listeners.size();
        // 引擎未就绪、正在销毁或频道初始化缺失时，不能把残余监听当成可操作的完整服。
        boolean ready = expectedChannels > 0 && logins == 1 && total == expectedChannels + 1;
        State state = !ready ? State.UNAVAILABLE : active == total ? State.RUNNING
                : active == 0 ? State.STOPPED : State.PARTIAL;
        return new Status(state, revision, active, total);
    }

    public synchronized Status change(boolean start, String expectedRevision, int expectedChannels) {
        Status before = status(expectedChannels);
        State target = start ? State.RUNNING : State.STOPPED;
        if (!revision.equals(expectedRevision) || before.state() == State.UNAVAILABLE || before.state() == target) {
            throw new Conflict();
        }
        // 启动时先频道、最后登录；停止时先登录、再频道。失败时按反序撤回本次已完成的操作。
        var pending = listeners.stream().filter(listener -> listener.active() != start)
                .sorted(Comparator.comparing(listener -> listener.login == start)).toList();
        revision = UUID.randomUUID().toString();
        try {
            for (var listener : pending) {
                if (start) listener.bind();
                else listener.unbind();
            }
            Status result = status(expectedChannels);
            if (result.state() != target) throw new IllegalStateException();
            accepting = start;
            return result;
        } catch (RuntimeException failure) {
            for (var listener : pending.reversed()) {
                try {
                    if (listener.active() != start) continue;
                    if (start) listener.unbind();
                    else listener.bind();
                } catch (RuntimeException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
    }
}
