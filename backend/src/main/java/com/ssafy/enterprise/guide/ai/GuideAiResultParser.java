package com.ssafy.enterprise.guide.ai;

import com.ssafy.enterprise.guide.dto.GuideAiResult;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

/** Parse model output strictly; do not silently repair or coerce an invalid result. */
final class GuideAiResultParser {

    private static final ObjectReader READER = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT,
                    DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY,
                    DeserializationFeature.UNWRAP_SINGLE_VALUE_ARRAYS)
            .withCoercionConfig(LogicalType.Textual, config -> config
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build().readerFor(GuideAiResult.class);

    private GuideAiResultParser() {
    }

    static GuideAiResult parse(String content) {
        try {
            if (content == null || content.isBlank()) {
                throw new IllegalArgumentException("Empty response.");
            }
            GuideAiResult result = READER.readValue(content);
            if (result == null) throw new IllegalArgumentException("Null result.");
            return result;
        }
        catch (RuntimeException exception) {
            // Parser exceptions may contain parts of the private model response.
            throw new GuideGenerationException("ERR_AI_INVALID_RESULT", "AI result is not a complete, strictly typed guide JSON.");
        }
    }
}
