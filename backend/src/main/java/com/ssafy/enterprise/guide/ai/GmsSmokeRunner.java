package com.ssafy.enterprise.guide.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("gms-smoke")
public class GmsSmokeRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(GmsSmokeRunner.class);

    private final GmsConnectionService connectionService;
    private final ConfigurableApplicationContext context;

    public GmsSmokeRunner(GmsConnectionService connectionService, ConfigurableApplicationContext context) {
        this.connectionService = connectionService;
        this.context = context;
    }

    @Override
    public void run(String... args) {
        try {
            String answer = connectionService.checkConnection();
            if (!"GMS_OK".equals(answer)) {
                throw new IllegalStateException("Unexpected connection check response.");
            }
        }
        catch (RuntimeException exception) {
            // Do not log provider response bodies or credentials on a failed check.
            throw new IllegalStateException(
                    "GMS connection check failed. Check GMS_KEY, model access and network connectivity.");
        }
        log.info("GMS connection check succeeded: GMS_OK");
        SpringApplication.exit(context, () -> 0);
    }
}
