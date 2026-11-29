package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import pt.ua.hipereats.application.port.out.TokenIssuer;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/** Deactivating accounts through the REST API when admins do it at the same moment (HE-36). */
@IntegrationTest
class AccountDeactivationIT {

    @Autowired
    private RestTestClient client;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private TokenIssuer tokenIssuer;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void emptyTheTable() {
        jdbc.sql("DELETE FROM user_accounts").update();
    }

    private int deactivate(UserAccount target, String token) {
        return client.patch().uri("/api/v1/users/{id}", target.id())
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("active", false))
                .exchange()
                .returnResult().getStatus().value();
    }

    private int countActiveAdmins() {
        return jdbc.sql("SELECT count(*) FROM user_accounts WHERE role = 'ADMIN' AND active")
                .query(Integer.class).single();
    }

    @Test
    @Requirement("HE-36")
    void whenTwoAdminsDeactivateEachOtherAtOnce_thenOneAdminStaysActive() throws Exception {
        // Repeated, because a single race may happen to run one request after the other.
        for (int round = 0; round < 5; round++) {
            jdbc.sql("DELETE FROM user_accounts").update();
            UserAccount sofia = accounts.save(UserAccount.newAccount("sofia@example.test", "{noop}x", Role.ADMIN));
            UserAccount ana = accounts.save(UserAccount.newAccount("ana@example.test", "{noop}x", Role.ADMIN));
            String sofiaToken = tokenIssuer.issue(sofia).value();
            String anaToken = tokenIssuer.issue(ana).value();
            CountDownLatch start = new CountDownLatch(1);

            ExecutorService pool = Executors.newFixedThreadPool(2);
            List<Integer> statuses;
            try {
                Future<Integer> sofiaDeactivatesAna = pool.submit(() -> {
                    start.await();
                    return deactivate(ana, sofiaToken);
                });
                Future<Integer> anaDeactivatesSofia = pool.submit(() -> {
                    start.await();
                    return deactivate(sofia, anaToken);
                });
                start.countDown();
                statuses = List.of(sofiaDeactivatesAna.get(30, TimeUnit.SECONDS),
                        anaDeactivatesSofia.get(30, TimeUnit.SECONDS));
            } finally {
                pool.shutdownNow();
            }

            // The second request is refused: by the rule that one admin stays active (422), or,
            // when it starts after the first one ended, because its admin is no longer active (401).
            assertThat(statuses).containsOnlyOnce(200).allMatch(s -> s == 200 || s == 401 || s == 422);
            assertThat(countActiveAdmins()).isEqualTo(1);
        }
    }
}
