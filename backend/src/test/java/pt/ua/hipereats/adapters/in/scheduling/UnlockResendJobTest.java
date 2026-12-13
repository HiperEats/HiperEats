package pt.ua.hipereats.adapters.in.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class UnlockResendJobTest {

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: each run of the job resends the unlock commands that are due")
    void whenTheJobRuns_thenTheDueCommandsAreResent() {
        AtomicInteger runs = new AtomicInteger();
        UnlockResendJob job = new UnlockResendJob(runs::incrementAndGet);

        job.run();

        assertThat(runs).hasValue(1);
    }
}
