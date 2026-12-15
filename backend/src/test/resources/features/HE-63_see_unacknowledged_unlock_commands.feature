@HE-63 @BR12
Feature: See unacknowledged unlock commands
  As an operator, I want to see the unlock commands that scooters have not acknowledged, so that I can
  act before a courier is left waiting.

  Background:
    Given a courier who works at store "Aveiro" with a shift from 18:00 to 22:00
    And the courier is logged in
    And store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    And the time is 19:40
    And the courier starts a use of "AV-01" for a delivery 1 km away

  Scenario Outline: A scooter whose unlock command stayed unacknowledged is listed with its store
    Given 10 seconds pass with no acknowledgement
    And 10 seconds pass with no acknowledgement
    And 10 seconds pass with no acknowledgement
    And a user logged in with the role <role>
    When the user opens the list of unacknowledged unlock commands
    Then scooter "AV-01" is listed with store "Aveiro" and the command first sent at 19:40

    Examples:
      | role       |
      | operator   |
      | technician |

  Scenario: A command still waiting for its acknowledgement is not listed
    Given 10 seconds pass with no acknowledgement
    And a user logged in with the role operator
    When the user opens the list of unacknowledged unlock commands
    Then scooter "AV-01" is not listed

  Scenario: An acknowledged command leaves the list
    Given 10 seconds pass with no acknowledgement
    And 10 seconds pass with no acknowledgement
    And 10 seconds pass with no acknowledgement
    And "AV-01" acknowledges its unlock command
    And a user logged in with the role operator
    When the user opens the list of unacknowledged unlock commands
    Then scooter "AV-01" is not listed

  Scenario Outline: Only operators and technicians can see the unacknowledged unlock commands
    Given a user logged in with the role <role>
    When the user opens the list of unacknowledged unlock commands
    Then the request is forbidden

    Examples:
      | role          |
      | courier       |
      | chain manager |
      | admin         |

  Scenario: The unacknowledged unlock commands cannot be seen without logging in
    When a client opens the list of unacknowledged unlock commands without logging in
    Then the request is refused as not authenticated
