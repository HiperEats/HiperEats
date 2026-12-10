@HE-198
Feature: Distance of each use from telemetry
  As a chain manager, I want the kilometres of each use computed from the scooter's positions,
  so that the usage report charges the right kilometres.

  Background:
    Given a courier who works at store "Aveiro"
    And the courier is logged in

  @BR10
  Scenario: The distance of a use is the sum of the distances between its consecutive positions
    Given the courier has started a use of scooter "AV-01" at 2026-11-25 12:00
    And scooter "AV-01" reports that it is at 40.6400, -8.6500 at 2026-11-25 12:01
    And scooter "AV-01" reports that it is at 40.6410, -8.6500 at 2026-11-25 12:02
    And scooter "AV-01" reports that it is at 40.6420, -8.6500 at 2026-11-25 12:03
    When the courier ends the use at 2026-11-25 12:04
    Then the use covers 0.222 km

  @BR10
  Scenario: A use with no change of position covers 0 km
    Given the courier has started a use of scooter "AV-01" at 2026-11-25 12:00
    And scooter "AV-01" reports that it is at 40.6400, -8.6500 at 2026-11-25 12:01
    And scooter "AV-01" reports that it is at 40.6400, -8.6500 at 2026-11-25 12:02
    When the courier ends the use at 2026-11-25 12:03
    Then the use covers 0 km

  @BR10
  Scenario: Readings received when the scooter is not in use do not count
    Given the courier has started a use of scooter "AV-01" at 2026-11-25 12:00
    And the courier ends the use at 2026-11-25 12:10
    And scooter "AV-01" reports that it is at 40.6400, -8.6500 at 2026-11-25 12:20
    And scooter "AV-01" reports that it is at 40.6410, -8.6500 at 2026-11-25 12:21
    Then the use covers 0 km

  @BR10
  Scenario: A use that starts before midnight and ends after it counts on the day it started
    Given the courier has started a use of scooter "AV-01" at 2026-11-25 23:55
    And scooter "AV-01" reports that it is at 40.6400, -8.6500 at 2026-11-25 23:58
    And scooter "AV-01" reports that it is at 40.6410, -8.6500 at 2026-11-26 00:05
    When the courier ends the use at 2026-11-26 00:10
    Then the use covers 0.111 km
    And the use is on the day 2026-11-25
