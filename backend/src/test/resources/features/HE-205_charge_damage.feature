@HE-205
Feature: Charge a damaged or missing scooter to the chain
  As HiperEats, I want a scooter damaged by negligence or missing to be charged to the chain at its contract value, so that the loss is covered.

  Background:
    Given an open maintenance ticket for a scooter
    And a user logged in with the role technician
    And the ticket is already assigned to the logged-in user

  @BR11
  Scenario: Closing a ticket with a standard scooter damaged by negligence charges the chain € 600
    When the logged-in user closes the ticket with damage "NEGLIGENCE"
    Then the closing succeeds
    And a charge of € 600 for the damage is recorded as PAID
    And the payment gateway received one charge of € 600
    And the ticket records the damage as NEGLIGENCE

  @BR11
  Scenario: A long range scooter missing at closing charges the chain € 900 and is inactive until it is found
    Given the scooter of the ticket is a long range scooter
    When the logged-in user closes the ticket with damage "MISSING"
    Then the closing succeeds
    And the scooter of the ticket is inactive
    And a charge of € 900 for the damage is recorded as PAID
    And the payment gateway received one charge of € 900
    And the ticket records the damage as MISSING

  @BR11
  Scenario: Closing a ticket without damage charges nothing
    When the logged-in user closes the ticket
    Then the closing succeeds
    And no damage charge is recorded
    And the payment gateway received no charge
    And the ticket records the damage as NONE

  @BR11
  Scenario: The same ticket never creates two damage charges
    Given the logged-in user closes the ticket with damage "NEGLIGENCE"
    When the logged-in user closes the ticket again with damage "MISSING"
    Then the closing is refused with status 409
    And a charge of € 600 for the damage is recorded as PAID
    And the payment gateway received one charge of € 600

  @BR11
  Scenario: The damage charge is billed to the chain, never to a courier
    Given the logged-in user closes the ticket with damage "NEGLIGENCE"
    And a user logged in with the role chain manager
    When the chain manager lists the charges
    Then the list has a damage charge of € 600 for the ticket with status PAID
    And every charge of the list is billed to the chain

  @BR11
  Scenario: A courier cannot see the damage charges
    Given the logged-in user closes the ticket with damage "NEGLIGENCE"
    And a user logged in with the role courier
    When the courier lists the charges
    Then the request is forbidden

  @BR11
  Scenario: A payment refused by Stripe keeps the damage charge FAILED and the ticket closed
    Given the payment gateway refuses charges
    When the logged-in user closes the ticket with damage "NEGLIGENCE"
    Then the closing succeeds
    And the ticket is still resolved
    And the scooter of the ticket is available again
    And a charge of € 600 for the damage is recorded as FAILED
    And the payment gateway was asked for the charge only once
