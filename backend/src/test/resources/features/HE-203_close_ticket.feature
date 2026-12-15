@HE-203
Feature: Close a maintenance ticket
  As a technician, I want to close a ticket when the scooter is fixed, so that it returns to the available pool.

  @BR11
  Scenario: The technician the ticket is assigned to closes it, and the scooter is available again
    Given an open maintenance ticket for a scooter
    And a user logged in with the role technician
    And the ticket is already assigned to the logged-in user
    When the logged-in user closes the ticket
    Then the closing succeeds
    And the ticket is still resolved
    And the scooter of the ticket is available again

  @BR11
  Scenario: A technician closes a ticket that no technician is assigned to
    Given an open maintenance ticket for a scooter
    And a user logged in with the role technician
    When the logged-in user closes the ticket
    Then the closing succeeds
    And the ticket is still resolved
    And the scooter of the ticket is available again

  @BR11
  Scenario: An operator closes an assigned ticket
    Given an open maintenance ticket for a scooter
    And an active technician account "tiago@hipereats.test" with password "Secret-123"
    And the ticket is already assigned to "tiago@hipereats.test"
    And a user logged in with the role operator
    When the logged-in user closes the ticket
    Then the closing succeeds
    And the ticket is still resolved

  @BR11
  Scenario: A technician the ticket is not assigned to cannot close it
    Given an open maintenance ticket for a scooter
    And an active technician account "tiago@hipereats.test" with password "Secret-123"
    And the ticket is already assigned to "tiago@hipereats.test"
    And a user logged in with the role technician
    When the logged-in user closes the ticket
    Then the closing is refused with status 403
    And the ticket is still assigned

  @BR11
  Scenario: A courier cannot close a ticket
    Given an open maintenance ticket for a scooter
    And a user logged in with the role courier
    When the logged-in user closes the ticket
    Then the closing is refused with status 403
    And the ticket is still open

  @BR11
  Scenario: A resolved ticket cannot be closed again
    Given an open maintenance ticket for a scooter
    And the maintenance ticket is resolved
    And a user logged in with the role operator
    When the logged-in user closes the ticket
    Then the closing is refused with status 409
    And the ticket is still resolved

  @BR9
  Scenario: Closing after the SLA deadline keeps the ticket marked as breached
    Given an open maintenance ticket for a scooter
    And a user logged in with the role technician
    And the ticket is already assigned to the logged-in user
    And the ticket is past its SLA deadline
    When the logged-in user closes the ticket
    Then the closing succeeds
    And the ticket is marked as SLA breached

  @BR9
  Scenario: Closing before the SLA deadline is not marked as breached
    Given an open maintenance ticket for a scooter
    And a user logged in with the role technician
    And the ticket is already assigned to the logged-in user
    When the logged-in user closes the ticket
    Then the closing succeeds
    And the ticket is not marked as SLA breached

  @BR11
  Scenario: Nobody closes a ticket without logging in
    Given an open maintenance ticket for a scooter
    When a client closes the ticket without logging in
    Then the closing is refused as not authenticated
