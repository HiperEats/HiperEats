package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * AGENTS.md: the Stripe SDK is used only by the adapter in {@code adapters/out/payments}, so that the
 * business logic runs with a fake. No architecture library is in the build, so the sources are read.
 */
class StripeIsolationTest {

    private static final Path SOURCES = Path.of("src/main/java/pt/ua/hipereats");

    @Test
    @Requirement("HE-204")
    void whenTheSourcesAreRead_thenOnlyThePaymentsAdapterImportsTheStripeSdk() throws IOException {
        assertThat(SOURCES.resolve("adapters/out/payments/StripePaymentGateway.java"))
                .exists();

        List<String> importing = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                if (Files.readString(file).contains("import com.stripe.")) {
                    importing.add(file.toString().replace('\\', '/'));
                }
            }
        }
        assertThat(importing).isNotEmpty().allMatch(file -> file.contains("/adapters/out/payments/"));
    }
}
