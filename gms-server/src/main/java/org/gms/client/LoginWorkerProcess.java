package org.gms.client;

import org.gms.util.WindowsCpuAffinity;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** 每个游戏服实例只托管一个认证计算进程。请求编号和响应仅在本代管道内有效。 */
final class LoginWorkerProcess implements AutoCloseable {
    record Reply(boolean matched, long cpuNanos) {}
    private final int workers;
    private final Semaphore slots;
    private final ScheduledThreadPoolExecutor timer = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().inheritInheritableThreadLocals(false).daemon().name("083-auth-watch").factory());
    private final AtomicLong starts = new AtomicLong();
    private final AtomicLong replies = new AtomicLong();
    private volatile Session current;
    private boolean closed;
    private long lastAttempt;

    private final LoginCpuPlan cpu;
    private boolean lending;
    private boolean lent;
    private long lendFailures;

    synchronized long lendFailures() {
        return lendFailures;
    }

    LoginWorkerProcess(int workers) {
        this(workers, new LoginCpuPlan(0, 0));
    }

    LoginWorkerProcess(int workers, LoginCpuPlan cpu) {
        this.cpu = cpu;
        if (workers < 1 || workers > LoginWorker.MAX_WORKERS) throw new IllegalArgumentException();
        this.workers = workers;
        slots = new Semaphore(workers);
        timer.setRemoveOnCancelPolicy(true);
    }

    static ProcessBuilder builder(int workers) throws IOException {
        var java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java");
        List<String> command = new ArrayList<>(List.of(java.toString(), "-Xms16m", "-Xmx80m",
                "-XX:+UseSerialGC", "-XX:ActiveProcessorCount=" + workers,
                "-Djava.io.tmpdir=" + System.getProperty("java.io.tmpdir")));
        var location = LoginWorker.class.getProtectionDomain().getCodeSource().getLocation();
        try {
            if ("file".equals(location.getProtocol())) {
                command.addAll(List.of("-cp", Path.of(location.toURI()).toString(), LoginWorker.class.getName()));
            } else {
                // java -jar BeiDou.jar 的应用类在 BOOT-INF/classes，子进程只进入校验入口。
                var jar = Path.of(System.getProperty("java.class.path")).toAbsolutePath();
                if (!Files.isRegularFile(jar)) throw new IOException();
                command.addAll(List.of("-Dloader.main=" + LoginWorker.class.getName(), "-cp", jar.toString(),
                        "org.springframework.boot.loader.launch.PropertiesLauncher"));
            }
        } catch (URISyntaxException invalid) {
            throw new IOException(invalid);
        }
        command.add(Integer.toString(workers));
        var builder = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD);
        // 不传递数据库配置、测试库变量、JVM 注入参数或业务环境。
        builder.environment().keySet().removeIf(k -> !k.equalsIgnoreCase("SystemRoot")
                && !k.equalsIgnoreCase("TEMP") && !k.equalsIgnoreCase("TMP") && !k.equals("TMPDIR"));
        return builder;
    }

    // 与 acquire 共享短锁。检查名额后到达的新请求也要先在 acquire 归还借核，
    // 才能接触工作进程。未应答的管道请求和已取消但仍在计算的请求都不允许交接。
    synchronized boolean idleCoresLent() {
        return lent;
    }

    synchronized void lendIfIdle() {
        if (cpu.lend() == 0 || closed || lending || current == null || !current.alive()
                || slots.availablePermits() != workers || !current.pending.isEmpty()) return;
        lending = true;
        try {
            WindowsCpuAffinity.bind(current.process.toHandle(), cpu.worker() & ~cpu.lend());
            WindowsCpuAffinity.bind(ProcessHandle.current(), cpu.game() | cpu.lend());
            lent = true;
        } catch (RuntimeException failure) {
            // 已完成的请求不因空闲调度失败而改变结果。下一次请求仍须先恢复并验证原分配。
            lent = false;
            lendFailures++;
        }
    }

    private synchronized Session acquire() throws IOException {
        if (closed) throw new IOException();
        if (lending) {
            lent = false;
            // 工作进程异常退出也必须先收回游戏服的借核，再绑定替代进程。
            WindowsCpuAffinity.bind(ProcessHandle.current(), cpu.game());
            if (current != null && current.alive()) {
                WindowsCpuAffinity.bind(current.process.toHandle(), cpu.worker());
            }
            lending = false;
        }
        if (current != null && current.alive()) return current;
        if (current != null && current.process.isAlive()) throw new IOException();
        long now = System.nanoTime();
        if (lastAttempt != 0 && now - lastAttempt < TimeUnit.SECONDS.toNanos(2)) throw new IOException();
        lastAttempt = now;
        var launch = builder(workers);
        if (cpu.worker() != 0) launch.command().add(1, "-Dmaple.workerPrestart=true");
        Process child = launch.start();
        try {
            // 进程启动和重启都必须在发送首个请求前绑定并读回。
            if (cpu.worker() != 0) WindowsCpuAffinity.bind(child.toHandle(), cpu.worker());
            // 仅对明确划分计算区的直属子进程生效。读回调度状态失败时不接收首个请求。
            if (cpu.performance()) WindowsCpuAffinity.performance(child.toHandle());
            current = new Session(child);
        } catch (RuntimeException | Error failure) {
            child.destroyForcibly();
            try {
                if (!child.waitFor(5, TimeUnit.SECONDS)) failure.addSuppressed(new IOException());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                failure.addSuppressed(interrupted);
            }
            throw failure;
        }
        starts.incrementAndGet();
        return current;
    }

    void prepare() throws Exception {
        acquire().ready.get(15, TimeUnit.SECONDS);
    }

    Reply check(String password, String encoded, long remaining) throws Exception {
        return check(password, encoded, remaining, () -> false);
    }

    Reply check(String password, String encoded, long remaining,
                java.util.function.BooleanSupplier cancelled) throws Exception {
        if (remaining <= 0 || cancelled.getAsBoolean() || encoded.length() > 128 || password.length() > LoginWorker.MAX_BYTES
                || !slots.tryAcquire()) throw new IOException();
        long begin = System.nanoTime();
        try {
            var session = acquire();
            long deadline = begin + remaining;
            session.ready.get(Math.min(deadline - System.nanoTime(), TimeUnit.SECONDS.toNanos(15)), TimeUnit.NANOSECONDS);
            return session.request(password, encoded, deadline, cancelled);
        } finally {
            slots.release();
        }
    }

    long starts() { return starts.get(); }
    long replies() { return replies.get(); }
    long pid() {
        var active = current;
        return active != null && active.alive() ? active.process.pid() : -1;
    }

    @Override public synchronized void close() {
        closed = true;
        timer.shutdownNow();
        if (current == null) return;
        current.stop();
        try {
            current.process.waitFor(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private final class Session {
        final Process process;
        final DataOutputStream out;
        final CompletableFuture<Void> ready = new CompletableFuture<>();
        final AtomicBoolean stopped = new AtomicBoolean();
        final AtomicLong next = new AtomicLong();
        final ConcurrentHashMap<Long, CompletableFuture<Reply>> pending = new ConcurrentHashMap<>();

        Session(Process child) {
            process = child;
            out = new DataOutputStream(child.getOutputStream());
            var startup = timer.schedule(this::stop, 15, TimeUnit.SECONDS);
            ready.whenComplete((v, ex) -> startup.cancel(false));
            Thread.ofPlatform().inheritInheritableThreadLocals(false).daemon()
                    .name("083-auth-replies").start(this::read);
        }

        boolean alive() { return !stopped.get() && process.isAlive(); }

        Reply request(String password, String encoded, long deadline,
                      java.util.function.BooleanSupplier cancelled) throws Exception {
            long id = next.incrementAndGet();
            var response = new CompletableFuture<Reply>();
            byte[] bytes = password.getBytes(StandardCharsets.UTF_8);
            try {
                if (bytes.length > LoginWorker.MAX_BYTES) throw new IllegalArgumentException();
                synchronized (out) {
                    if (!alive() || cancelled.getAsBoolean() || deadline - System.nanoTime() <= 0) {
                        throw new IOException();
                    }
                    // 单项超时由父端拒绝。仅在管道未应答时终止本代进程。
                    var limit = timer.schedule(this::stop, 30, TimeUnit.SECONDS);
                    pending.put(id, response);
                    response.whenComplete((reply, error) -> {
                        limit.cancel(false);
                        pending.remove(id, response);
                    });
                    if (!alive()) {
                        response.completeExceptionally(new IOException());
                        throw new IOException();
                    }
                    try {
                        out.writeLong(id);
                        out.writeInt(bytes.length);
                        out.write(bytes);
                        out.writeUTF(encoded);
                        out.flush();
                    } catch (IOException error) {
                        stop();
                        throw error;
                    }
                }
            } finally {
                Arrays.fill(bytes, (byte) 0);
            }
            // 已发送的任务保留计算名额直到收到回复，外层 FutureTask 在调用方截止点独立返回。
            var reply = response.get(31, TimeUnit.SECONDS);
            // get 可能先于读取线程的 whenComplete 回调返回，确保最后一个等待者能准确判断空闲。
            pending.remove(id, response);
            if (cancelled.getAsBoolean() || deadline - System.nanoTime() <= 0) throw new IOException();
            return reply;
        }

        void read() {
            try (var input = new DataInputStream(process.getInputStream())) {
                if (input.readInt() != LoginWorker.MAGIC || input.readInt() != workers) return;
                ready.complete(null);
                while (alive()) {
                    long id = input.readLong();
                    int result = input.readByte();
                    long cpu = input.readLong();
                    var response = pending.get(id);
                    if (response == null || response.isDone() || result < -1 || result > 1) return;
                    if (result == -1) response.completeExceptionally(new IOException());
                    else {
                        replies.incrementAndGet();
                        response.complete(new Reply(result == 1, cpu));
                    }
                }
            } catch (IOException lost) {
                // EOF 或协议错误都由下面的统一失败路径处理。
            } finally {
                stop();
            }
        }

        void stop() {
            if (stopped.compareAndSet(false, true)) {
                ready.completeExceptionally(new IOException());
                pending.forEach((id, response) -> response.completeExceptionally(new IOException()));
                process.destroyForcibly();
            }
        }
    }
}
