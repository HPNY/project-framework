package com.hpny.framework.core.util;

import java.lang.management.ManagementFactory;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Optional;

/**
 * 运行环境与系统信息。
 *
 * <p>用于健康检查端点、诊断日志、排障时快速确认运行环境（JDK 版本、堆占用、容器内的本机 IP 等）。
 * 全部基于 JDK 自带的 {@code Runtime} 与 {@code java.lang.management}，无额外依赖。</p>
 *
 * <p>本类的价值不是"有多少个方法"，而是<b>把散落在各处的排障样板收拢到一处</b>：
 * 容器里 {@link InetAddress#getLocalHost()} 经常解析失败或返回回环地址，
 * {@link #localIp()} 已经处理了这种情形。</p>
 */
public final class SystemUtils {

    private SystemUtils() {
    }

    /**
     * 当前进程 PID。
     *
     * @return 进程号
     */
    public static long pid() {
        return ProcessHandle.current().pid();
    }

    /**
     * JDK 版本，例如 {@code 17.0.20.1}。
     *
     * @return 版本字符串；属性缺失时可能为 {@code null}
     */
    public static String javaVersion() {
        return System.getProperty("java.version");
    }

    /**
     * JVM 实现名称，例如 {@code OpenJDK 64-Bit Server VM}。
     *
     * @return JVM 名称；属性缺失时可能为 {@code null}
     */
    public static String jvmName() {
        return System.getProperty("java.vm.name");
    }

    /**
     * 操作系统名称，例如 {@code Windows 11} 或 {@code Linux}。
     *
     * @return 操作系统名称；属性缺失时可能为 {@code null}
     */
    public static String osName() {
        return System.getProperty("os.name");
    }

    /**
     * 操作系统架构，例如 {@code amd64} 或 {@code aarch64}。
     *
     * @return 架构名称；属性缺失时可能为 {@code null}
     */
    public static String osArch() {
        return System.getProperty("os.arch");
    }

    /**
     * JVM 可用处理器数，容器内通常已被 cgroup 限制。
     *
     * @return 可用处理器数
     */
    public static int availableProcessors() {
        return Runtime.getRuntime().availableProcessors();
    }

    /**
     * JVM 可使用的最大堆字节数（{@code -Xmx}）。
     *
     * @return 最大堆字节数
     */
    public static long maxHeapBytes() {
        return Runtime.getRuntime().maxMemory();
    }

    /**
     * JVM 当前已分配的堆字节数。
     *
     * @return 已分配堆字节数
     */
    public static long totalHeapBytes() {
        return Runtime.getRuntime().totalMemory();
    }

    /**
     * 当前堆占用量（已分配减去空闲）。
     *
     * <p>取的是瞬时快照，不代表峰值；本方法<b>不会</b>触发 GC。</p>
     *
     * @return 堆占用字节数
     */
    public static long usedHeapBytes() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    /**
     * JVM 已运行时长。
     *
     * @return 已运行的毫秒数
     */
    public static long uptimeMillis() {
        return ManagementFactory.getRuntimeMXBean().getUptime();
    }

    /**
     * JVM 启动时刻。
     *
     * @return 启动时间
     */
    public static Instant startedAt() {
        return Instant.now().minusMillis(uptimeMillis());
    }

    /**
     * 本机 IP，优先取第一个非回环的 IPv4 地址。
     *
     * <p>容器或某些网络环境下 {@link InetAddress#getLocalHost()} 会解析失败或返回回环地址，
     * 因此这里在失败时会退化为遍历网卡；两者都拿不到时返回 {@link Optional#empty()}，
     * 而不是抛异常——本机 IP 只是诊断信息，不该让整个健康检查失败。</p>
     *
     * @return 本机 IPv4 地址；无法确定时为空
     */
    public static Optional<String> localIp() {
        try {
            Optional<String> local = firstUsableIpv4(Collections.enumeration(
                    Collections.singletonList(InetAddress.getLocalHost())));
            if (local.isPresent()) {
                return local;
            }
        } catch (UnknownHostException ignored) {
            // 容器里很常见，转到网卡遍历
        }
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                if (networkInterface.isLoopback() || !networkInterface.isUp()) {
                    continue;
                }
                Optional<String> address = firstUsableIpv4(networkInterface.getInetAddresses());
                if (address.isPresent()) {
                    return address;
                }
            }
        } catch (SocketException ignored) {
            // 拿不到网卡信息，交给调用方按"未知"处理
        }
        return Optional.empty();
    }

    /**
     * 从候选地址中选出第一个非回环的 IPv4 地址。
     *
     * <p>纯解析逻辑，拆成包内方法便于单元测试覆盖 IPv6、回环地址与无可用地址等场景。</p>
     *
     * @param addresses 候选地址枚举，可为 {@code null}
     * @return 第一个可用 IPv4 地址；没有可用地址时为空
     */
    static Optional<String> firstUsableIpv4(Enumeration<InetAddress> addresses) {
        while (addresses != null && addresses.hasMoreElements()) {
            InetAddress address = addresses.nextElement();
            if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                return Optional.of(address.getHostAddress());
            }
        }
        return Optional.empty();
    }
}
