package com.ssafy.enterprise.guide.ai;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
class GuideDemoConfigurationTests {

    @Test
    void teamPreviewEnablesSavedGuidesWithSolAndIndependentCompanyModel() {
        new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().getPropertySources()
                        .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=team-dev,guide-api", "AI_MODEL=gpt-6-luna")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var env = context.getEnvironment();
                    assertThat(env.getActiveProfiles()).contains("team-dev", "guide-api", "gms", "mysql")
                            .doesNotContain("gms-guide-demo", "gms-smoke");
                    assertThat(env.getProperty("spring.ai.openai.chat.api")).isEqualTo("responses");
                    assertThat(env.getProperty("spring.ai.openai.responses.model")).isEqualTo("gpt-6.1-sol");
                    assertThat(env.getProperty("spring.ai.openai.max-retries")).isEqualTo("0");
                    assertThat(env.getProperty("guide.max-output-tokens")).isEqualTo("6000");
                });
    }

    @Test
    void httpProfileKeepsWebServerRunningAndEnablesPersistenceWithoutCliRunner() {
        new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().getPropertySources()
                        .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=guide-api")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getEnvironment().getProperty("spring.main.web-application-type")).isEqualTo("servlet");
                    assertThat(context.getEnvironment().getProperty("server.address")).isEqualTo("127.0.0.1");
                    assertThat(context.getEnvironment().getProperty("guide.persistence.enabled")).isEqualTo("true");
                    assertThat(context.getEnvironment().getProperty("spring.ai.openai.responses.timeout")).isEqualTo("120s");
                    assertThat(context.getEnvironment().getProperty("spring.ai.openai.timeout")).isEqualTo("20s");
                    assertThat(context.getEnvironment().getActiveProfiles()).contains("gms", "mysql").doesNotContain("gms-guide-demo");
                });
    }

    @Test
    void pdfDemoKeepsItsOwnTimeoutWhenGmsProfileIsIncluded() {
        new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().getPropertySources()
                        .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=gms-guide-demo")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getEnvironment().getProperty("spring.ai.openai.responses.timeout")).isEqualTo("120s");
                    assertThat(context.getEnvironment().getProperty("guide.max-output-tokens")).isEqualTo("6000");
                });
    }

    @Test
    void guideResponseTimeoutCanBeOverriddenWithoutIncreasingRetries() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=team-dev,guide-api", "GUIDE_RESPONSE_TIMEOUT=90s")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var env = context.getEnvironment();
                    assertThat(env.getProperty("spring.ai.openai.responses.timeout")).isEqualTo("90s");
                    assertThat(env.getProperty("spring.ai.openai.max-retries")).isEqualTo("0");
                });
    }
}
