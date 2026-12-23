package com.ssafy.enterprise.company;

import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

// Explicit opt-in, one bounded pass per launch. No public endpoint or periodic timer.
@Component
@ConditionalOnProperty(name = "disclosure.backfill.enabled", havingValue = "true")
class DisclosureBackfillRunner {
    private static final System.Logger LOG = System.getLogger(DisclosureBackfillRunner.class.getName());
    private final Environment env;
    private final DisclosureDayArchive archive;
    private final DartCalendarClient dart;
    private final ObjectMapper json;
    private Thread worker;

    DisclosureBackfillRunner(Environment env, DisclosureDayArchive archive, DartCalendarClient dart, ObjectMapper json) {
        this.env = env;
        this.archive = archive;
        this.dart = dart;
        this.json = json;
    }

    @EventListener(ApplicationReadyEvent.class)
    synchronized void start() {
        if (worker == null) worker = Thread.ofVirtual().name("disclosure-backfill").start(this::run);
    }

    private void run() {
        try {
            var clock = Clock.system(ZoneId.of("Asia/Seoul"));
            var today = LocalDate.now(clock);
            var from = LocalDate.parse(env.getProperty("disclosure.backfill.from", today.minusDays(30).toString()));
            var plan = new DisclosureBackfill.Plan(from,
                    env.getProperty("disclosure.backfill.days", Integer.class, 30),
                    env.getProperty("disclosure.backfill.requests", Integer.class, 500),
                    env.getProperty("disclosure.backfill.refresh", Boolean.class, false));
            var key = env.getProperty("OPENDART_API_KEY", "").strip();
            if (key.isEmpty()) throw new IllegalArgumentException();
            String dir = env.getProperty("disclosure.backfill.seed", "").strip();
            DisclosureBackfill.Seed seed = dir.isBlank() ? ignored -> Optional.empty()
                    : new DisclosureDaySeed(Path.of(dir), json, clock);
            var result = new DisclosureBackfill(archive, dart, clock).run(plan, key, seed);
            LOG.log(System.Logger.Level.INFO, "Disclosure backfill " + result);
        } catch (Exception ex) {
            // Never print provider URLs, secrets or the contents of application configuration.
            LOG.log(System.Logger.Level.ERROR, "Disclosure backfill could not start " + ex.getClass().getSimpleName());
        }
    }

    @PreDestroy
    synchronized void stop() {
        if (worker != null) worker.interrupt();
    }
}
