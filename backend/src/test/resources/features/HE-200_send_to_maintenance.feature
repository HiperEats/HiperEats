@HE-200
Feature: Send to maintenance
  As an operator, I want to send an available scooter to maintenance, so that a scooter with a problem I noticed is not booked.

  @BR8
  Scenario Outline: An available scooter is sent to maintenance
    Given a user logged in with the role <role>
    And a scooter that is available
    When the user sends the scooter to maintenance with the reason "Brake lever is loose"
    Then a maintenance ticket is open for the scooter with the reason "Brake lever is loose"
    And the scooter is maintenance

    Examples:
      | role       |
      | operator   |
      | technician |

  # Peaks are 11:30 to 14:30 and 19:00 to 22:00. At peak a ticket is due in 2 h; off-peak in 8 h, or
  # 2 h after the next peak starts if that is earlier.
  @BR9
  Scenario Outline: The ticket is due by the SLA of the time the scooter is sent
    Given the time is <opened>
    And a user logged in with the role operator
    And a scooter that is available
    When the user sends the scooter to maintenance
    Then the maintenance ticket is due at <due>

    Examples:
      | opened | due                |
      | 11:29  | 13:30 the same day |
      | 11:30  | 13:30 the same day |
      | 14:29  | 16:29 the same day |
      | 14:30  | 21:00 the same day |
      | 22:00  | 06:00 the next day |

  @BR8
  Scenario Outline: Only an available scooter can be sent to maintenance
    Given a user logged in with the role operator
    And a scooter that is <state>
    When the user sends the scooter to maintenance
    Then the scooter is not sent to maintenance because it is not available
    And the scooter is still <state>

    Examples:
      | state       |
      | inactive    |
      | reserved    |
      | in use      |
      | maintenance |
      | retired     |

  Scenario: An unknown scooter cannot be sent to maintenance
    Given a user logged in with the role operator
    When the user sends a scooter that does not exist to maintenance
    Then the scooter is not sent to maintenance because it does not exist

  Scenario: A scooter cannot be sent to maintenance without a reason
    Given a user logged in with the role operator
    And a scooter that is available
    When the user sends the scooter to maintenance with the reason ""
    Then the scooter is not sent to maintenance because the reason is empty
    And the scooter is still available

  Scenario Outline: Only an operator or a technician can send a scooter to maintenance
    Given a user logged in with the role <role>
    And a scooter that is available
    When the user sends the scooter to maintenance
    Then the request is forbidden
    And the scooter is still available

    Examples:
      | role          |
      | courier       |
      | chain manager |
      | admin         |

  Scenario: A scooter cannot be sent to maintenance without logging in
    Given a scooter that is available
    When a client sends the scooter to maintenance without logging in
    Then the request is refused as not authenticated
