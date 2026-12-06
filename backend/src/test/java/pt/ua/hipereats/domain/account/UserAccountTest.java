package pt.ua.hipereats.domain.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class UserAccountTest {

    private static final Instant DEACTIVATED_AT = Instant.parse("2026-11-28T10:00:00.400Z");

    @Test
    void whenEmailHasCapitalsAndSpaces_thenItIsStoredTrimmedAndInLowerCase() {
        UserAccount account = UserAccount.newAccount("  Rita@Example.TEST ", Role.COURIER);

        assertThat(account.email()).isEqualTo("rita@example.test");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "rita", "rita@", "@example.test"})
    void whenEmailIsNotAnEmail_thenAccountIsRefused(String email) {
        assertThatIllegalArgumentException().isThrownBy(() -> UserAccount.newAccount(email, Role.COURIER));
    }

    @Test
    void whenRoleIsMissing_thenAccountIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> UserAccount.newAccount("rita@example.test", null));
    }

    @Test
    @Requirement("HE-36")
    void whenAccountIsCreated_thenItIsActive() {
        assertThat(UserAccount.newAccount("rita@example.test", Role.COURIER).active())
                .isTrue();
    }

    @Test
    @Requirement("HE-36")
    void whenAccountIsDeactivated_thenOnlyItsStatusAndTheTimeOfTheDeactivationChange() {
        UserAccount rita = new UserAccount(7L, "rita@example.test", Role.COURIER, true, null);

        UserAccount deactivated = rita.deactivate(DEACTIVATED_AT);

        assertThat(deactivated.active()).isFalse();
        assertThat(deactivated.deactivatedAt()).isEqualTo(DEACTIVATED_AT);
        assertThat(deactivated)
                .usingRecursiveComparison()
                .ignoringFields("active", "deactivatedAt")
                .isEqualTo(rita);
    }

    @Test
    @Requirement("HE-36")
    void whenAccountWasNeverDeactivated_thenItsTokensAreAccepted() {
        UserAccount rita = UserAccount.newAccount("rita@example.test", Role.COURIER);

        assertThat(rita.acceptsTokenIssuedAt(Instant.parse("2020-01-01T00:00:00Z")))
                .isTrue();
    }

    @Test
    @Requirement("HE-36")
    void whenAccountIsDeactivated_thenNoTokenIsAccepted() {
        UserAccount rita =
                UserAccount.newAccount("rita@example.test", Role.COURIER).deactivate(DEACTIVATED_AT);

        assertThat(rita.acceptsTokenIssuedAt(DEACTIVATED_AT.plusSeconds(60))).isFalse();
    }

    @Test
    @Requirement("HE-36")
    void whenAccountIsActivatedAgain_thenTokensIssuedBeforeTheDeactivationStayRefused() {
        UserAccount rita = UserAccount.newAccount("rita@example.test", Role.COURIER)
                .deactivate(DEACTIVATED_AT)
                .activate();

        assertThat(rita.active()).isTrue();
        assertThat(rita.acceptsTokenIssuedAt(DEACTIVATED_AT.minusSeconds(3600))).isFalse();
        assertThat(rita.acceptsTokenIssuedAt(DEACTIVATED_AT.plusSeconds(60))).isTrue();
    }

    @Test
    @Requirement("HE-36")
    void whenTokenWasIssuedInTheSameSecondAsTheDeactivation_thenItIsRefused() {
        // A token states its time in whole seconds (10:00:00), so it may have been issued before a
        // deactivation at 10:00:00.400: only tokens from the next whole second on are accepted again.
        UserAccount rita = UserAccount.newAccount("rita@example.test", Role.COURIER)
                .deactivate(DEACTIVATED_AT)
                .activate();

        assertThat(rita.acceptsTokenIssuedAt(Instant.parse("2026-11-28T10:00:00Z")))
                .isFalse();
        assertThat(rita.acceptsTokenIssuedAt(Instant.parse("2026-11-28T10:00:01Z")))
                .isTrue();
    }

    @Test
    @Requirement("HE-36")
    void whenTokenHasNoIssueTimeAndTheAccountWasDeactivatedOnce_thenItIsRefused() {
        UserAccount rita = UserAccount.newAccount("rita@example.test", Role.COURIER)
                .deactivate(DEACTIVATED_AT)
                .activate();

        assertThat(rita.acceptsTokenIssuedAt(null)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(
            value = Role.class,
            names = {"COURIER", "TECHNICIAN"})
    @Requirement("HE-35")
    void whenACourierOrTechnicianAccountHasAStore_thenItIsCreatedInThatStore(Role role) {
        UserAccount account = UserAccount.newAccount("rita@example.test", "Rita Silva", role, 3L);

        assertThat(account.storeId()).isEqualTo(3L);
        assertThat(account.name()).isEqualTo("Rita Silva");
        assertThat(account.active()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(
            value = Role.class,
            names = {"COURIER", "TECHNICIAN"})
    @Requirement("HE-35")
    void whenACourierOrTechnicianAccountHasNoStore_thenItIsRefused(Role role) {
        assertThatThrownBy(() -> UserAccount.newAccount("rita@example.test", "Rita Silva", role, null))
                .isInstanceOf(InvalidAccountException.class)
                .hasMessageContaining("needs a store");
    }

    @ParameterizedTest
    @EnumSource(
            value = Role.class,
            names = {"OPERATOR", "CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-35")
    void whenAnOperatorChainManagerOrAdminAccountIsCreated_thenItHasNoStore(Role role) {
        assertThat(UserAccount.newAccount("op@example.test", "Op", role, null).storeId())
                .isNull();
        assertThatThrownBy(() -> UserAccount.newAccount("op@example.test", "Op", role, 3L))
                .isInstanceOf(InvalidAccountException.class)
                .hasMessageContaining("has no store");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @Requirement("HE-35")
    void whenTheNameIsMissing_thenTheAccountIsRefused(String name) {
        assertThatThrownBy(() -> UserAccount.newAccount("rita@example.test", name, Role.COURIER, 3L))
                .isInstanceOf(InvalidAccountException.class);
        assertThatThrownBy(() -> UserAccount.newAccount("rita@example.test", null, Role.COURIER, 3L))
                .isInstanceOf(InvalidAccountException.class);
    }

    @Test
    @Requirement("HE-35")
    void whenTheEmailIsNotValid_thenTheRefusalIsAnInvalidAccount() {
        assertThatThrownBy(() -> UserAccount.newAccount("not-an-email", "Rita Silva", Role.COURIER, 3L))
                .isInstanceOf(InvalidAccountException.class);
    }

    @Test
    @Requirement("HE-35")
    void whenTheAccountIsDeactivatedAndActivatedAgain_thenItKeepsItsNameAndStore() {
        UserAccount rita = UserAccount.newAccount("rita@example.test", "Rita Silva", Role.COURIER, 3L);

        UserAccount again = rita.deactivate(DEACTIVATED_AT).activate();

        assertThat(again.name()).isEqualTo("Rita Silva");
        assertThat(again.storeId()).isEqualTo(3L);
    }

    @Test
    @Requirement("HE-35")
    void whenTheEmailHas254Characters_thenItIsAcceptedAnd255AreRefused() {
        String local254 = "r".repeat(254 - "@example.test".length());

        assertThat(UserAccount.newAccount(local254 + "@example.test", "Rita", Role.COURIER, 3L)
                        .email())
                .hasSize(254);
        assertThatThrownBy(() -> UserAccount.newAccount("r" + local254 + "@example.test", "Rita", Role.COURIER, 3L))
                .isInstanceOf(InvalidAccountException.class);
    }
}
