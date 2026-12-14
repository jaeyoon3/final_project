package com.ssafy.enterprise.guide.persistence;

import java.time.ZoneOffset;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.ssafy.enterprise.guide.ai.GuideGenerationException;

/** Reads the saved snapshot; retrieval never calls the AI or loads the original PDF. */
@Service
@Profile("mysql")
public class GuideQueryService {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private final GuideMapper mapper;

    public GuideQueryService(GuideMapper mapper) {
        this.mapper = mapper;
    }

    public ObjectNode findById(Long guideId, long ownerId) {
        if (guideId == null || guideId <= 0) {
            throw new GuideGenerationException("ERR_INVALID_INPUT", "A positive guide_id is required.");
        }
        GuideRecord row;
        try {
            row = mapper.findByIdAndOwner(guideId, ownerId);
        }
        catch (DataAccessException exception) {
            throw new GuideGenerationException("ERR_DB_UNAVAILABLE", "Guide could not be read from the database.");
        }
        if (row == null) {
            throw new GuideGenerationException("ERR_NOT_FOUND", "Guide does not exist.");
        }
        try {
            if (!guideId.equals(row.getGuideId()) || row.getApplicationId() == null
                    || row.getApplicationId() <= 0 || row.getCreatedAt() == null
                    || row.getResultJson() == null) {
                throw new IllegalArgumentException("Invalid row metadata.");
            }
            var parsed = JSON.readTree(row.getResultJson());
            if (!(parsed instanceof ObjectNode result)) {
                throw new IllegalArgumentException("Stored guide must be a JSON object.");
            }
            // Row columns are authoritative; result_json intentionally omits guideId on insert.
            result.put("guideId", row.getGuideId());
            result.put("applicationId", row.getApplicationId());
            result.put("generatedAt", row.getCreatedAt().toInstant(ZoneOffset.UTC).toString());
            return result;
        }
        catch (RuntimeException exception) {
            // A TEXT column may contain malformed JSON. Never return its content in errors.
            throw new GuideGenerationException("ERR_INTERNAL_ERROR", "Stored guide could not be read.");
        }
    }
}
