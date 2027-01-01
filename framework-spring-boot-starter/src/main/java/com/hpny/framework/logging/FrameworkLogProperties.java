package com.hpny.framework.logging;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 日志配置，前缀 {@code framework.logging}。
 */
@ConfigurationProperties(prefix = "framework.logging")
public class FrameworkLogProperties {

    private final Api api = new Api();
    private final TraceId traceId = new TraceId();

    public Api getApi() {
        return api;
    }

    public TraceId getTraceId() {
        return traceId;
    }

    public static class Api {
        private boolean enabled = true;
        private boolean logArgs = true;
        private boolean logResult = true;
        private int maxPayloadLength = 2048;
        private List<String> extraSensitiveKeys = new ArrayList<>();
        private List<String> debugRawKeys = new ArrayList<>();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isLogArgs() {
            return logArgs;
        }

        public void setLogArgs(boolean logArgs) {
            this.logArgs = logArgs;
        }

        public boolean isLogResult() {
            return logResult;
        }

        public void setLogResult(boolean logResult) {
            this.logResult = logResult;
        }

        public int getMaxPayloadLength() {
            return maxPayloadLength;
        }

        public void setMaxPayloadLength(int maxPayloadLength) {
            this.maxPayloadLength = maxPayloadLength;
        }

        public List<String> getExtraSensitiveKeys() {
            return extraSensitiveKeys;
        }

        public void setExtraSensitiveKeys(List<String> extraSensitiveKeys) {
            this.extraSensitiveKeys = extraSensitiveKeys;
        }

        /**
         * 对应配置 {@code framework.logging.api.debug-raw-keys}：受控明文调试字段名白名单，
         * 仅在 dev/local profile 下生效；默认空，配置值会去除首尾空白、忽略空项并去重。
         */
        public List<String> getDebugRawKeys() {
            return debugRawKeys;
        }

        public void setDebugRawKeys(List<String> debugRawKeys) {
            this.debugRawKeys = new ArrayList<>(DebugRawKeysPolicy.normalize(debugRawKeys));
        }
    }

    public static class TraceId {
        private boolean enabled = true;
        private String headerName = "X-Request-Id";
        private String mdcKey = "traceId";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getHeaderName() {
            return headerName;
        }

        public void setHeaderName(String headerName) {
            this.headerName = headerName;
        }

        public String getMdcKey() {
            return mdcKey;
        }

        public void setMdcKey(String mdcKey) {
            this.mdcKey = mdcKey;
        }
    }
}
