@HE-196 @BR12
Feature: Resend the unlock command until acknowledged
  As the platform, I want to resend the unlock command until the scooter acknowledges it, so that a
  command lost on the way does not leave a courier with a locked scooter.

  Background:
    Given a courier who works at store "Aveiro" with a shift from 18:00 to 22:00
    And the courier is logged in
    And store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    And the time is 19:40
    And the courier starts a use of "AV-01" for a delivery 1 km away

  Scenario: The unlock command waits for its acknowledgement
    Then an unlock command with a new id is sent to "AV-01"
    And the unlock command to "AV-01" waits for its acknowledgement

  Scenario: An acknowledgement with the same id acknowledges the command
    When "AV-01" acknowledges its unlock command
    Then the unlock command to "AV-01" is acknowledged

  Scenario: An acknowledgement with an unknown id is ignored
    When "AV-01" acknowledges an unlock command with an unknown id
    Then the unlock command to "AV-01" waits for its acknowledgement

  Scenario Outline: The command is resent with the same id when no acknowledgement arrives in time
    When <seconds> seconds pass with no acknowledgement
    Then the unlock command was sent to "AV-01" <sent>, always with the same id

    Examples:
      | seconds | sent    |
      | 9.9     | 1 time  |
      | 10      | 2 times |

  Scenario: An acknowledgement at 9.9 s stops the resends
    Given 9.9 seconds pass with no acknowledgement
    When "AV-01" acknowledges its unlock command
    And 10 seconds pass
    Then the unlock command was sent to "AV-01" 1 time, always with the same id

  Scenario: After the third attempt with no acknowledgement the command stays unacknowledged
    Given 10 seconds pass with no acknowledgement
    And 10 seconds pass with no acknowledgement
    When 10 seconds pass with no acknowledgement
    And 60 seconds pass
    Then the unlock command was sent to "AV-01" 3 times, always with the same id
    And the unlock command to "AV-01" is unacknowledged
