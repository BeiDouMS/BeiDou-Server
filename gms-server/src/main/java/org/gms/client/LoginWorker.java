package org.gms.client;

import org.gms.util.BCrypt;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 只读写父进程的私有管道。不启动游戏、Spring、网络监听或数据库。 */
public final class LoginWorker {
    static final int MAGIC = 0x4c570001;
    static final int MAX_BYTES = 4096;
    static final int MAX_WORKERS = 20;
    private static final ThreadMXBean CPU = ManagementFactory.getThreadMXBean();

    private LoginWorker() {}

    public static void main(String[] args) throws IOException {
        int workers = Integer.parseInt(args[0]);
        if (workers < 1 || workers > MAX_WORKERS) throw new IllegalArgumentException();
        var pool = new ThreadPoolExecutor(workers, workers, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(workers), Thread.ofPlatform().daemon().name("083-auth-", 0).factory());
        var input = new DataInputStream(System.in);
        var output = new DataOutputStream(new java.io.FileOutputStream(java.io.FileDescriptor.out));
        try {
            // 同一批请求到达前就创建计算线程。就绪回执不包含额外的校验或模拟登录。
            if (Boolean.getBoolean("maple.workerPrestart") && pool.prestartAllCoreThreads() != workers) {
                throw new IOException();
            }
            output.writeInt(MAGIC);
            output.writeInt(workers);
            output.flush();
            for (;;) {
                long id;
                try {
                    id = input.readLong();
                } catch (EOFException closed) {
                    return;
                }
                int size = input.readInt();
                if (id < 1 || size < 0 || size > MAX_BYTES) throw new IOException();
                byte[] password = new byte[size];
                boolean submitted = false;
                try {
                    input.readFully(password);
                    String encoded = input.readUTF();
                    if (encoded.length() > 128) throw new IOException();
                    pool.execute(() -> check(output, id, password, encoded));
                    submitted = true;
                } finally {
                    if (!submitted) Arrays.fill(password, (byte) 0);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static void check(DataOutputStream output, long id, byte[] password, String encoded) {
        long cpu = -1;
        int result = -1;
        try {
            long before = CPU.isCurrentThreadCpuTimeSupported() ? CPU.getCurrentThreadCpuTime() : -1;
            result = BCrypt.checkpw(password, encoded) ? 1 : 0;
            if (before >= 0) cpu = CPU.getCurrentThreadCpuTime() - before;
        } catch (RuntimeException invalid) {
            result = -1;
        } finally {
            Arrays.fill(password, (byte) 0);
        }
        try {
            synchronized (output) {
                output.writeLong(id);
                output.writeByte(result);
                output.writeLong(cpu);
                output.flush();
            }
        } catch (IOException closed) {
            // 响应边界不再可信，父进程把本代所有未完成请求判为不可用。
            Runtime.getRuntime().halt(1);
        }
    }
}
