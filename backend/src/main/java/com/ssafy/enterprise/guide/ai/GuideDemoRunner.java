package com.ssafy.enterprise.guide.ai;

import java.nio.file.Files;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.DeserializationFeature;

import com.ssafy.enterprise.guide.dto.GuideGenerationInput;

@Component
@Profile("gms-guide-demo")
public class GuideDemoRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(GuideDemoRunner.class);
    private final GuideCreationService service;
    private final ObjectMapper mapper;
    private final ConfigurableApplicationContext context;
    private final Path inputPath;
    private final Path outputPath;

    public GuideDemoRunner(GuideCreationService service, ObjectMapper mapper,
                           ConfigurableApplicationContext context,
                           @Value("${guide.demo.input}") String input,
                           @Value("${guide.demo.output}") String output) {
        this.service = service;
        this.mapper = mapper;
        this.context = context;
        this.inputPath = Path.of(input);
        this.outputPath = Path.of(output);
    }

    @Override
    public void run(String... args) {
        try {
            GuideGenerationInput input = mapper.readerFor(GuideGenerationInput.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(inputPath.toFile());
            var output = service.create(input);
            Files.createDirectories(outputPath.toAbsolutePath().getParent());
            mapper.writerWithDefaultPrettyPrinter().writeValue(outputPath.toFile(), output);
            log.info("GMS PDF guide generated: issues={}, experiences={}, questions={}. Result saved to {}",
                    output.get("companyIssues").size(), output.get("recommendedExperiences").size(),
                    output.get("interviewQuestions").size(), outputPath);
        }
        catch (GuideGenerationException exception) {
            throw new IllegalStateException(exception.code() + ": " + exception.getMessage());
        }
        catch (Exception exception) {
            throw new IllegalStateException("Local guide input/output failed. Check the configured JSON and output paths.");
        }
        SpringApplication.exit(context, () -> 0);
    }
}
