@HE-202
Feature: Assign a maintenance ticket to a technician
  As an operator, I want to assign a maintenance ticket to a technician, so that everyone knows who fixes each scooter.

  Background:
    Given a user logged in with the role operator
    And an open maintenance ticket for a scooter

  Scenario: An open ticket is assigned to an active technician
    Given an active technician account "tiago@hipereats.test" with password "Secret-123"
    When the operator assigns the ticket to "tiago@hipereats.test"
    Then the assignment succeeds
    And the ticket is assigned to "tiago@hipereats.test"

  Scenario: A technician of another store can take the ticket
    Given an active technician account "rita@hipereats.test" at another store
    When the operator assigns the ticket to "rita@hipereats.test"
    Then the assignment succeeds
    And the ticket is assigned to "rita@hipereats.test"

  Scenario Outline: An account that is not a technician cannot take the ticket
    Given an active <role> account "<email>" with password "Secret-123"
    When the operator assigns the ticket to "<email>"
    Then the assignment is refused with status 422
    And the ticket is still open

    Examples:
      | role          | email                  |
      | operator      | operator@hipereats.test |
      | courier       | courier@hipereats.test  |
      | chain manager | chain@hipereats.test    |

  Scenario: A deactivated technician cannot take the ticket
    Given an active technician account "tiago@hipereats.test" with password "Secret-123"
    And the technician "tiago@hipereats.test" is deactivated
    When the operator assigns the ticket to "tiago@hipereats.test"
    Then the assignment is refused with status 422
    And the ticket is still open

  Scenario: A resolved ticket cannot be assigned again
    Given the maintenance ticket is resolved
    And an active technician account "tiago@hipereats.test" with password "Secret-123"
    When the operator assigns the ticket to "tiago@hipereats.test"
    Then the assignment is refused with status 409
    And the ticket is still resolved

  Scenario: Only an operator assigns tickets
    Given a user logged in with the role courier
    And an active technician account "tiago@hipereats.test" with password "Secret-123"
    When the logged-in user assigns the ticket to "tiago@hipereats.test"
    Then the assignment is refused with status 403
    And the ticket is still open

  Scenario: A ticket that does not exist cannot be assigned
    Given an active technician account "tiago@hipereats.test" with password "Secret-123"
    When the operator assigns a ticket that does not exist to "tiago@hipereats.test"
    Then the assignment is refused with status 404

  Scenario: Nobody assigns a ticket without logging in
    When a client assigns the ticket without logging in
    Then the assignment is refused as not authenticated
