package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.openai.responses.OpenAiResponsesChatModel;
import org.springframework.ai.openai.responses.OpenAiResponsesChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.dto.GuideAiResult;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput.CompanyReport;

@Service
@Profile("gms")
public class GuideGenerationService {

    private final OpenAiResponsesChatModel model;
    private final ObjectMapper mapper;
    private final LocalPdfLoader pdfLoader;
    private final String systemPrompt;
    private final int maxOutputTokens;
    private final String modelId;
    private final BeanOutputConverter<GuideAiResult> converter = new BeanOutputConverter<>(GuideAiResult.class);

    public GuideGenerationService(OpenAiResponsesChatModel model, ObjectMapper mapper, LocalPdfLoader pdfLoader,
                                  @Value("${guide.max-output-tokens:6000}") int maxOutputTokens,
                                  @Value("${spring.ai.openai.responses.model}") String modelId) throws IOException {
        this.model = model;
        this.mapper = mapper;
        this.pdfLoader = pdfLoader;
        this.maxOutputTokens = maxOutputTokens;
        this.modelId = modelId;
        this.systemPrompt = new ClassPathResource("prompts/guide-system.txt").getContentAsString(StandardCharsets.UTF_8);
    }

    public ObjectNode generate(GuideGenerationInput input) {
        validateInput(input);
        var pdf = pdfLoader.load(input.userDocument());
        var context = mapper.createObjectNode();
        context.put("schema_version", "guide-input-v4");
        context.put("target_role", input.targetRole());
        context.put("recommendation_basis", input.hasPosting() ? "POSTING" : "ROLE_ONLY");
        var document = context.putObject("user_document");
        document.put("file_ref", input.userDocument().fileRef());
        document.put("page_count", pdf.pageCount());
        if (input.userDocument().page() == null) document.putNull("target_page");
        else document.put("target_page", input.userDocument().page());
        context.set("company_report", input.hasCompanyReportText() ? mapper.valueToTree(input.companyReport()) : null);
        context.put("posting_text", input.postingText());
        context.put("posting_evidence_id", input.hasPosting() ? "P1" : null);

        var media = Media.builder().mimeType(MimeType.valueOf("application/pdf"))
                .data(pdf.bytes()).name(input.userDocument().fileName()).build();
        var userMessage = UserMessage.builder().text(mapper.writeValueAsString(context)).media(List.of(media)).build();
        var options = OpenAiResponsesChatOptions.builder().model(modelId).maxOutputTokens(maxOutputTokens)
                .outputSchema(converter.getJsonSchema()).build();
        long started = System.nanoTime();
        ChatResponse response;
        try {
            response = model.call(new Prompt(List.of(new SystemMessage(systemPrompt), userMessage), options));
        }
        catch (RuntimeException exception) {
            // Do not propagate SDK exceptions: they may contain the provider response body.
            StringBuilder types = new StringBuilder();
            for (Throwable cause = exception; cause != null && types.length() < 250; cause = cause.getCause()) {
                if (!types.isEmpty()) types.append(" -> ");
                types.append(cause.getClass().getSimpleName());
            }
            throw new GuideGenerationException("ERR_AI_UNAVAILABLE",
                    "GMS PDF request failed (" + types + "). Check model access and PDF support.");
        }
        GuideAiResult result;
        try {
            if (response == null || response.getResult() == null
                    || !"completed".equals(response.getMetadata().get("openai.responses.status"))) {
                throw new IllegalArgumentException("Incomplete AI response.");
            }
            result = GuideAiResultParser.parse(response.getResult().getOutput().getText());
            GuideResultValidator.validate(result, input, pdf.pageCount());
        }
        catch (GuideGenerationException exception) {
            throw exception;
        }
        catch (RuntimeException exception) {
            throw new GuideGenerationException("ERR_AI_INVALID_RESULT", "AI did not return a complete valid guide JSON.");
        }
        ObjectNode output = mapper.valueToTree(result);
        output.remove("documentEvidence");
        output.put("schemaVersion", "guide-response-v4");
        output.put("applicationId", input.applicationId());
        output.put("targetRole", input.targetRole());
        output.put("recommendationBasis", input.hasPosting() ? "POSTING" : "ROLE_ONLY");
        output.put("companyDataStatus", input.hasCompanyReportText() ? "AVAILABLE" : "NO_DATA");
        output.put("generatedAt", Instant.now().truncatedTo(ChronoUnit.SECONDS).toString());
        var generation = output.putObject("generation");
        generation.put("modelId", response.getMetadata().getModel());
        generation.put("promptVersion", "guide-prompt-v4");
        generation.put("providerResponseId", response.getMetadata().getId());
        generation.put("pdfSha256", pdf.sha256());
        generation.put("pdfPageCount", pdf.pageCount());
        generation.put("elapsedMillis", (System.nanoTime() - started) / 1_000_000);
        generation.put("inputTokens", response.getMetadata().getUsage().getPromptTokens());
        generation.put("outputTokens", response.getMetadata().getUsage().getCompletionTokens());
        generation.put("totalTokens", response.getMetadata().getUsage().getTotalTokens());
        generation.put("savedToDatabase", false);
        enrichEvidence(output, result, input);
        return output;
    }

