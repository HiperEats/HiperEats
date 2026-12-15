package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.domain.account.Role;

/**
 * The rules of use on the whole application and a real PostgreSQL (HE-483): a change is stored, so that it
 * survives a restart, and every change is kept with its time. The database is shared, so each test starts and
 * ends without changes.
 */
@IntegrationTest
class RulesOfUseIT {

    @Autowired
    private RestTestClient client;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TestAccounts accounts;

    private JdbcClient jdbc;
    private String chainManagerToken;

    @BeforeEach
    void startWithoutChanges() {
        jdbc = JdbcClient.create(dataSource);
        jdbc.sql("DELETE FROM rules_of_use").update();
        chainManagerToken = accounts.tokenOf(
                accounts.create("chain-manager-" + UUID.randomUUID() + "@example.test", Role.CHAIN_MANAGER));
    }

    @AfterEach
    void endWithoutChanges() {
        jdbc.sql("DELETE FROM rules_of_use").update();
    }

    private void change(int minutes, int percent) {
        client.put()
                .uri("/api/v1/rules")
                .header("Authorization", "Bearer " + chainManagerToken)
                .body(Map.of("reservationValidityMinutes", minutes, "lowBatteryAlertLevelPercent", percent))
                .exchange()
                .expectStatus()
                .isOk();
    }

    @Test
    @Requirement("HE-483")
    @DisplayName("BR5, BR8: a change of the rules is stored in the database")
    void whenTheChainManagerChangesTheRules_thenTheChangeIsStored() {
        change(10, 20);

        assertThat(jdbc.sql("SELECT reservation_validity_minutes, low_battery_alert_level_percent FROM rules_of_use")
                        .query((rs, row) -> rs.getInt(1) + "/" + rs.getInt(2))
                        .list())
                .containsExactly("10/20");
    }

    @Test
    @Requirement("HE-483")
    void whenTheRulesAreChangedTwice_thenBothChangesAreKeptAndTheLastOneIsRead() {
        change(10, 20);
        change(30, 25);

        assertThat(jdbc.sql("SELECT count(*) FROM rules_of_use")
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
        client.get()
                .uri("/api/v1/rules")
                .header("Authorization", "Bearer " + chainManagerToken)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.reservationValidityMinutes")
                .isEqualTo(30)
                .jsonPath("$.lowBatteryAlertLevelPercent")
                .isEqualTo(25);
    }

    @Test
    @Requirement("HE-483")
    void whenTheDatabaseRefusesValuesOutsideTheLimits_thenNoRowIsStored() {
        client.put()
                .uri("/api/v1/rules")
                .header("Authorization", "Bearer " + chainManagerToken)
                .body(Map.of("reservationValidityMinutes", 61, "lowBatteryAlertLevelPercent", 15))
                .exchange()
                .expectStatus()
                .isBadRequest();

        assertThat(jdbc.sql("SELECT count(*) FROM rules_of_use")
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    @Requirement("HE-483")
    @DisplayName(
            "BR5, BR8: a fractional value, even one a double rounds to a whole number, is refused, not cut, and the rules stay")
    void whenAValueHasADecimalPart_then400AndTheRulesStayTheSame() {
        change(10, 20);

        for (String body : new String[] {
            "{\"reservationValidityMinutes\": 60.9, \"lowBatteryAlertLevelPercent\": 99.9}",
            "{\"reservationValidityMinutes\": 30.5, \"lowBatteryAlertLevelPercent\": 20}",
            "{\"reservationValidityMinutes\": 30, \"lowBatteryAlertLevelPercent\": 20.5}",
            // fractional, but the same double as the whole number next to it
            "{\"reservationValidityMinutes\": 60.000000000000001, \"lowBatteryAlertLevelPercent\": 20}",
            "{\"reservationValidityMinutes\": 30, \"lowBatteryAlertLevelPercent\": 20.000000000000001}"
        }) {
            client.put()
                    .uri("/api/v1/rules")
                    .header("Authorization", "Bearer " + chainManagerToken)
                    .header("Content-Type", "application/json")
                    .body(body)
                    .exchange()
                    .expectStatus()
                    .isBadRequest();
        }

        assertThat(jdbc.sql("SELECT count(*) FROM rules_of_use")
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
        client.get()
                .uri("/api/v1/rules")
                .header("Authorization", "Bearer " + chainManagerToken)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.reservationValidityMinutes")
                .isEqualTo(10)
                .jsonPath("$.lowBatteryAlertLevelPercent")
                .isEqualTo(20);
    }
}
