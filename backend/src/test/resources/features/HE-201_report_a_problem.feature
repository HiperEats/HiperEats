@HE-201
Feature: Report a problem with my scooter
  As a courier, I want to report a problem with the scooter I am using, so that it is repaired before someone else takes it.

  Background:
    Given a courier who works at store "Aveiro"
    And the courier is logged in
    And the courier has an active use of scooter "AV-01" from store "Aveiro"

  @BR8
  Scenario: The scooter stays in use until the use ends
    When the courier reports the problem "The brakes are loose"
    Then the problem is recorded on the use
    And scooter "AV-01" is still in use

  @BR8
  Scenario: A use with a reported problem ends with the scooter in maintenance and a ticket for the problem
    Given the courier reports the problem "The brakes are loose"
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 60 %
    When the courier ends the use
    Then the use ends
    And scooter "AV-01" is in maintenance with an open ticket for the problem "The brakes are loose"

  Scenario: Only the courier of the use can report a problem
    Given another courier of store "Aveiro" is logged in
    When the other courier reports the problem "The brakes are loose" on the use of scooter "AV-01"
    Then the request is forbidden
    And no problem is recorded on the use

  Scenario: A courier with no active use cannot report a problem
    Given a courier of store "Aveiro" with no active use is logged in
    When that courier reports the problem "The brakes are loose" on their use
    Then the report is refused because the use is not in progress

  @BR11
  Scenario: Nothing is charged for a reported problem
    Given the courier reports the problem "The brakes are loose"
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 60 %
    When the courier ends the use
    Then the use ends
    And the courier is charged nothing
    And nothing is charged for the use
