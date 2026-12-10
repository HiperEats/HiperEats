@HE-198
Feature: Distance of each use from telemetry
  As a chain manager, I want the kilometres of each use computed from the scooter's positions,
  so that the usage report charges the right kilometres.

  # When a use starts, the scooter reports its store position: 40.6405, -8.6538 (the active-use step).
  # Each step below moves it 0.001 degrees of latitude, about 111 m, that is 0.111 km.

  Background:
    Given a courier who works at store "Aveiro"
    And the courier is logged in

  @BR10
  Scenario: The distance of a use is the sum of the distances between its consecutive positions
    Given the courier has an active use of scooter "AV-01" from store "Aveiro"
    And scooter "AV-01" reports that it is at 40.6415, -8.6538
    And scooter "AV-01" reports that it is at 40.6425, -8.6538
    Then the use of scooter "AV-01" covers 0.222 km

  @BR10
  Scenario: A use with no change of position covers 0 km
    Given the courier has an active use of scooter "AV-01" from store "Aveiro"
    And scooter "AV-01" reports that it is at 40.6405, -8.6538
    And scooter "AV-01" reports that it is at 40.6405, -8.6538
    Then the use of scooter "AV-01" covers 0 km

  @BR10
  Scenario: Readings received when the scooter is not in use do not count
    Given the courier has an active use of scooter "AV-01" from store "Aveiro"
    And scooter "AV-01" reports that it is at 40.6415, -8.6538
    And the use of scooter "AV-01" has ended
    And scooter "AV-01" reports that it is at 40.6425, -8.6538
    And scooter "AV-01" reports that it is at 40.6435, -8.6538
    Then the use of scooter "AV-01" covers 0.111 km

  @BR10
  Scenario: A use that starts before midnight and ends after it keeps the distance it covered
    Given the courier has an active use of scooter "AV-01" from store "Aveiro"
    And the use of scooter "AV-01" started at 23:55
    And the time is 23:58
    And scooter "AV-01" reports that it is at 40.6400, -8.6500
    And the time is 00:05 the next day
    And scooter "AV-01" reports that it is at 40.6410, -8.6500
    Then the use of scooter "AV-01" covers 0.111 km
