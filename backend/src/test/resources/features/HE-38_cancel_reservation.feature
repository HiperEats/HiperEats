@HE-38 @wip
Feature: Cancel reservation
  As a courier, I want to cancel my reservation, so that the scooter goes back to the other couriers.

  Background:
    Given a courier who works at store "Aveiro" with a shift from 18:00 to 22:00
    And the courier is logged in
    And store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    And the reservation validity is 15 minutes

  @BR5
  Scenario: A cancelled reservation frees the scooter at once
    Given the courier has reserved scooter "AV-01"
    When the courier cancels the reservation
    Then the reservation is cancelled
    And scooter "AV-01" is available
    And another courier of store "Aveiro" sees "AV-01" among the available scooters

  @BR5
  Scenario Outline: A reservation can be cancelled until it expires
    Given the courier reserved "AV-01" at 19:00:00 for a delivery 1 km away
    When the courier cancels the reservation at <time>
    Then the cancellation <result>

    Examples:
      | time     | result                                                 |
      | 19:15:00 | succeeds                                               |
      | 19:15:01 | is refused because the reservation is no longer active |

  @BR5
  Scenario: A reservation that became a use cannot be cancelled
    Given the courier reserved "AV-01" at 19:00:00 for a delivery 1 km away
    And the courier started the use of "AV-01" at 19:05:00
    When the courier cancels the reservation at 19:10:00
    Then the cancellation is refused because the reservation is no longer active

  Scenario: An unknown reservation cannot be cancelled
    When the courier cancels a reservation that does not exist
    Then the cancellation is refused because the reservation does not exist

  Scenario: A courier cannot cancel another courier's reservation
    Given store "Aveiro" has an available standard scooter "AV-02" with battery 80 %
    And another courier of store "Aveiro" has reserved scooter "AV-02"
    When the courier cancels the reservation of the other courier
    Then the request is forbidden
    And scooter "AV-02" is still reserved
