package org.gms.server.maps;

import org.gms.client.LoginVerification;
import org.gms.util.WindowsCpuAffinity;

import java.util.Locale;

/** 只用于本机专属联测 JVM。认证结束后才能把空闲核分给游戏和负载端。 */
record SplitCpuPlan(Placement login, Placement combat, long authPid) {
    record Placement(long game, long auth, long client) {
        Placement {
            if (game == 0 || auth == 0 || client == 0
                    || (game & auth | game & client | auth & client) != 0) throw new IllegalArgumentException();
        }

        long total() {
            return game | auth | client;
        }

        void check(String phase, ProcessHandle worker, Process clientProcess) {
            long gameActual = WindowsCpuAffinity.current();
            long authActual = WindowsCpuAffinity.read(worker);
            long loadActual = WindowsCpuAffinity.read(clientProcess.toHandle());
            if (game != gameActual || auth != authActual || client != loadActual) throw new IllegalStateException();
            System.out.printf(Locale.ROOT, "CPU_PLACEMENT phase=%s gameMask=%d authMask=%d clientMask=%d workerPid=%d%n",
                    phase, gameActual, authActual, loadActual, worker.pid());
        }
    }

    private static void validate(Placement login, Placement combat) {
        if (login.total() != combat.total() || (login.game & ~combat.game) != 0
                || (login.client & ~combat.client) != 0) throw new IllegalArgumentException();
    }

    SplitCpuPlan {
        validate(login, combat);
    }

    private static long option(String name) {
        return WindowsCpuAffinity.parse(System.getProperty("maple." + name));
    }

    static SplitCpuPlan prepare(boolean enabled) {
        long game = option("gameCpuMask"), worker = option("loginCpuMask"), client = option("clientCpuMask");
        long nextGame = option("battleGameMask"), nextWorker = option("battleAuthMask"), nextClient = option("battleClientMask");
        if ((game | worker | client | nextGame | nextWorker | nextClient) == 0) return null;
        if (!enabled || !System.getProperty("maple.clientSsh", "").isEmpty()) throw new IllegalArgumentException();
        var initial = new Placement(game, worker, client);
        var next = new Placement(nextGame, nextWorker, nextClient);
        validate(initial, next);
        if ((initial.total() & ~WindowsCpuAffinity.current()) != 0) throw new IllegalArgumentException();
        long start = System.nanoTime();
        LoginVerification.prepareIsolated();
        var service = LoginVerification.serviceStats();
        if (service.pid() <= 0 || service.starts() != 1 || service.replies() != 0) throw new IllegalStateException();
        System.out.printf(Locale.ROOT, "CPU_PREPARE workerReadyMs=%.3f%n", (System.nanoTime() - start) / 1e6);
        return new SplitCpuPlan(initial, next, service.pid());
    }

    private ProcessHandle worker() {
        var service = LoginVerification.serviceStats();
        if (service.pid() != authPid || service.starts() != 1) throw new IllegalStateException();
        return ProcessHandle.of(authPid).orElseThrow();
    }

    void beforeLogin(Process child) {
        WindowsCpuAffinity.bind(child.toHandle(), login.client);
        login.check("LOGIN", worker(), child);
    }

    void beforeCombat(Process child, int players) {
        var stats = LoginVerification.stats();
        if (stats.queued() != 0 || stats.running() != 0 || stats.completed() != players
                || LoginVerification.serviceStats().replies() != players) throw new IllegalStateException();
        var process = worker();
        login.check("FIELD", process, child);
        WindowsCpuAffinity.bind(process, combat.auth);
        WindowsCpuAffinity.bind(ProcessHandle.current(), combat.game);
        WindowsCpuAffinity.bind(child.toHandle(), combat.client);
        combat.check("COMBAT", process, child);
    }

    void afterCombat(Process child) {
        combat.check("END", worker(), child);
    }
}
