@HE-483
Feature: Define the rules of use
  As a chain manager, I want to change the rules of use for every store, so that the couriers follow the chain's policy.

  @BR5 @BR8
  Scenario: Before any change the rules are the configured defaults
    When the chain manager reads the rules of use
    Then the rules of use are 15 minutes and 15 %

  @BR5 @BR8
  Scenario: The chain manager changes the reservation validity and the alert level
    When the chain manager changes the rules of use to 10 minutes and 20 %
    Then the rules of use are 10 minutes and 20 %
    And the chain manager reads the rules of use again and they are 10 minutes and 20 %

  @BR5
  Scenario Outline: Values outside the limits are refused
    When the chain manager changes the rules of use to <minutes> minutes and <percent> %
    Then the change is refused as invalid
    And the rules of use are still 15 minutes and 15 %

    # Assumption of the story, not in the specification: validity from 1 to 60 min, alert level from 1 to 99 %.
    Examples:
      | minutes | percent |
      | 0       | 15      |
      | 61      | 15      |
      | 15      | 0       |
      | 15      | 100     |

  Scenario: The chain manager can change only the rules of use, with both values
    When the chain manager changes the rules of use without the alert level
    Then the change is refused as invalid

  Scenario: The admin can read the rules of use but not change them
    Given a user logged in with the role admin
    When the user reads the rules of use
    Then the request is allowed
    When the user changes the rules of use to 10 minutes and 20 %
    Then the request is forbidden

  Scenario Outline: Only the chain manager changes the rules and only the chain manager and the admin read them
    Given a user logged in with the role <role>
    When the user changes the rules of use to 10 minutes and 20 %
    Then the request is forbidden
    When the user reads the rules of use
    Then the request is forbidden

    Examples:
      | role       |
      | courier    |
      | operator   |
      | technician |

  Scenario: Someone without a token cannot read or change the rules of use
    When someone without a token reads the rules of use
    Then the request is refused as not authenticated

  @BR5
  Rule: A new reservation uses the new validity

    Background:
      Given a courier who works at store "Aveiro" with a shift from 18:00 to 22:00
      And the courier is logged in
      And store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
      And the time is 18:00

    Scenario: With 10 minutes the use starts at the last moment of the reservation
      Given the chain manager changed the rules of use to 10 minutes and 15 %
      And the courier reserved "AV-01" at 19:00:00 for a delivery 1 km away
      When the courier starts the use of "AV-01" at 19:10:00
      Then the use starts

    Scenario: With 10 minutes the reservation expires one second later
      Given the chain manager changed the rules of use to 10 minutes and 15 %
      And the courier reserved "AV-01" at 19:00:00 for a delivery 1 km away
      When the time is 19:10:01
      Then the reservation has expired
      And scooter "AV-01" is available

    Scenario: A reservation made before the change keeps its validity of 15 minutes
      Given the courier reserved "AV-01" at 19:00:00 for a delivery 1 km away
      And the time is 19:05:00
      And the chain manager changed the rules of use to 10 minutes and 15 %
      When the courier starts the use of "AV-01" at 19:15:00
      Then the use starts

  @BR8
  Rule: The end of a use uses the new alert level

    Background:
      Given a courier who works at store "Aveiro"
      And the courier is logged in
      And the courier has an active use of scooter "AV-01" from store "Aveiro"
      And the chain manager changed the rules of use to 15 minutes and 20 %

    Scenario Outline: A scooter returned at or below the new alert level goes to maintenance
      Given scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery <battery> %
      When the courier ends the use
      Then the use ends
      And scooter "AV-01" is <state>

      Examples:
        | battery | state                              |
        | 21      | available                          |
        | 20      | in maintenance with an open ticket |
