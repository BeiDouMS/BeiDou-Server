package org.gms.client;

import org.gms.util.WindowsCpuAffinity;

/** 启动时固定可分配范围。禁用时不调用任何本机接口。 */
record LoginCpuPlan(long game, long worker) {
    static LoginCpuPlan configured() {
        return new LoginCpuPlan(WindowsCpuAffinity.parse(System.getProperty("maple.gameCpuMask")),
                WindowsCpuAffinity.parse(System.getProperty("maple.loginCpuMask")));
    }

    LoginCpuPlan {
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
