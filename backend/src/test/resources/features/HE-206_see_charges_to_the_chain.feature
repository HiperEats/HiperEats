@HE-206
Feature: See the charges to the chain
  As a chain manager, I want to see the charges made to the chain, so that I can check them against the uses.

  Background:
    Given a courier who works at store "Aveiro"
    And the courier is logged in
    And the courier has an active use of scooter "AV-01" from store "Aveiro"

  Scenario: Each charge shows its type, its amount, its status, its scooter, its store and its date
    Given the use has 31 minutes of overtime
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 60 %
    When the courier ends the use
    And a user logged in with the role chain manager
    And the chain manager lists the charges
    Then the list has a charge of € 4 for the use with status PAID
    And the first charge of the list is of type OVERTIME for scooter "AV-01" from store "Aveiro"
    And the first charge of the list has a date

  Scenario: An admin can list the charges
    Given a user logged in with the role admin
    When the admin lists the charges
    Then the request is allowed

  Scenario: A technician cannot list the charges
    Given a user logged in with the role technician
    When the technician lists the charges
    Then the request is forbidden

  Scenario: Someone without a token cannot list the charges
    When someone without a token lists the charges
    Then the request is refused as not authenticated
