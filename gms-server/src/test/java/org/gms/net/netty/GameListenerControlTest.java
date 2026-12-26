package org.gms.net.netty;

import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.gms.net.netty.GameListenerControl.State.*;
import static org.junit.jupiter.api.Assertions.*;

class GameListenerControlTest {
    @Test void channelWorkersRespectCpuLimitAndExplicitNettyOverride() {
        assertEquals(1, AbstractServer.workerThreads(1, 0));
        assertEquals(4, AbstractServer.workerThreads(4, 0));
        assertEquals(8, AbstractServer.workerThreads(10, 0));
        assertEquals(8, AbstractServer.workerThreads(24, -1));
        assertEquals(12, AbstractServer.workerThreads(24, 12));
    }

    private final GameListenerControl control = new GameListenerControl();
    private final List<String> actions = new ArrayList<>();

    private final class FakeListener extends AbstractServer {
        private final String name;
        private boolean open;
        private boolean failOpen;
        private boolean failClose;

        FakeListener(String name, boolean login) {
            super(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), login, GameListenerControlTest.this.control);
            this.name = name;
            start();
        }

        @Override ChannelHandler initializer() { throw new AssertionError(); }
        @Override boolean active() { return open; }
        @Override void bind() {
            actions.add("+" + name);
            if (failOpen) throw new IllegalStateException();
            open = true;
        }
        @Override void unbind() {
            actions.add("-" + name);
            if (failClose) throw new IllegalStateException();
            open = false;
        }
    }

    @Test
    void startupMismatchAndStaleRequestsDoNotTouchListeners() {
        var login = new FakeListener("login", true);
        var missing = control.status(1);
        assertEquals(UNAVAILABLE, missing.state());
        assertThrows(GameListenerControl.Conflict.class, () -> control.change(false, missing.revision(), 1));
        var channel = new FakeListener("a", false);
        var running = control.status(1);
        assertEquals(RUNNING, running.state());
        assertThrows(GameListenerControl.Conflict.class, () -> control.change(false, missing.revision(), 1));
        assertThrows(GameListenerControl.Conflict.class, () -> control.change(true, running.revision(), 1));
        actions.clear();
        var stopped = control.change(false, running.revision(), 1);
        assertEquals(STOPPED, stopped.state());
        assertEquals(List.of("-login", "-a"), actions);
        assertThrows(GameListenerControl.Conflict.class, () -> control.change(true, running.revision(), 1));
        var extra = new FakeListener("b", false);
        assertFalse(extra.active());
        var changed = control.status(2);
        assertEquals(0, changed.active());
        assertNotEquals(stopped.revision(), changed.revision());
        actions.clear();
        assertEquals(RUNNING, control.change(true, changed.revision(), 2).state());
        assertEquals(List.of("+a", "+b", "+login"), actions);
        login.stop();
        channel.stop();
        extra.stop();
        assertEquals(UNAVAILABLE, control.status(0).state());
    }

    @Test
    void failedBindRollsBackAndFailedRollbackCanBeRecovered() {
        var login = new FakeListener("login", true);
        var channel = new FakeListener("channel", false);
        var stopped = control.change(false, control.status(1).revision(), 1);
        login.failOpen = true;
        assertThrows(IllegalStateException.class, () -> control.change(true, stopped.revision(), 1));
        var restored = control.status(1);
        assertEquals(STOPPED, restored.state());
        assertNotEquals(stopped.revision(), restored.revision());
        channel.failClose = true;
        assertThrows(IllegalStateException.class, () -> control.change(true, restored.revision(), 1));
        var partial = control.status(1);
        assertEquals(PARTIAL, partial.state());
        assertEquals(1, partial.active());
        login.failOpen = channel.failClose = false;
        assertEquals(RUNNING, control.change(true, partial.revision(), 1).state());
    }

    @Test
    void simultaneousOperatorsCanOnlyConsumeOneRevisionOnce() throws Exception {
        new FakeListener("login", true);
        new FakeListener("channel", false);
        var current = control.status(1);
        var gate = new CountDownLatch(1);
        Callable<Boolean> stop = () -> {
            gate.await();
            try {
                control.change(false, current.revision(), 1);
                return true;
            } catch (GameListenerControl.Conflict expected) {
                return false;
            }
        };
        try (var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = tasks.submit(stop);
            var second = tasks.submit(stop);
            gate.countDown();
            assertNotEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        }
        assertEquals(STOPPED, control.status(1).state());
    }

    @Test
    void pausingParentSocketPreservesAcceptedConnectionsAndCanResume() throws IOException {
        // 独立控制器、回环随机端口、纯回声处理器，不加载游戏、连接数据库或接触正式监听。
        new FakeListener("channel", false);
        var listener = new AbstractServer(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), true, control) {
            @Override ChannelHandler initializer() {
                return new ChannelInboundHandlerAdapter() {
                    @Override public void channelRead(ChannelHandlerContext ctx, Object bytes) {
                        ctx.writeAndFlush(bytes);
                    }
                };
            }
        };
        listener.start();
        try (var client = new Socket()) {
            var original = listener.localAddress();
            client.connect(original, 2000);
            echo(client, 1);
            var stopped = control.change(false, control.status(1).revision(), 1);
            assertFalse(listener.active());
            echo(client, 2);
            assertEquals(RUNNING, control.change(true, stopped.revision(), 1).state());
            assertEquals(original, listener.localAddress());
            try (var next = new Socket()) {
                next.connect(original, 2000);
                echo(next, 3);
                echo(client, 4);
            }
        } finally {
            listener.stop();
        }
    }

    private static void echo(Socket socket, int value) throws IOException {
        socket.setSoTimeout(3000);
        socket.getOutputStream().write(value);
        assertEquals(value, socket.getInputStream().read());
    }
}
