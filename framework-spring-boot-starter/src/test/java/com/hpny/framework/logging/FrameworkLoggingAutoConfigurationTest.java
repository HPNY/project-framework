package com.hpny.framework.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hpny.framework.autoconfigure.FrameworkLoggingAutoConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;

class FrameworkLoggingAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FrameworkLoggingAutoConfiguration.class))
            .withBean(ObjectMapper.class, ObjectMapper::new);

    private Logger configLogger;
    private ListAppender<ILoggingEvent> appender;
    private Level previousLevel;

    @BeforeEach
    void captureAutoConfigurationWarnings() {
        configLogger = (Logger) LoggerFactory.getLogger(FrameworkLoggingAutoConfiguration.class);
        previousLevel = configLogger.getLevel();
        configLogger.setLevel(Level.WARN);
        appender = new ListAppender<>();
        appender.start();
        configLogger.setAdditive(false);
        configLogger.addAppender(appender);
    }

    @AfterEach
    void releaseAutoConfigurationWarnings() {
        configLogger.detachAppender(appender);
        appender.stop();
        configLogger.setAdditive(true);
        configLogger.setLevel(previousLevel);
    }

    private ApplicationContextRunner runnerWithActiveProfiles(String... profiles) {
        ApplicationContextInitializer<ConfigurableApplicationContext> initializer =
                context -> context.getEnvironment().setActiveProfiles(profiles);
        return runner.withInitializer(initializer);
    }

    @Test
    void registersSanitizerAndAspectByDefault() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(LogSanitizer.class);
            assertThat(context).hasSingleBean(ApiLogAspect.class);
        });
    }

    @Test
    void disablesOnlyApiLogAspectWhenPropertyIsFalse() {
        runner.withPropertyValues("framework.logging.api.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(LogSanitizer.class);
                    assertThat(context).doesNotHaveBean(ApiLogAspect.class);
                });
    }

    @Test
    void yieldsToUserDefinedSanitizerAndAspect() {
        LogSanitizer customSanitizer = new LogSanitizer(new ObjectMapper(), 128, Collections.emptyList());
        ApiLogAspect customAspect = new ApiLogAspect(customSanitizer, new FrameworkLogProperties());
        runner.withBean(LogSanitizer.class, () -> customSanitizer)
                .withBean(ApiLogAspect.class, () -> customAspect)
                .run(context -> {
                    assertThat(context).hasSingleBean(LogSanitizer.class);
                    assertThat(context).hasSingleBean(ApiLogAspect.class);
                    assertThat(context.getBean(LogSanitizer.class)).isSameAs(customSanitizer);
                    assertThat(context.getBean(ApiLogAspect.class)).isSameAs(customAspect);
                });
    }

    @Test
    void enablesDebugRawKeysOnlyForDevAndLocalProfiles() {
        for (String profile : new String[]{"dev", "local"}) {
            appender.list.clear();
            runnerWithActiveProfiles(profile)
                    .withPropertyValues("framework.logging.api.debug-raw-keys= token ,note,token")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        ApiLogAspect aspect = context.getBean(ApiLogAspect.class);
                        assertThat(aspect.getDebugRawKeys()).containsExactlyInAnyOrder("token", "note");
                    });
            assertThat(appender.list).hasSize(1);
            ILoggingEvent event = appender.list.get(0);
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .contains("debug-raw-keys", "token", "note", "仅限本地调试", profile);
        }
    }

    @Test
    void enablesDebugRawKeysWhenDefaultProfileIsDevOrLocal() {
        for (String profile : new String[]{"dev", "local"}) {
            appender.list.clear();
            ApplicationContextInitializer<ConfigurableApplicationContext> initializer =
                    context -> context.getEnvironment().setDefaultProfiles(profile);
            runner.withInitializer(initializer)
                    .withPropertyValues("framework.logging.api.debug-raw-keys=token")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context.getBean(ApiLogAspect.class).getDebugRawKeys())
                                .containsExactly("token");
                    });
            assertThat(appender.list).hasSize(1);
            assertThat(appender.list.get(0).getFormattedMessage()).contains("仅限本地调试");
        }
    }

    @Test
    void ignoresDebugRawKeysForProdTestAndNoProfileAndLogsWarning() {
        ApplicationContextRunner[] runners = {
                runnerWithActiveProfiles("prod"),
                runnerWithActiveProfiles("test"),
                runner
        };
        for (ApplicationContextRunner contextRunner : runners) {
            appender.list.clear();
            contextRunner.withPropertyValues("framework.logging.api.debug-raw-keys=token,note")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        ApiLogAspect aspect = context.getBean(ApiLogAspect.class);
                        assertThat(aspect.getDebugRawKeys()).isEmpty();
                    });
            assertThat(appender.list).hasSize(1);
            ILoggingEvent event = appender.list.get(0);
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("已忽略", "token", "note");
            assertThat(event.getFormattedMessage()).doesNotContain("仅限本地调试");
        }
    }

    @Test
    void doesNotWarnWhenDebugRawKeysNotConfigured() {
        runnerWithActiveProfiles("dev").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ApiLogAspect.class).getDebugRawKeys()).isEmpty();
        });
        assertThat(appender.list).isEmpty();
    }
}
