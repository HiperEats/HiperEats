@HE-38 @wip
Feature: Cancel reservation
  As a courier, I want to cancel my reservation, so that the scooter goes back to the other couriers.

  Background:
    Given a courier who works at store "Aveiro"
    And the courier is logged in

  @BR5
  Scenario: A cancelled reservation frees the scooter at once
    Given the courier has reserved scooter "AV-01"
    When the courier cancels the reservation
    Then the reservation is cancelled
    And scooter "AV-01" is available
    And another courier of store "Aveiro" sees "AV-01" among the available scooters

  @BR5
  Scenario Outline: A reservation that is no longer active cannot be cancelled
    Given the courier had reserved scooter "AV-01" and the reservation <what happened>
    When the courier cancels the reservation
    Then the cancellation is refused because the reservation is no longer active

    Examples:
      | what happened     |
      | expired           |
      | became a use      |

  Scenario: A courier cannot cancel another courier's reservation
    Given another courier of store "Aveiro" has reserved scooter "AV-02"
    When the courier cancels the reservation of the other courier
    Then the request is forbidden
    And scooter "AV-02" is still reserved
