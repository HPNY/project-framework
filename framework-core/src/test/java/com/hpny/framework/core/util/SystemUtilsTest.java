package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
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
            assertTrue(ip.get().matches("\\d{1,3}(\\.\\d{1,3}){3}"), "应返回 IPv4 地址: " + ip.get());
        }
    }

    @Test
    void firstUsableIpv4SelectsFirstNonLoopbackIpv4Address() throws Exception {
        List<InetAddress> candidates = Arrays.asList(
                // IPv6 回环与普通 IPv6 地址应被跳过
                InetAddress.getByAddress(new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1}),
                InetAddress.getByAddress(new byte[]{(byte) 0xfe, (byte) 0x80, 0, 0, 0, 0, 0, 0,
                        0, 0, 0, 0, 0, 0, 0, 1}),
                // IPv4 回环（127.0.0.0/8）应被跳过
                InetAddress.getByAddress(new byte[]{127, 0, 0, 1}),
                InetAddress.getByAddress(new byte[]{(byte) 192, (byte) 168, 1, 20}),
                InetAddress.getByAddress(new byte[]{10, 0, 0, 1}));

        Optional<String> selected = SystemUtils.firstUsableIpv4(Collections.enumeration(candidates));

        assertEquals(Optional.of("192.168.1.20"), selected);
    }

    @Test
    void firstUsableIpv4ReturnsEmptyWhenNoCandidateIsUsable() throws Exception {
        List<InetAddress> candidates = Arrays.asList(
                InetAddress.getByAddress(new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1}),
                InetAddress.getByAddress(new byte[]{127, 0, 0, 1}),
                InetAddress.getByAddress(new byte[]{127, 5, 6, 7}));

        assertEquals(Optional.empty(), SystemUtils.firstUsableIpv4(Collections.enumeration(candidates)));
        assertEquals(Optional.empty(), SystemUtils.firstUsableIpv4(null));
    }
}
