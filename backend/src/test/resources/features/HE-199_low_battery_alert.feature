@HE-199
Feature: Low-battery alert during a use
  As a courier, I want to be alerted when the battery reaches the alert level, so that I return before it runs out.

  Background:
    Given a courier who works at store "Aveiro"
    And the courier is logged in
    And the courier has an active use of scooter "AV-01" from store "Aveiro"
    And the low-battery alert level is 15 %

  @BR8
  Scenario Outline: The courier is alerted when the battery reaches the alert level
    When scooter "AV-01" reports battery <battery> % during the use
    Then the courier's use shows low battery <alert>

    Examples:
      | battery | alert |
      | 16      | false |
      | 15      | true  |

  @BR8
  Scenario: The alert is raised once per use
    Given scooter "AV-01" reported battery 15 % during the use
    When scooter "AV-01" reports battery 10 % during the use
    Then the courier's use shows low battery true
    And the alert is still the one of the first low reading

  @BR8
  Scenario: A use alerted for low battery sends the scooter to maintenance, whatever its last reading
    Given scooter "AV-01" reported battery 15 % during the use
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 16 %
    When the courier ends the use
    Then the use ends
    And scooter "AV-01" is in maintenance with an open ticket
