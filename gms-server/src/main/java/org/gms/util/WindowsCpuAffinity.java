package org.gms.util;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.win32.StdCallLibrary;

/** Windows x64 单处理器组。仅在显式分配时加载本机接口，只允许本进程及直属子进程。 */
public final class WindowsCpuAffinity {
    private WindowsCpuAffinity() {}

    private interface Kernel extends StdCallLibrary {
        Kernel API = Native.load("kernel32", Kernel.class);
        short GetActiveProcessorGroupCount();
        Pointer OpenProcess(int access, boolean inherit, int id);
        boolean GetProcessAffinityMask(Pointer process, LongByReference active, LongByReference system);
        boolean SetProcessAffinityMask(Pointer process, long mask);
        boolean GetProcessInformation(Pointer handle, int kind, Pointer info, int size);
        boolean SetProcessInformation(Pointer handle, int kind, Pointer info, int size);
        boolean SetPriorityClass(Pointer handle, int priority);
        int GetPriorityClass(Pointer handle);
        boolean CloseHandle(Pointer handle);
    }

    public static long parse(String value) {
        if (value == null) return 0;
        if (!value.matches("[0-9a-fA-F]{1,16}")) throw new IllegalArgumentException();
        long bits = Long.parseUnsignedLong(value, 16);
        if (bits == 0) throw new IllegalArgumentException();
        return bits;
    }

    public static long current() {
        return access(ProcessHandle.current(), 0);
    }

    public static long bind(ProcessHandle process, long mask) {
        if (mask == 0) throw new IllegalArgumentException();
        return access(process, mask);
    }

    public static long read(ProcessHandle process) {
        return access(process, 0);
    }

    private static long access(ProcessHandle process, long mask) {
        return access(process, mask, false);
    }

    /** 仅供显式启用的专属负载 JVM 使用。退出时随进程撤销，不涉及系统电源方案。 */
    public static void performance(ProcessHandle process) {
        access(process, 0, true);
    }

    private static void applyPerformance(Pointer handle) {
        final int throttling = 4, executionSpeed = 1, aboveNormal = 0x8000;
        // PROCESS_POWER_THROTTLING_STATE 的三个 ULONG 为版本、管理位和状态位。
        // 只覆盖 EXECUTION_SPEED，保留原来的计时器及其他控制位。
        try (var info = new Memory(12)) {
            info.clear();
            info.setInt(0, 1);
            var api = Kernel.API;
            if (!api.GetProcessInformation(handle, throttling, info, 12)) throw new IllegalStateException();
            info.setInt(4, info.getInt(4) | executionSpeed);
            info.setInt(8, info.getInt(8) & ~executionSpeed);
            if (!api.SetProcessInformation(handle, throttling, info, 12)
                    || !api.SetPriorityClass(handle, aboveNormal)
                    || !api.GetProcessInformation(handle, throttling, info, 12)
                    || (info.getInt(4) & executionSpeed) == 0 || (info.getInt(8) & executionSpeed) != 0
                    || api.GetPriorityClass(handle) != aboveNormal) throw new IllegalStateException();
        }
    }

    private static long access(ProcessHandle process, long mask, boolean performance) {
        if (!System.getProperty("os.name").startsWith("Windows")
                || Native.POINTER_SIZE != 8 || Kernel.API.GetActiveProcessorGroupCount() != 1) {
            throw new UnsupportedOperationException();
        }
        var api = Kernel.API;
        // PROCESS_QUERY_INFORMATION 和可选的 PROCESS_SET_INFORMATION。核对归属后才调用设置。
        Pointer handle = api.OpenProcess(mask == 0 && !performance ? 0x400 : 0x600, false, Math.toIntExact(process.pid()));
        if (handle == null) throw new IllegalStateException();
        try {
            var self = ProcessHandle.current();
            if (!process.isAlive() || !process.equals(self) && !self.equals(process.parent().orElse(null))) {
                throw new IllegalArgumentException();
            }
            if (performance) applyPerformance(handle);
            var active = new LongByReference();
            var system = new LongByReference();
            if (!api.GetProcessAffinityMask(handle, active, system)) throw new IllegalStateException();
            if (mask != 0 && mask != active.getValue()) {
                if ((mask & ~system.getValue()) != 0) throw new IllegalArgumentException();
                if (!api.SetProcessAffinityMask(handle, mask)
                        || !api.GetProcessAffinityMask(handle, active, system)
                        || active.getValue() != mask) throw new IllegalStateException();
            }
            return active.getValue();
        } finally {
            api.CloseHandle(handle);
        }
    }
}
