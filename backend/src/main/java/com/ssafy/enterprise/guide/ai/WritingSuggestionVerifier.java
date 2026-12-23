package com.ssafy.enterprise.guide.ai;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import com.ssafy.enterprise.guide.dto.GuideAiResult;
import com.ssafy.enterprise.guide.dto.GuideAiResult.WritingSuggestion;

/** Check only the writing advice after generation. Extracted page text stays in this method's scope. */
final class WritingSuggestionVerifier {
    private static final Pattern SPACING = Pattern.compile("(?U)[\\s\\p{Cf}]+");
    private static final Pattern SAMPLE = Pattern.compile("가상사례|모두예시입니다|가상(?:의)?인물|"
            + "(?:모의|연습용|가상|샘플|예시용)(?:자기소개서|이력서|포트폴리오|지원서)|"
            + "(?i)(?:sample|mock|fictional)(?:resume|portfolio|coverletter)");
    private static final Pattern SAMPLE_FILE = Pattern.compile(
            "(?i)(^|[_. -])(example|mock|sample|예시|연습용|샘플|모의|가상)([_. -]|$)");
    private static final Pattern PERSONAL = Pattern.compile("(?U)(?:^|[\\s,])(?:저는|제가|저의|나는|내가|나의)\\b");
    private static final Pattern NUMBER = Pattern.compile(
            "[+-]?[0-9]+(?:,[0-9]{3})*(?:\\.[0-9]+)?(?:%p?|퍼센트|배|천|만|억|건|명|회|개월|개|ms|초|분|시간|일|년|원|GB|MB|TPS|QPS)?");
    private static final String LABEL = "[가상 사례]";

    record Checked(List<WritingSuggestion> suggestions, Set<String> citations, boolean sample) {}

    private WritingSuggestionVerifier() {}

    static Checked check(GuideAiResult guide, LocalPdfLoader.LoadedPdf pdf) {
        if (guide.writingSuggestions().isEmpty()) return new Checked(List.of(), Set.of(), false);
        var evidence = new HashMap<String, GuideAiResult.DocumentEvidence>();
        for (var item : guide.documentEvidence()) evidence.put(item.id(), item);
        var phrases = new HashMap<String, String>();
        for (var issue : guide.companyIssues()) phrases.put(issue.id(), issue.sourcePhrase());
        var suggestions = new ArrayList<WritingSuggestion>();
        var citations = new HashSet<String>();
        boolean sample = SAMPLE_FILE.matcher(pdf.fileName()).find();
        try (var file = Loader.loadPDF(pdf.bytes())) {
            var pages = new HashMap<Integer, String>();
            // The front page may carry a disclaimer that also applies to later cited pages.
            pages.put(1, text(file, 1, false));
            for (var item : guide.writingSuggestions()) {
                int page = evidence.get(item.documentCitationId()).page();
                if (!pages.containsKey(page)) pages.put(page, text(file, page, false));
            }
            sample |= pages.values().stream().anyMatch(page -> SAMPLE.matcher(page).find());
            var sorted = new HashMap<Integer, String>();
            for (var item : guide.writingSuggestions()) {
                var citation = evidence.get(item.documentCitationId());
                String quote = compact(citation.quote());
                if (quote.length() < 5) continue;
                int page = citation.page();
                if (!pages.get(page).contains(quote)) {
                    // Some PDF generators write text in drawing order instead of visual line order.
                    if (!sorted.containsKey(page)) sorted.put(page, text(file, page, true));
                    if (!sorted.get(page).contains(quote)) continue;
                }
                String sentence = item.suggestion().strip();
                String reason = item.reason().strip();
                // Product names in the verified issue may contain digits. This exception is
                // restricted to the feedback, never the applicant's proposed wording.
                String feedback = reason + " " + item.focus() + " " + item.nextStep();
                String phrase = phrases.get(item.companyIssueRef());
                if (phrase != null) feedback = feedback.replace(phrase, " ");
                var numbers = numbers(compact(sentence) + " " + compact(feedback));
                if (!numbers(quote).containsAll(numbers)) continue;
                if (sample) {
                    if (!numbers.isEmpty() || PERSONAL.matcher(sentence).find() || PERSONAL.matcher(feedback).find()) continue;
                    if (!sentence.startsWith(LABEL)) sentence = LABEL + " " + sentence;
                }
                citations.add(citation.id());
                suggestions.add(new WritingSuggestion(item.kind(), item.experienceRef(), citation.id(),
                        item.companyIssueRef(), item.focus(), sentence, reason, item.nextStep()));
            }
        } catch (IOException | RuntimeException unreadable) {
            // Keep the rest of the guide without presenting any unchecked advice or raw parser messages.
            return new Checked(List.of(), Set.of(), sample);
        }
        return new Checked(List.copyOf(suggestions), Set.copyOf(citations), sample);
    }

    private static String text(PDDocument document, int page, boolean sort) throws IOException {
        var stripper = new PDFTextStripper();
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        stripper.setSortByPosition(sort);
        return compact(stripper.getText(document));
    }

    private static String compact(String value) {
        return SPACING.matcher(Normalizer.normalize(value, Normalizer.Form.NFKC)).replaceAll("");
    }

    private static Set<String> numbers(String value) {
        var result = new HashSet<String>();
        var matcher = NUMBER.matcher(value);
        while (matcher.find()) result.add(matcher.group().replace(",", ""));
        return result;
    }
}
