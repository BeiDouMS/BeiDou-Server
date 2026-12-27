package org.gms.client;

import org.gms.util.WindowsCpuAffinity;

/** 启动时固定可分配范围。禁用时不调用任何本机接口。 */
record LoginCpuPlan(long game, long worker, long lend, boolean performance) {
    LoginCpuPlan(long game, long worker, long lend) {
        this(game, worker, lend, false);
    }

    LoginCpuPlan(long game, long worker) {
        this(game, worker, 0);
    }

    static LoginCpuPlan configured() {
        return new LoginCpuPlan(WindowsCpuAffinity.parse(System.getProperty("maple.gameCpuMask")),
                WindowsCpuAffinity.parse(System.getProperty("maple.loginCpuMask")),
                WindowsCpuAffinity.parse(System.getProperty("maple.loginLendMask")),
                Boolean.getBoolean("maple.loginPerformance"));
    }

    LoginCpuPlan {
        if (performance && worker == 0) throw new IllegalArgumentException();
        // 至少保留一颗认证核。未启用借用时沿用固定双分区。
        if (lend != 0 && ((lend & ~worker) != 0 || lend == worker)) throw new IllegalArgumentException();
        if ((game == 0) != (worker == 0) || (game & worker) != 0) throw new IllegalArgumentException();
    }

    void install(boolean isolated) {
        if (game == 0) return;
        if (!isolated || ((game | worker) & ~WindowsCpuAffinity.current()) != 0) {
            throw new IllegalArgumentException();
        }
        WindowsCpuAffinity.bind(ProcessHandle.current(), game);
    }

    int requestedWorkers(int configured) {
        if (worker == 0) return configured;
        int slots = Long.bitCount(worker);
        return configured > 0 ? Math.min(slots, configured) : slots;
    }
}
