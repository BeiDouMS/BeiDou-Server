package org.gms.server.maps;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import org.gms.net.netty.ChannelOutbox;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.ToLongFunction;

import static org.gms.server.maps.MapleMapSustainedCombatTest.Metrics.percentiles;
import static org.junit.jupiter.api.Assertions.*;

/** 可选的逐次关联诊断。只传施法序号和本进程内计时，不比较不同 JVM 的绝对时钟。 */
final class SplitTiming {
    private record Sample(int index, long lag, long write, long reply) {}
    private record Pending(int index, long added) {}
    private final AtomicLongArray egress;
    private final List<Sample> slowest = new ArrayList<>();

    SplitTiming(int count) {
        egress = new AtomicLongArray(count);
    }

    // 非组队场景的血条发给施法者，入口跳过共享广播，仅匹配血条时读取同一批次的前序帧。
    final class Outbound extends ChannelOutboundHandlerAdapter {
        private final ConcurrentLinkedQueue<Pending> queue = new ConcurrentLinkedQueue<>();
        private int hp;

        void observe(Packet packet, int index) {
            if (isHp(packet)) {
                queue.add(new Pending(++hp % 3 == 0 ? index : -1, System.nanoTime()));
            }
        }

        private static boolean isHp(Packet packet) {
            byte[] data = packet.getBytes();
            return data.length == 7 && ((data[0] & 255) | (data[1] & 255) << 8) == SendOpcode.SHOW_MONSTER_HP.getValue();
        }

        @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
            // 保留原始私有回包，不能预先转成标记地图广播的 Frame，否则会改变发送窗口。
            if (!queue.isEmpty()) {
                if (msg instanceof ChannelOutbox.Batch batch) {
                    for (int i = 0; i < batch.count() && !queue.isEmpty(); i++) match(batch.packet(i), promise);
                } else if (msg instanceof Packet packet) {
                    match(packet, promise);
                }
            }
            ctx.write(msg, promise);
        }

        private void match(Packet packet, ChannelPromise promise) {
            if (!isHp(packet)) return;
            var next = queue.remove();
            if (next.index < 0) return;
            promise.addListener(done -> {
                if (done.isSuccess()) egress.set(next.index, Math.max(1L, System.nanoTime() - next.added));
            });
        }
    }

    private static long[] finished(AtomicLongArray values) throws InterruptedException {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        long[] result = new long[values.length()];
        for (int i = 0; i < result.length; i++) {
            while ((result[i] = values.get(i)) == 0) {
                if (System.nanoTime() >= deadline) throw new AssertionError("No write completion for cast " + i);
                Thread.sleep(2);
            }
        }
        return result;
    }

    // 按原计划的序号分段。等全部写完成和回包后再排序，保留跨窗口迟到及不足 30 秒的最后一段。
    static int boundary(int bucket, int players, int divisor, int count) {
        return (int) Math.min(count, Math.ceilDiv(30L * bucket * players, divisor));
    }

    static double p99(long[] values, int from, int to) {
        var copy = Arrays.copyOfRange(values, from, to);
        Arrays.sort(copy);
        return copy[copy.length - 1 - copy.length / 100] / 1e6;
    }

    private static void clientWindows(int players, int divisor, long[] lag, long[] writes,
                                      long[] reply, long[] planned) {
        for (int from = 0, bucket = 1; from < lag.length; bucket++) {
            int to = boundary(bucket, players, divisor, lag.length);
            if (to <= from) continue;
            System.out.printf(Locale.ROOT, "CLIENT_SLICE bucket=%d samples=%d lag99=%.3f write99=%.3f "
                            + "reply99=%.3f planned99=%.3f%n", bucket, to - from, p99(lag, from, to),
                    p99(writes, from, to), p99(reply, from, to), p99(planned, from, to));
            from = to;
        }
    }

    private static void serverWindows(int players, int divisor, long[] wait, long[] game, long[] out) {
        for (int from = 0, bucket = 1; from < wait.length; bucket++) {
            int to = boundary(bucket, players, divisor, wait.length);
            if (to <= from) continue;
            System.out.printf(Locale.ROOT, "SERVER_SLICE bucket=%d samples=%d wait99=%.3f cast99=%.3f "
                            + "out99=%.3f%n", bucket, to - from, p99(wait, from, to), p99(game, from, to),
                    p99(out, from, to));
            from = to;
        }
    }

    static void reportClient(long[] lag, AtomicLongArray replies, AtomicLongArray writes,
                             int players, int divisor) throws InterruptedException {
        int n = lag.length;
        var planned = new long[n];
        var sorted = new long[n];
        var flush = finished(writes);
        for (int i = 0; i < n; i++) {
            sorted[i] = replies.get(i);
            planned[i] = lag[i] + sorted[i];
        }
        clientWindows(players, divisor, lag, flush, sorted, planned);
        Arrays.sort(sorted);
        long cutoff = sorted[(int) Math.ceil(n * .99) - 1];
        System.out.println("CLIENT_TIMING " + percentiles("plannedReply", planned) + " " + percentiles("clientWrite", flush));
        for (int i = 0; i < n; i++) {
            if (replies.get(i) >= cutoff) {
                System.out.println("SAMPLE " + i + " " + lag[i] + " " + writes.get(i) + " " + replies.get(i));
            }
        }
    }

    void accept(String line) {
        String[] fields = line.split(" ");
        slowest.add(new Sample(Integer.parseInt(fields[1]), Long.parseLong(fields[2]),
                Long.parseLong(fields[3]), Long.parseLong(fields[4])));
    }

    private String metrics(String name, ToLongFunction<Sample> value) {
        return percentiles(name, slowest.stream().mapToLong(value).toArray());
    }

    void reportServer(long[] wait, long[] game, int players, int divisor) throws InterruptedException {
        assertFalse(slowest.isEmpty());
        var all = finished(egress);
        serverWindows(players, divisor, wait, game, all);
        System.out.println("SERVER_TIMING " + percentiles("egress", all));
        // 回包、调度等待、业务和本地写完成是重叠计时，不能用分位数相减估计传输时间。
        System.out.println("TAIL_TIMING samples=" + slowest.size()
                + " " + metrics("reply", Sample::reply)
                + " lagZero=" + slowest.stream().filter(sample -> sample.lag == 0).count()
                + " " + MapleMapSustainedCombatTest.Metrics.dispatchLag(slowest.stream().mapToLong(Sample::lag).toArray())
                + " " + metrics("clientWrite", Sample::write)
                + " " + metrics("workerWait", sample -> wait[sample.index])
                + " " + metrics("cast", sample -> game[sample.index])
                + " " + metrics("egress", sample -> egress.get(sample.index)));
    }
}