    private void enrichEvidence(ObjectNode output, GuideAiResult result, GuideGenerationInput input) {
        Map<String, ObjectNode> catalogue = new HashMap<>();
        for (var evidence : result.documentEvidence()) {
            ObjectNode node = mapper.valueToTree(evidence);
            node.put("type", "DOCUMENT");
            node.put("documentId", input.userDocument().documentId());
            node.put("fileName", input.userDocument().fileName());
            node.put("validationStatus", "MODEL_REPORTED");
            catalogue.put(evidence.id(), node);
        }
        if (input.hasCompanyReportText()) {
            var report = input.companyReport();
            if (report.hasSummary()) {
                addReportEvidence(catalogue, CompanyReport.SUMMARY_ID, "summary", report.summary());
            }
            if (report.hasChangeSummary()) {
                addReportEvidence(catalogue, CompanyReport.CHANGE_SUMMARY_ID, "change_summary", report.changeSummary());
            }
        }
        if (input.hasPosting()) {
            var node = mapper.createObjectNode().put("id", "P1").put("type", "POSTING");
            node.put("applicationId", input.applicationId());
            node.put("quote", input.postingText());
            node.put("validationStatus", "INPUT_MATCHED");
            catalogue.put("P1", node);
        }
        for (String section : List.of("companyIssues", "recommendedExperiences", "interviewQuestions")) {
            for (var item : output.withArray(section)) {
                ArrayNode evidence = ((ObjectNode) item).putArray("evidence");
                for (String field : List.of("companyCitationIds", "documentCitationIds", "postingCitationIds", "answerCitationIds")) {
                    if (item.has(field)) {
                        for (var id : item.get(field)) evidence.add(catalogue.get(id.asString()));
                    }
                }
            }
        }
    }

    private void addReportEvidence(Map<String, ObjectNode> catalogue, String id, String sourceField, String quote) {
        var node = mapper.createObjectNode().put("id", id).put("type", "COMPANY");
        node.put("sourceTable", "company_sources");
        node.put("sourceField", sourceField);
        node.put("quote", quote);
        node.put("validationStatus", "INPUT_MATCHED");
        catalogue.put(id, node);
    }

    private static void validateInput(GuideGenerationInput input) {
        if (input == null || input.applicationId() == null || input.applicationId() <= 0
                || input.targetRole() == null || input.targetRole().isBlank() || input.userDocument() == null
                || input.userDocument().documentId() == null || input.userDocument().documentId() <= 0
                || input.userDocument().localFilePath() == null || input.userDocument().fileName() == null
                || !"F1".equals(input.userDocument().fileRef())
                || (input.userDocument().page() != null && input.userDocument().page() < 1)) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "Application, role and one local PDF with fileRef F1 are required.");
        }
        if (input.hasPosting() && input.postingText().strip().matches("(?is)^https?://\\S+$")) {
            throw new GuideGenerationException("ERR_POSTING_TEXT_REQUIRED", "Provide the posting body, not only its URL.");
        }
    }
}
