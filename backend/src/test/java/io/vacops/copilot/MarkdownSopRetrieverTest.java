package io.vacops.copilot;

import static org.assertj.core.api.Assertions.assertThat;

import io.vacops.ports.SopSearchPort;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class MarkdownSopRetrieverTest {

    @Test
    void loadsRealSopsCorpusAndRanksRelevantProcedureFirst() {
        MarkdownSopRetriever retriever = new MarkdownSopRetriever(Path.of("../docs/sops"));
        assertThat(retriever.allDocuments()).hasSize(4);

        List<SopSearchPort.SopDocument> leakResults = retriever.search("rapid pressure rise leak Penning gauge", 2);
        assertThat(leakResults).isNotEmpty();
        assertThat(leakResults.getFirst().id()).isEqualTo("SOP-VAC-001");

        List<SopSearchPort.SopDocument> pumpResults = retriever.search("sputter ion pump trip HV cable", 2);
        assertThat(pumpResults).isNotEmpty();
        assertThat(pumpResults.getFirst().id()).isEqualTo("SOP-VAC-002");

        List<SopSearchPort.SopDocument> valveResults = retriever.search("sector valve interlock mismatch limit-switch", 2);
        assertThat(valveResults).isNotEmpty();
        assertThat(valveResults.getFirst().id()).isEqualTo("SOP-VAC-003");
    }
}
