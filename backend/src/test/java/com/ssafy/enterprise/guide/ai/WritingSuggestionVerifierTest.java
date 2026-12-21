package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ssafy.enterprise.guide.dto.GuideAiResult;
import com.ssafy.enterprise.guide.dto.GuideAiResult.DocumentEvidence;
import com.ssafy.enterprise.guide.dto.GuideAiResult.WritingKind;
import com.ssafy.enterprise.guide.dto.GuideAiResult.WritingSuggestion;

import static org.assertj.core.api.Assertions.assertThat;

class WritingSuggestionVerifierTest {
    private static final String QUOTE = "Reduced latency from 180ms to 72ms.";

    @Test
    void checksTheCitedPageNotJustTheDocumentAndIgnoresLayoutSpacing() throws IOException {
        var pdf = document("Portfolio", QUOTE);
        var item = suggestion("응답 시간 180ms에서 72ms로 단축");
        var verified = WritingSuggestionVerifier.check(guide("Reduced latency\nfrom 180ms to 72ms.", 2, item), pdf);
        assertThat(verified.suggestions()).containsExactly(item);
        assertThat(verified.citations()).containsExactly("D1");
        assertThat(WritingSuggestionVerifier.check(guide(QUOTE, 1, item), pdf).suggestions()).isEmpty();
        assertThat(WritingSuggestionVerifier.check(guide("Rewrote API", 2, item), pdf).suggestions()).isEmpty();
    }

    @Test
    void excludesUncitedNumbersIncludingPercentagesCalculatedByTheModel() throws IOException {
        var pdf = document(QUOTE);
        for (var text : List.of("응답 시간 60% 개선", "응답 시간 72% 개선", "서비스 72개 개선", "응답 시간 7ms로 단축")) {
            var result = WritingSuggestionVerifier.check(guide(QUOTE, 1, suggestion(text)), pdf);
            assertThat(result.suggestions()).isEmpty();
        }
    }

    @Test
    void respectsTheFirstPageSampleNoticeForEveryPage() throws IOException {
        var pdf = document("Sample portfolio", QUOTE);
        var safe = WritingSuggestionVerifier.check(guide(QUOTE, 2, suggestion("응답 시간 최적화 사례")), pdf);
        assertThat(safe.sample()).isTrue();
        assertThat(safe.suggestions().getFirst().suggestion()).startsWith("[가상 사례]");
        for (var claim : List.of("저는 응답 시간을 개선했습니다.", "응답 시간 72ms 기록")) {
            assertThat(WritingSuggestionVerifier.check(guide(QUOTE, 2, suggestion(claim)), pdf).suggestions()).isEmpty();
        }
    }

    private static LocalPdfLoader.LoadedPdf document(String... pages) throws IOException {
        return new LocalPdfLoader.LoadedPdf(GuideTestPdf.withText(pages), "fixture", pages.length, "portfolio.pdf");
    }

    private static WritingSuggestion suggestion(String text) {
        return new WritingSuggestion(WritingKind.RESUME, "E1", "D1", text, "공고의 서비스 성능 개선 요건과 연결합니다.");
    }

    private static GuideAiResult guide(String quote, int page, WritingSuggestion item) {
        return new GuideAiResult("guide-result-v4", List.of(), List.of(), List.of(), List.of(item),
                List.of(), List.of(new DocumentEvidence("D1", "F1", page, quote)));
    }
}
