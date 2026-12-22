package com.ssafy.enterprise.experience;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Model writes advice, not STAR facts. Every question must cite an exact confirmed answer substring. */
public record ConfirmedExperienceAdvice(
        @JsonProperty(required=true) List<Advice> experiences) {
    public record Advice(
            @JsonProperty(required=true) String experienceRef,
            @JsonProperty(required=true) String writingFocus,
            @JsonProperty(required=true) List<String> outline,
            @JsonProperty(required=true) List<String> additionalChecks,
            @JsonProperty(required=true) String contextType,
            @JsonProperty(required=true) String contextQuote,
            @JsonProperty(required=true) List<Question> questions) {}
    public record Question(
            @JsonProperty(required=true) String questionType,
            @JsonProperty(required=true) String question,
            @JsonProperty(required=true) String intent,
            @JsonProperty(required=true) String answerDirection,
            @JsonProperty(required=true) String followUpQuestion,
            @JsonProperty(required=true) String evidenceField,
            @JsonProperty(required=true) String evidenceQuote) {}
}
