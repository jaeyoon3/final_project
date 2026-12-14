package com.ssafy.enterprise.guide.ai;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
class GuideDemoConfigurationTests {

    @Test
    void pdfDemoKeepsItsOwnTimeoutWhenGmsProfileIsIncluded() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=gms-guide-demo")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getEnvironment().getProperty("spring.ai.openai.responses.timeout")).isEqualTo("60s");
                    assertThat(context.getEnvironment().getProperty("guide.max-output-tokens")).isEqualTo("6000");
                });
    }
}
