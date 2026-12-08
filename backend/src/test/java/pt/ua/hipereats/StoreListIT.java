package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.Arrays;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.domain.account.Role;

/** {@code GET /api/v1/stores} with the real database (HE-267: the stores of the account form). */
@IntegrationTest
class StoreListIT {

    @Autowired
    private RestTestClient client;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private DataSource dataSource;

    @Test
    @Requirement("HE-35")
    void whenTheAdminAsksForTheStores_thenEveryStoreIsListedInOrderOfName() {
        testAccounts.deleteAll();
        String token = testAccounts.tokenOf(testAccounts.create("sofia@example.test", Role.ADMIN));
        FleetTestData fleet = new FleetTestData(dataSource);
        long zeta = fleet.createStore("ZZ store " + FleetTestData.uniqueCode(), 10);
        long alpha = fleet.createStore("AA store " + FleetTestData.uniqueCode(), 10);

        StoreBody[] stores = client.get()
                .uri("/api/v1/stores")
                .header("Authorization", "Bearer " + token)
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(StoreBody[].class)
                .getResponseBody();

        List<Long> ids = Arrays.stream(stores).map(StoreBody::id).toList();
        assertThat(ids).contains(alpha, zeta);
        assertThat(ids.indexOf(alpha)).isLessThan(ids.indexOf(zeta));
    }

    record StoreBody(long id, String name) {}
}
