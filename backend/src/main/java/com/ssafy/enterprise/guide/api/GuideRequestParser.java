package com.ssafy.enterprise.guide.api;

import com.ssafy.enterprise.guide.ai.GuideGenerationException;
import com.ssafy.enterprise.guide.dto.GuideGenerationInput;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

/** Keeps this API's strict snake_case contract local, without changing other controllers' JSON settings. */
final class GuideRequestParser {

    private static final ObjectReader READER = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT, DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY,
                    DeserializationFeature.UNWRAP_SINGLE_VALUE_ARRAYS)
            .withCoercionConfig(LogicalType.Textual, config -> config
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build().readerFor(GuideGenerationInput.class);

    private GuideRequestParser() {
    }

    static GuideGenerationInput parse(String body) {
        try {
            if (body == null || body.isBlank()) throw new IllegalArgumentException("Empty request.");
            GuideGenerationInput input = READER.readValue(body);
            if (input == null) throw new IllegalArgumentException("Null request.");
            return input;
        }
        catch (RuntimeException exception) {
            // Parser diagnostics can include private request text; return only a fixed safe message.
            throw new GuideGenerationException("ERR_INVALID_INPUT", "Request must be a valid snake_case guide JSON without unknown or duplicate fields.");
        }
    }
}
