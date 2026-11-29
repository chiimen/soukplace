package tn.soukplace;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.fail;

class PipelineFailureDemoTest {
    @Test
    void blocksArtifactArchivingWhenATestFails() {
        fail("DEMO: echec volontaire pour verifier le blocage du pipeline");
    }
}
