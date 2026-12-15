package pt.ua.hipereats.adapters.out.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import pt.ua.hipereats.adapters.out.telemetry.MqttTelemetrySubscriber;

/** The database check of the platform health page, against a fake data source (HE-486). */
class PlatformComponentsAdapterTest {

    private static PlatformComponentsAdapter adapterOn(DataSource dataSource) {
        return new PlatformComponentsAdapter(
                dataSource, new StaticListableBeanFactory().getBeanProvider(MqttTelemetrySubscriber.class));
    }

    private static DataSource dataSourceWhoseConnectionIsValid(boolean valid) throws SQLException {
        Connection connection = mock(Connection.class);
        when(connection.isValid(anyInt())).thenReturn(valid);
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        return dataSource;
    }

    @Test
    void whenDatabaseAnswersTheCheck_thenItIsUp() throws SQLException {
        assertThat(adapterOn(dataSourceWhoseConnectionIsValid(true)).databaseUp())
                .isTrue();
    }

    @Test
    void whenDatabaseRejectsTheCheck_thenItIsDown() throws SQLException {
        assertThat(adapterOn(dataSourceWhoseConnectionIsValid(false)).databaseUp())
                .isFalse();
    }

    @Test
    void whenConnectionFailsWithAnUnexpectedError_thenItIsDownInsteadOfFailing() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new IllegalStateException("pool closed"));

        assertThat(adapterOn(dataSource).databaseUp()).isFalse();
    }

    @Test
    void whenDatabaseDoesNotAnswerInTime_thenItIsDownWithinTheLimit() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenAnswer(invocation -> {
            Thread.sleep(Duration.ofSeconds(30));
            return mock(Connection.class);
        });
        PlatformComponentsAdapter adapter = adapterOn(dataSource);

        assertTimeoutPreemptively(
                Duration.ofSeconds(10), () -> assertThat(adapter.databaseUp()).isFalse());
    }
}
