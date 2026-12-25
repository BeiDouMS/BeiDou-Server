package org.gms.net.netty;

import io.netty.channel.Channel;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 贯穿一个频道的监听生命周期。按连接而非在线角色统计，覆盖准入、换线、
 * 从玩家列表移除后仍在执行的存档。仅永久销毁频道时关闭，临时停监听不触发。
 */
final class ChannelSessions {
    private final Map<ChannelIngress, Channel> open = new IdentityHashMap<>();
    private final CompletableFuture<Void> drained = new CompletableFuture<>();
    private volatile boolean closing;

    synchronized boolean register(ChannelIngress input, Channel channel) {
        if (closing) return false;
        open.put(input, channel);
        return true;
    }

    synchronized void finished(ChannelIngress input) {
        open.remove(input);
        if (closing && open.isEmpty()) drained.complete(null);
    }

    boolean closing() {
        return closing;
    }

    /** 不在事件循环或本频道消费者中等待自己，不持有会话集合的锁等待 JDBC。 */
    void closeAndAwait(long timeout, TimeUnit unit) {
        Map<ChannelIngress, Channel> current;
        synchronized (this) {
            for (var entry : open.entrySet()) {
                if (entry.getKey().isConsumer() || entry.getValue().eventLoop().inEventLoop()) {
                    throw new IllegalStateException();
                }
            }
            closing = true;
            if (open.isEmpty()) drained.complete(null);
            current = new IdentityHashMap<>(open);
        }
        current.forEach((input, channel) -> {
            input.stopAccepting();
            channel.close();
        });
        try {
            drained.get(timeout, unit);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        } catch (ExecutionException | TimeoutException incomplete) {
            // 保持拒绝新连接，保留玩家、地图和服务。原有业务收尾后允许再次关服。
            throw new IllegalStateException(incomplete);
        }
    }
}
