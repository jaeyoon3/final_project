package com.ssafy.enterprise.guide.ai;

import com.ssafy.enterprise.guide.dto.GuideAiResult;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

/** Parse model output strictly; do not silently repair or coerce an invalid result. */
final class GuideAiResultParser {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT,
                    DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY,
                    DeserializationFeature.UNWRAP_SINGLE_VALUE_ARRAYS)
            .withCoercionConfig(LogicalType.Enum, config -> config
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail))
            .withCoercionConfig(LogicalType.Textual, config -> config
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build();

    private GuideAiResultParser() {
    }

    static GuideAiResult parse(String content) {
        try {
            if (content == null || content.isBlank()) {
                throw new IllegalArgumentException("Empty response.");
            }
            if (!(JSON.readTree(content) instanceof ObjectNode node)) throw new IllegalArgumentException("Invalid result.");
            // Guides created before writing suggestions used the same v4 contract. Only omission is compatible.
            if (!node.has("writingSuggestions")) node.putArray("writingSuggestions");
            return JSON.treeToValue(node, GuideAiResult.class);
        }
        catch (RuntimeException exception) {
            // Parser exceptions may contain parts of the private model response.
            throw new GuideGenerationException("ERR_AI_INVALID_RESULT", "AI result is not a complete, strictly typed guide JSON.");
        }
    }
}
