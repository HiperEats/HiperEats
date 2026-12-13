@HE-62
Feature: Open tickets by SLA deadline
  As a technician, I want to see the open tickets ordered by SLA deadline, so that I fix first the scooters closest to breaching the SLA.

  @BR9
  Scenario Outline: The ticket with the earliest deadline comes first
    Given the time is 12:00
    And a user logged in with the role <role>
    And an open ticket for the scooter "A" due at 16:00
    And an open ticket for the scooter "B" due at 14:00
    And an open ticket for the scooter "C" due at 15:00
    When the user opens the list of tickets
    Then the tickets listed are of the scooters "B, C, A", in this order

    Examples:
      | role       |
      | technician |
      | operator   |

  # A ticket is at risk from 30 min before its deadline, and breached once the deadline has passed.
  @BR16
  Scenario Outline: A ticket close to its deadline, or past it, is marked
    Given the time is <time>
    And a user logged in with the role technician
    And an open ticket for the scooter "A" due at 14:00
    When the user opens the list of tickets
    Then the ticket of the scooter "A" is marked as <mark>

    Examples:
      | time     | mark     |
      | 13:29    | on time  |
      | 13:30    | at risk  |
      | 14:00    | at risk  |
      | 14:00:01 | breached |

  Scenario: Each ticket shows its scooter, store, reason and technician
    Given the time is 12:00
    And a user logged in with the role technician
    And an open ticket for the scooter "A" due at 14:00
    And the ticket of the scooter "A" is assigned to the technician "Tiago"
    When the user opens the list of tickets
    Then the ticket of the scooter "A" shows its store, the reason "LOW_BATTERY" and the technician "Tiago"

  Scenario: A resolved ticket is not listed
    Given the time is 12:00
    And a user logged in with the role technician
    And an open ticket for the scooter "A" due at 14:00
    And an open ticket for the scooter "B" due at 15:00
    And the ticket of the scooter "A" is resolved
    When the user opens the list of tickets
    Then the tickets listed are of the scooters "B", in this order

  Scenario Outline: Only operators and technicians can see the tickets
    Given a user logged in with the role <role>
    When the user opens the list of tickets
    Then the request is forbidden

    Examples:
      | role          |
      | courier       |
      | chain manager |
      | admin         |

  Scenario: The tickets cannot be seen without logging in
    When a client opens the list of tickets without logging in
    Then the request is refused as not authenticated
