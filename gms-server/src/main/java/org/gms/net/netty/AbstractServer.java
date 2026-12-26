package org.gms.net.netty;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;

import java.net.InetSocketAddress;

/** 游戏监听与已接入的子连接分离。只有世界/频道销毁时才释放事件循环。 */
public abstract class AbstractServer {
    private InetSocketAddress address;
    private final GameListenerControl control;
    final boolean login;
    private Channel listener;
    private EventLoopGroup parentGroup;
    private EventLoopGroup childGroup;

    AbstractServer(int port, boolean login) {
        this(new InetSocketAddress(port), login, GameListenerControl.live());
    }

    AbstractServer(InetSocketAddress address, boolean login, GameListenerControl control) {
        this.address = address;
        this.login = login;
        this.control = control;
    }

    public final void start() {
        control.register(this);
    }

    public final void stop() {
        control.remove(this);
    }

    abstract ChannelHandler initializer();

    boolean active() {
        return listener != null && listener.isActive();
    }

    InetSocketAddress localAddress() {
        return address;
    }

    /** 每个频道都有独立的连接组。保留运维显式设置，避免每组默认按 CPU 数量翻倍。 */
    public static int workerThreads() {
        return workerThreads(io.netty.util.NettyRuntime.availableProcessors(), Integer.getInteger("io.netty.eventLoopThreads", 0));
    }

    static int workerThreads(int processors, int configured) {
        return configured > 0 ? configured : Math.max(1, Math.min(processors, 8));
    }

    void bind() {
        if (active()) return;
        if (!login) ChannelPreparation.prepare();
        if (parentGroup == null) parentGroup = new NioEventLoopGroup(1);
        if (childGroup == null) childGroup = new NioEventLoopGroup(workerThreads());
        var result = new ServerBootstrap()
                .group(parentGroup, childGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(initializer())
                .bind(localAddress()).awaitUninterruptibly();
        if (!result.isSuccess()) throw new IllegalStateException(result.cause());
        listener = result.channel();
        // 端口 0 由系统首次分配，恢复时也必须重新绑定原端口。
        if (address.getPort() == 0) address = (InetSocketAddress) listener.localAddress();
    }

    void unbind() {
        if (listener == null) return;
        var result = listener.close().awaitUninterruptibly();
        if (!result.isSuccess()) throw new IllegalStateException(result.cause());
        listener = null;
    }

    void dispose() {
        try {
            unbind();
        } finally {
            if (parentGroup != null) parentGroup.shutdownGracefully();
            if (childGroup != null) childGroup.shutdownGracefully();
            parentGroup = null;
            childGroup = null;
        }
    }
}
