package org.gms.net.netty;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import org.gms.net.packet.Packet;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ChannelOutboxTest {
    @Test void senderBatchesAndProtectsBytesUntilNormalClose() {
        var channel = new EmbeddedChannel();
        var box = new ChannelOutbox(channel);
        channel.pipeline().addLast(box);
        try {
            byte[] source = new byte[2];
            for (int i = 0; i < 300; i++) {
                source[0] = (byte) i;
                assertTrue(box.offer(() -> source));
            }
            box.finish();
            assertFalse(box.offer(() -> source));
            channel.runPendingTasks();
            for (int i = 0; i < 300; i++) {
                Packet packet = channel.readOutbound();
                assertNotNull(packet);
                byte[] first = packet.getBytes();
                first[0]++;
                assertEquals((byte) i, packet.getBytes()[0]);
            }
            assertEquals(3, box.stats().flushes());
            assertFalse(channel.isActive());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void lostWritabilityDoesNotBlockOtherRecipientsAndWakesOnlyOnce() {
        var slow = new EmbeddedChannel();
        var fast = new EmbeddedChannel();
        var a = new ChannelOutbox(slow);
        var b = new ChannelOutbox(fast);
        slow.pipeline().addLast(a);
        fast.pipeline().addLast(b);
        try {
            slow.unsafe().outboundBuffer().setUserDefinedWritability(1, false);
            slow.runPendingTasks();
            for (int i = 0; i < 40; i++) {
                var packet = ChannelOutbox.Frame.of(() -> new byte[20]);
                a.offer(packet);
                b.offer(packet);
            }
            fast.runPendingTasks();
            slow.runPendingTasks();
            assertEquals(40, b.stats().written());
            assertEquals(40, a.stats().queued());
            assertEquals(0, a.stats().written());
            slow.unsafe().outboundBuffer().setUserDefinedWritability(1, true);
            slow.runPendingTasks();
            slow.advanceTimeBy(6, TimeUnit.SECONDS);
            slow.runScheduledPendingTasks();
            assertTrue(slow.isActive());
            assertEquals(40, a.stats().written());
            assertEquals(1, a.stats().flushes());
        } finally {
            slow.finishAndReleaseAll();
            fast.finishAndReleaseAll();
        }
    }

    @Test void closeCannotHangWhenTheLastFlushNeverCompletesBelowHighWatermark() {
        var channel = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
                if (msg instanceof Packet) ctx.write(msg, promise);
                else io.netty.util.ReferenceCountUtil.release(msg); // 故意让最后的回执悬挂
            }
        });
        var box = new ChannelOutbox(channel);
        channel.pipeline().addLast(box);
        try {
            assertTrue(box.offer(() -> new byte[2]));
            box.finish();
            channel.runPendingTasks();
            assertTrue(channel.isWritable() && channel.isActive());
            channel.advanceTimeBy(6, TimeUnit.SECONDS);
            channel.runScheduledPendingTasks();
            channel.runPendingTasks();
            assertFalse(channel.isActive());
            assertTrue(box.stats().overloaded());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void sustainedStallOrEitherHardLimitClosesOnlyThisSession() {
        for (int mode = 0; mode < 3; mode++) {
            var channel = new EmbeddedChannel();
            var box = new ChannelOutbox(channel);
            channel.pipeline().addLast(box);
            try {
                channel.unsafe().outboundBuffer().setUserDefinedWritability(1, false);
                channel.runPendingTasks();
                int size = mode == 1 ? 32764 : 4;
                var frame = ChannelOutbox.Frame.of(() -> new byte[size]);
                if (mode == 0) {
                    box.offer(frame);
                    channel.advanceTimeBy(6, TimeUnit.SECONDS);
                    channel.runScheduledPendingTasks();
                } else {
                    int max = mode == 1 ? ChannelOutbox.MAX_BYTES / 32768 : ChannelOutbox.MAX_PACKETS;
                    for (int n = 0; n < max; n++) assertTrue(box.offer(frame));
                    assertFalse(box.offer(frame));
                }
                channel.runPendingTasks();
                assertFalse(channel.isActive());
                assertTrue(box.stats().overloaded());
                assertEquals(0, box.stats().queued());
                assertEquals(0, box.stats().bytes());
                assertTrue(box.stats().peakBytes() <= ChannelOutbox.MAX_BYTES);
            } finally {
                channel.finishAndReleaseAll();
            }
        }
    }
}
