package pt.ua.hipereats.domain.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The business KPIs of one store in one period (HE-484), computed from its uses and its maintenance tickets.
 * The period of these tests is 2 and 3 November 2026 in Lisbon (UTC+0 then): 48 hours.
 */
class BusinessKpisTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final ReportPeriod NOV_2_TO_3 =
            new ReportPeriod(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 3), LISBON);
    private static final Instant LATER = Instant.parse("2026-12-01T00:00:00Z");

    private static Instant at(String utc) {
        return Instant.parse(utc);
    }

    private static BusinessKpis kpis(int fleetSize, List<UseTime> uses, List<TicketTimes> tickets) {
        return BusinessKpis.of(NOV_2_TO_3, LATER, fleetSize, uses, tickets);
    }

    @Test
    @Requirement("HE-484")
    void whenThePeriodHasNoUsesAndNoTickets_thenEveryKpiIsZero() {
        BusinessKpis kpis = kpis(10, List.of(), List.of());

        assertThat(kpis.uses()).isZero();
        assertThat(kpis.usesPerDay()).isEqualByComparingTo("0");
        assertThat(kpis.utilizationPercent()).isEqualByComparingTo("0");
        assertThat(kpis.slaCompliancePercent()).isNull();
        assertThat(kpis.averageTimeToRepairMinutes()).isZero();
    }

    @Test
    @DisplayName("BR9: with only tickets not yet due, the SLA compliance is not known")
    @Requirement("HE-484")
    void whenNoTicketDueInThePeriodHasAKnownResult_thenTheSlaComplianceIsNotKnown() {
        Instant now = at("2026-11-03T13:00:00Z");

        BusinessKpis kpis = BusinessKpis.of(
                NOV_2_TO_3,
                now,
                2,
                List.of(),
                List.of(new TicketTimes(at("2026-11-03T12:00:00Z"), at("2026-11-03T14:00:00Z"), null)));

        assertThat(kpis.slaCompliancePercent()).isNull();
    }

    @Test
    @Requirement("HE-484")
    void whenTheStoreHasNoScooters_thenTheUtilizationIsZero() {
        assertThat(kpis(0, List.of(), List.of()).utilizationPercent()).isEqualByComparingTo("0");
    }

    @Test
    @Requirement("HE-484")
    void whenUsesStartInThePeriod_thenTheyAreCountedAndDividedByItsDays() {
        BusinessKpis kpis = kpis(
                2,
                List.of(
                        new UseTime(at("2026-11-02T10:00:00Z"), at("2026-11-02T11:00:00Z")),
                        new UseTime(at("2026-11-02T15:00:00Z"), at("2026-11-02T15:30:00Z")),
                        new UseTime(at("2026-11-03T23:59:00Z"), at("2026-11-04T00:10:00Z"))),
                List.of());

        assertThat(kpis.uses()).isEqualTo(3);
        assertThat(kpis.usesPerDay()).isEqualByComparingTo("1.50");
    }

    @Test
    @Requirement("HE-484")
    void whenAUseStartsBeforeOrAtTheEndOfThePeriod_thenOnlyThoseInsideAreCounted() {
        BusinessKpis kpis = kpis(
                2,
                List.of(
                        new UseTime(at("2026-11-01T23:50:00Z"), at("2026-11-02T00:10:00Z")),
                        new UseTime(at("2026-11-04T00:00:00Z"), at("2026-11-04T00:30:00Z"))),
                List.of());

        assertThat(kpis.uses()).isZero();
    }

    @Test
    @Requirement("HE-484")
    void whenThePeriodHasNotEnded_thenTheUsesPerDayDivideOnlyByTheDaysSoFar() {
        // one second before 3 Nov starts, only 2 Nov has begun: 3 uses in 1 day
        Instant now = at("2026-11-02T23:59:59Z");

        BusinessKpis kpis = BusinessKpis.of(
                NOV_2_TO_3,
                now,
                2,
                List.of(
                        new UseTime(at("2026-11-02T10:00:00Z"), at("2026-11-02T11:00:00Z")),
                        new UseTime(at("2026-11-02T15:00:00Z"), at("2026-11-02T15:30:00Z")),
                        new UseTime(at("2026-11-02T20:00:00Z"), at("2026-11-02T20:30:00Z"))),
                List.of());

        assertThat(kpis.usesPerDay()).isEqualByComparingTo("3.00");
    }

    @Test
    @Requirement("HE-484")
    void whenTheNextDayOfThePeriodStarts_thenItCountsForTheUsesPerDay() {
        // 3 Nov has just begun: 4 uses in 2 days
        Instant now = at("2026-11-03T00:00:00Z");

        BusinessKpis kpis = BusinessKpis.of(
                NOV_2_TO_3,
                now,
                2,
                List.of(
                        new UseTime(at("2026-11-02T10:00:00Z"), at("2026-11-02T11:00:00Z")),
                        new UseTime(at("2026-11-02T15:00:00Z"), at("2026-11-02T15:30:00Z")),
                        new UseTime(at("2026-11-02T20:00:00Z"), at("2026-11-02T20:30:00Z")),
                        new UseTime(at("2026-11-03T00:00:00Z"), null)),
                List.of());

        assertThat(kpis.usesPerDay()).isEqualByComparingTo("2.00");
    }

    @Test
    @Requirement("HE-484")
    void whenThePeriodHasNotStarted_thenTheUsesPerDayAreZero() {
        Instant now = at("2026-11-01T12:00:00Z");

        BusinessKpis kpis = BusinessKpis.of(NOV_2_TO_3, now, 2, List.of(), List.of());

        assertThat(kpis.usesPerDay()).isEqualByComparingTo("0");
    }

    @Test
    @Requirement("HE-484")
    void whenScootersAreInUse_thenTheUtilizationIsTheTimeInUseOverTheTimeOfTheFleet() {
        // 3 h in use of 2 scooters x 48 h = 96 h: 3.125 %
        BusinessKpis kpis = kpis(
                2,
                List.of(
                        new UseTime(at("2026-11-02T10:00:00Z"), at("2026-11-02T12:00:00Z")),
                        new UseTime(at("2026-11-03T10:00:00Z"), at("2026-11-03T11:00:00Z"))),
                List.of());

        assertThat(kpis.utilizationPercent()).isEqualByComparingTo("3.13");
    }

    @Test
    @Requirement("HE-484")
    void whenAUseCrossesTheEdgeOfThePeriod_thenOnlyItsTimeInsideCountsForTheUtilization() {
        // 30 min before the period are left out: 30 min + 30 min inside of 1 scooter x 48 h
        BusinessKpis kpis = kpis(
                1,
                List.of(
                        new UseTime(at("2026-11-01T23:30:00Z"), at("2026-11-02T00:30:00Z")),
                        new UseTime(at("2026-11-03T23:30:00Z"), at("2026-11-04T00:30:00Z"))),
                List.of());

        assertThat(kpis.utilizationPercent()).isEqualByComparingTo("2.08");
    }

    @Test
    @Requirement("HE-484")
    void whenThePeriodHasNotEnded_thenTheUtilizationCountsOnlyUntilNow() {
        // now is 2 Nov 12:00: 12 h of 1 scooter so far, 6 h of them in use, the use still in progress
        Instant now = at("2026-11-02T12:00:00Z");

        BusinessKpis kpis =
                BusinessKpis.of(NOV_2_TO_3, now, 1, List.of(new UseTime(at("2026-11-02T06:00:00Z"), null)), List.of());

        assertThat(kpis.utilizationPercent()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("BR9: SLA compliance is the share of the tickets due in the period closed by their deadline")
    @Requirement("HE-484")
    void whenTicketsAreDueInThePeriod_thenTheSlaComplianceIsTheShareClosedByTheirDeadline() {
        BusinessKpis kpis = kpis(
                2,
                List.of(),
                List.of(
                        // closed exactly at its deadline: met (BR9)
                        new TicketTimes(
                                at("2026-11-02T12:00:00Z"), at("2026-11-02T14:00:00Z"), at("2026-11-02T14:00:00Z")),
                        // closed one second late: breached
                        new TicketTimes(
                                at("2026-11-02T12:00:00Z"), at("2026-11-02T14:00:00Z"), at("2026-11-02T14:00:01Z")),
                        // never closed and past its deadline: breached
                        new TicketTimes(at("2026-11-03T12:00:00Z"), at("2026-11-03T14:00:00Z"), null),
                        new TicketTimes(
                                at("2026-11-03T15:00:00Z"), at("2026-11-03T17:00:00Z"), at("2026-11-03T16:00:00Z"))));

        assertThat(kpis.slaCompliancePercent()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("BR9: an open ticket not yet due does not count for the SLA compliance")
    @Requirement("HE-484")
    void whenAnOpenTicketIsNotYetDue_thenItDoesNotCountForTheSlaCompliance() {
        Instant now = at("2026-11-03T13:00:00Z");

        BusinessKpis kpis = BusinessKpis.of(
                NOV_2_TO_3,
                now,
                2,
                List.of(),
                List.of(
                        new TicketTimes(at("2026-11-03T12:00:00Z"), at("2026-11-03T14:00:00Z"), null),
                        new TicketTimes(
                                at("2026-11-02T12:00:00Z"), at("2026-11-02T14:00:00Z"), at("2026-11-02T13:00:00Z"))));

        assertThat(kpis.slaCompliancePercent()).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("BR9: a ticket due outside the period does not count for the SLA compliance")
    @Requirement("HE-484")
    void whenATicketIsDueOutsideThePeriod_thenItDoesNotCountForTheSlaCompliance() {
        BusinessKpis kpis = kpis(
                2,
                List.of(),
                List.of(
                        new TicketTimes(at("2026-11-01T20:00:00Z"), at("2026-11-01T23:00:00Z"), null),
                        new TicketTimes(
                                at("2026-11-02T12:00:00Z"), at("2026-11-02T14:00:00Z"), at("2026-11-02T13:00:00Z"))));

        assertThat(kpis.slaCompliancePercent()).isEqualByComparingTo("100.00");
    }

    @Test
    @Requirement("HE-484")
    void whenTicketsAreClosedInThePeriod_thenTheTimeToRepairIsTheirAverageFromOpenedToClosed() {
        BusinessKpis kpis = kpis(
                2,
                List.of(),
                List.of(
                        new TicketTimes(
                                at("2026-11-02T12:00:00Z"), at("2026-11-02T14:00:00Z"), at("2026-11-02T13:00:00Z")),
                        new TicketTimes(
                                at("2026-11-03T12:00:00Z"), at("2026-11-03T14:00:00Z"), at("2026-11-03T15:00:00Z")),
                        // still open: not repaired, so not in the average
                        new TicketTimes(at("2026-11-03T18:00:00Z"), at("2026-11-03T20:00:00Z"), null),
                        // closed after the period
                        new TicketTimes(
                                at("2026-11-03T22:00:00Z"), at("2026-11-04T06:00:00Z"), at("2026-11-04T01:00:00Z"))));

        assertThat(kpis.averageTimeToRepairMinutes()).isEqualTo(120);
    }

    @Test
    @Requirement("HE-484")
    void whenAPeriodEndsBeforeItStarts_thenItIsRefused() {
        assertThatThrownBy(() -> new ReportPeriod(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 2), LISBON))
                .isInstanceOf(InvalidReportPeriodException.class);
    }

    @Test
    @Requirement("HE-484")
    void whenADayIsAfterTheYear9999_thenThePeriodIsRefused() {
        assertThatThrownBy(() -> new ReportPeriod(LocalDate.of(2026, 11, 1), LocalDate.of(10000, 1, 1), LISBON))
                .isInstanceOf(InvalidReportPeriodException.class);
    }

    @Test
    @Requirement("HE-484")
    void whenADayIsBeforeTheYear1_thenThePeriodIsRefused() {
        assertThatThrownBy(() -> new ReportPeriod(LocalDate.of(0, 12, 31), LocalDate.of(2026, 11, 30), LISBON))
                .isInstanceOf(InvalidReportPeriodException.class);
    }

    @Test
    @Requirement("HE-484")
    void whenThePeriodRunsFromTheYear1ToTheYear9999_thenItIsAccepted() {
        ReportPeriod widest = new ReportPeriod(LocalDate.of(1, 1, 1), LocalDate.of(9999, 12, 31), LISBON);

        assertThat(widest.end()).isAfter(widest.start());
    }

    @Test
    @Requirement("HE-484")
    void whenAPeriodIsOneDay_thenItRunsFromMidnightToMidnightInLisbon() {
        // 29 March 2026: the clocks go forward, so the day has 23 hours
        ReportPeriod day = new ReportPeriod(LocalDate.of(2026, 3, 29), LocalDate.of(2026, 3, 29), LISBON);

        assertThat(day.start()).isEqualTo(at("2026-03-29T00:00:00Z"));
        assertThat(day.end()).isEqualTo(at("2026-03-29T23:00:00Z"));
        assertThat(day.daysBegunBy(at("2026-03-30T12:00:00Z"))).isEqualTo(1);
    }
}
