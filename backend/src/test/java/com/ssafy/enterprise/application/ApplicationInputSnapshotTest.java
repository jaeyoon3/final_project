package com.ssafy.enterprise.application;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import static org.assertj.core.api.Assertions.assertThat;

class ApplicationInputSnapshotTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test void persistedBigintIdsCompareByExactValueAfterJsonRoundTrip() {
        var original = json.createObjectNode().put("applicationRevision", 1)
                .put("postingVersion", 1).put("roleName", "Backend")
                .put("companyAnalysisId", 5L).put("companySourceId", 42L)
                .put("selectedDocumentId", 21L).put("companyInputHash", "unchanged");
        original.putArray("documentIds").add(21L).add(9_007_199_254_740_991L);
        var persisted = (ObjectNode) json.readTree(json.writeValueAsString(original));
        assertThat(original.equals(persisted)).isFalse();
        assertThat(ApplicationService.sameInputSnapshot(original, persisted)).isTrue();
        assertThat(ApplicationService.sameInputSnapshot(persisted, original)).isTrue();
        assertThat(ApplicationService.sameInputSnapshot(original, persisted.deepCopy().put("applicationRevision", 2))).isFalse();
        assertThat(ApplicationService.sameInputSnapshot(original, persisted.deepCopy().put("companyInputHash", "changed"))).isFalse();
        assertThat(ApplicationService.sameInputSnapshot(original, persisted.deepCopy().put("selectedDocumentId", "21"))).isFalse();
        var changed = persisted.deepCopy();
        changed.withArray("documentIds").set(1, json.getNodeFactory().numberNode(9_007_199_254_740_990L));
        assertThat(ApplicationService.sameInputSnapshot(original, changed)).isFalse();
        changed = persisted.deepCopy();
        changed.remove("companySourceId");
        assertThat(ApplicationService.sameInputSnapshot(original, changed)).isFalse();
    }
}
