package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SystemUtilsTest {

    @Test
    void reportsProcessId() {
        // 与 JDK 自身的进程句柄保持一致
        assertEquals(ProcessHandle.current().pid(), SystemUtils.pid());
        assertTrue(SystemUtils.pid() > 0);
    }

    @Test
    void reportsJvmAndOsInfo() {
        assertEquals(System.getProperty("java.version"), SystemUtils.javaVersion());
        assertEquals(System.getProperty("java.vm.name"), SystemUtils.jvmName());
        assertEquals(System.getProperty("os.name"), SystemUtils.osName());
        assertEquals(System.getProperty("os.arch"), SystemUtils.osArch());
    }

    @Test
    void reportsProcessorCount() {
        assertEquals(Runtime.getRuntime().availableProcessors(), SystemUtils.availableProcessors());
        assertTrue(SystemUtils.availableProcessors() > 0);
    }

    @Test
    void heapNumbersAreConsistent() {
        assertTrue(SystemUtils.maxHeapBytes() > 0);
        assertTrue(SystemUtils.totalHeapBytes() > 0);
        assertTrue(SystemUtils.usedHeapBytes() >= 0);
        // 占用量不可能超过当前已分配量
        assertTrue(SystemUtils.usedHeapBytes() <= SystemUtils.totalHeapBytes());
    }

    @Test
    void uptimeIsPositiveAndStartIsInThePast() {
        assertTrue(SystemUtils.uptimeMillis() > 0);

        Instant startedAt = SystemUtils.startedAt();
        assertNotNull(startedAt);
        assertFalse(startedAt.isAfter(Instant.now()), "启动时刻不应晚于当前时间");
        // 启动时刻 + 运行时长 应约等于当前时刻（允许 5 秒抖动）
        long driftMillis = Math.abs(Duration.between(startedAt, Instant.now()).toMillis()
                - SystemUtils.uptimeMillis());
        assertTrue(driftMillis < 5_000, "启动时刻与运行时长不自洽，偏差 " + driftMillis + " ms");
    }

    @Test
    void localIpNeverThrowsAndNeverReturnsLoopback() {
        // 容器/无网络环境下可能为空，但不能抛异常，也不能返回回环地址
        Optional<String> ip = SystemUtils.localIp();
        assertNotNull(ip);
        if (ip.isPresent()) {
            assertFalse(ip.get().startsWith("127."), "不应返回回环地址: " + ip.get());
        }
    }
}
