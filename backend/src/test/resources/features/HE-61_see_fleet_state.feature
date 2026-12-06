@HE-61
Feature: See the fleet state per store
  As an operator, I want to see the fleet state of each store, so that I know how many scooters are
  ready before each peak.

  # Decisions (André, 2026-12-03): operators and technicians see every store; retired scooters are
  # not counted; every scooter except the retired ones can be on the low-battery list; a scooter that
  # has not reported telemetry yet is not on it.

  Background:
    Given a user logged in with the role operator

  Scenario: Each store shows how many scooters are in each state
    Given store "Aveiro" has a standard scooter "AV-01" with battery 80 % that is available
    And store "Aveiro" has a standard scooter "AV-02" with battery 80 % that is available
    And store "Aveiro" has a standard scooter "AV-03" with battery 80 % that is in use
    And store "Aveiro" has a standard scooter "AV-04" with battery 80 % that is retired
    And store "Ílhavo" has a standard scooter "IL-01" with battery 80 % that is maintenance
    When the user opens the fleet state
    Then store "Aveiro" has 2 available, 1 in use, 0 maintenance, 0 reserved and 0 inactive scooters
    And store "Ílhavo" has 0 available, 0 in use, 1 maintenance, 0 reserved and 0 inactive scooters

  Scenario: The scooters in maintenance are listed
    Given store "Aveiro" has a standard scooter "AV-05" with battery 80 % that is maintenance
    And store "Aveiro" has a standard scooter "AV-06" with battery 80 % that is available
    When the user opens the fleet state
    Then the scooters in maintenance of store "Aveiro" are "AV-05"

  @BR8
  Scenario Outline: A scooter at or below the low-battery alert level is listed
    Given store "Aveiro" has a standard scooter "AV-07" with battery <battery> % that is available
    When the user opens the fleet state
    Then the low-battery list of store "Aveiro" <result> "AV-07"

    # Alert level 15 % (BR8 default).
    Examples:
      | battery | result           |
      | 15      | contains         |
      | 16      | does not contain |

  Scenario: A retired scooter is never on the low-battery list
    Given store "Aveiro" has a standard scooter "AV-08" with battery 5 % that is retired
    When the user opens the fleet state
    Then the low-battery list of store "Aveiro" does not contain "AV-08"

  Scenario Outline: Only operators and technicians can open the fleet state
    Given a user logged in with the role <role>
    When the user opens the fleet state
    Then the fleet state request is <result>

    Examples:
      | role          | result    |
      | operator      | allowed   |
      | technician    | allowed   |
      | courier       | forbidden |
      | chain manager | forbidden |
      | admin         | forbidden |
