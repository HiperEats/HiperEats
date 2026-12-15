@HE-484
Feature: See business KPIs
  As a client manager, I want to see business KPIs (utilization, availability against the SLA, uses per day,
  time to repair) per store and period, so that I can follow the service.

  Background:
    Given a store for the KPIs with 2 scooters

  @BR9
  Scenario: The KPIs of a period are computed from the uses and tickets of the store
    Given the store had a use from 2026-11-02 10:00 to 2026-11-02 12:00
    And the store had a use from 2026-11-03 10:00 to 2026-11-03 11:00
    And the store had a ticket opened at 2026-11-02 12:00, due at 2026-11-02 14:00 and closed at 2026-11-02 13:00
    And the store had a ticket opened at 2026-11-03 12:00, due at 2026-11-03 14:00 and closed at 2026-11-03 15:00
    And a user logged in with the role chain manager
    When the user asks for the KPIs from 2026-11-02 to 2026-11-03
    Then the store has 2 uses and 1.00 uses per day
    And the store has a utilization of 3.13 %
    And the store has an SLA compliance of 50.00 %
    And the store has an average time to repair of 120 minutes

  Scenario: A retired scooter counts in the fleet of a period it was used in
    Given the store had a use from 2026-11-02 10:00 to 2026-11-02 12:00
    And a scooter of the store, retired since, had a use from 2026-11-02 13:00 to 2026-11-02 23:00
    And a user logged in with the role chain manager
    When the user asks for the KPIs from 2026-11-02 to 2026-11-03
    Then the store has a utilization of 8.33 %

  Scenario: A period with no data shows zero, and no SLA compliance, not an error
    Given the store had a use from 2026-11-02 10:00 to 2026-11-02 12:00
    And a user logged in with the role chain manager
    When the user asks for the KPIs from 2026-10-01 to 2026-10-31
    Then the store has 0 uses and 0.00 uses per day
    And the store has a utilization of 0.00 %
    And the store has no SLA compliance, as no ticket was due
    And the store has an average time to repair of 0 minutes

  Scenario Outline: Only the chain manager and the admin see the KPIs
    Given a user logged in with the role <role>
    When the user asks for the KPIs from 2026-11-02 to 2026-11-03
    Then the request is <result>

    Examples:
      | role          | result    |
      | chain manager | allowed   |
      | admin         | allowed   |
      | operator      | forbidden |
      | technician    | forbidden |
      | courier       | forbidden |
