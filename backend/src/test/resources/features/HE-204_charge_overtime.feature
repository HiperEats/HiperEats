@HE-204
Feature: Charge overtime to the chain
  As a chain manager, I want overtime charged to the chain through Stripe in test mode, so that extra use is paid by the chain and never by the courier.

  Background:
    Given a courier who works at store "Aveiro"
    And the courier is logged in
    And the courier has an active use of scooter "AV-01" from store "Aveiro"

  @BR7
  Scenario Outline: Overtime after the grace period is sent to Stripe as a charge to the chain
    Given the use has <overtime> minutes of overtime
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 60 %
    When the courier ends the use
    Then the use ends
    And a charge of € <charge> for the overtime is recorded as PAID
    And the payment gateway received one charge of € <charge>

    Examples:
      | overtime | charge |
      | 16       | 2      |
      | 30       | 2      |
      | 31       | 4      |

  @BR7
  Scenario: Overtime within the grace period creates no charge
    Given the use has 15 minutes of overtime
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 60 %
    When the courier ends the use
    Then the use ends
    And no charge is recorded for the use
    And the payment gateway received no charge

  @BR7
  Scenario: A payment refused by Stripe keeps the charge FAILED and the use still ends
    Given the payment gateway refuses charges
    And the use has 31 minutes of overtime
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 60 %
    When the courier ends the use
    Then the use ends
    And scooter "AV-01" is available
    And a charge of € 4 for the overtime is recorded as FAILED
    And the payment gateway was asked for the charge only once

  @BR7
  Scenario: A payment that Stripe does not answer keeps the charge FAILED and the use still ends
    Given the payment gateway does not answer
    And the use has 16 minutes of overtime
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 60 %
    When the courier ends the use
    Then the use ends
    And a charge of € 2 for the overtime is recorded as FAILED
    And the payment gateway was asked for the charge only once

  @BR7
  Scenario: The failed charge is listed with the charges of the chain, billed to the chain
    Given the payment gateway refuses charges
    And the use has 31 minutes of overtime
    And scooter "AV-01" reports that it is locked 10 m from store "Aveiro" with battery 60 %
    When the courier ends the use
    And a user logged in with the role chain manager
    And the chain manager lists the charges
    Then the list has a charge of € 4 for the use with status FAILED
    And every charge of the list is billed to the chain

  @BR7
  Scenario: A courier cannot list the charges
    When the courier lists the charges
    Then the request is forbidden
