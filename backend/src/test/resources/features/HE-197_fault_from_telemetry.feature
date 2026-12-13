@HE-197
Feature: Fault reported by telemetry
  As a technician, I want a scooter that reports a fault to leave the available pool and open a ticket, so that no courier takes a broken scooter.

  @BR8
  Scenario: An available scooter that reports a fault goes to maintenance
    Given a user logged in with the role technician
    And a scooter that is available
    When the scooter reports the fault "BRAKE_FAULT"
    Then the scooter is maintenance
    And the scooter has one open ticket for the fault "BRAKE_FAULT"

  # Peaks are 11:30 to 14:30 and 19:00 to 22:00. At peak a ticket is due in 2 h; off-peak in 8 h, or
  # 2 h after the next peak starts if that is earlier.
  @BR9
  Scenario Outline: The ticket is due by the SLA of the time the fault is reported
    Given the time is <opened>
    And a scooter that is available
    When the scooter reports the fault "BRAKE_FAULT"
    Then the ticket of the fault is due at <due> the same day

    Examples:
      | opened | due   |
      | 18:50  | 21:00 |
      | 11:30  | 13:30 |
      | 14:29  | 16:29 |

  @BR8
  Scenario: A fault reported during a use is handled when the use ends
    Given a courier who works at store "Aveiro"
    And the courier is logged in
    And the courier has an active use of scooter "AV-01" from store "Aveiro"
    And scooter "AV-01" reported a brake fault during the use
    And scooter "AV-01" is still in use
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 60 %
    When the courier ends the use
    Then the use ends
    And scooter "AV-01" is in maintenance with an open ticket

  @BR8
  Scenario: A reading without a fault changes nothing
    Given a user logged in with the role technician
    And a scooter that is available
    When the scooter reports no fault
    Then the scooter is still available
    And the scooter has no ticket

  @BR8
  Scenario: A second reading with the same fault does not open a second ticket
    Given a user logged in with the role technician
    And a scooter that is available
    And the scooter reports the fault "BRAKE_FAULT"
    When the scooter reports the fault "BRAKE_FAULT"
    Then the scooter is maintenance
    And the scooter has one open ticket for the fault "BRAKE_FAULT"
