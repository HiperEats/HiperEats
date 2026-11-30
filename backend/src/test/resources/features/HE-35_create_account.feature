@HE-35 @wip
Feature: Create account
  As an admin, I want to create an account with a role, so that each person gets only the access their job needs.

  Background:
    Given a user logged in with the role admin

  Scenario: A courier account belongs to one store
    When the admin creates an account for "rita@example.test" with the role courier at store "Aveiro"
    Then the account is created with the role courier
    And the account belongs to store "Aveiro"

  Scenario: A courier account without a store is refused
    When the admin creates an account for "rita@example.test" with the role courier and no store
    Then the account is refused

  Scenario: An email already in use is refused
    Given an account for "rita@example.test" already exists
    When the admin creates an account for "rita@example.test" with the role courier at store "Aveiro"
    Then the account is refused because the email is already in use

  Scenario: Only an admin can create accounts
    Given a user logged in with the role operator
    When the user creates an account for "new@example.test" with the role courier at store "Aveiro"
    Then the request is forbidden

  Scenario: A technician account without a store is refused
    When the admin creates an account for "tiago@example.test" with the role technician and no store
    Then the account is refused

  Scenario Outline: Operator, chain manager and admin accounts have no store
    When the admin creates an account for "<email>" with the role <role> and no store
    Then the account is created with the role <role>
    And the account belongs to no store

    Examples:
      | email                | role          |
      | op@example.test      | operator      |
      | helena@example.test  | chain manager |
      | sofia@example.test   | admin         |

  Scenario: An email already in use is refused whatever its case
    Given an account for "rita@example.test" already exists
    When the admin creates an account for "Rita@Example.TEST" with the role courier at store "Aveiro"
    Then the account is refused because the email is already in use

  Scenario Outline: Invalid data is refused
    When the admin creates an account for "<email>" with the role <role> at store "<store>"
    Then the account is refused because <reason>

    Examples:
      | email             | role    | store  | reason                     |
      | not-an-email      | courier | Aveiro | the email is not valid     |
      | new@example.test  | pilot   | Aveiro | the role does not exist    |
      | new@example.test  | courier | Porto  | the store does not exist   |

  Scenario: The new account can log in and sees only its role
    Given the admin created an account for "rita@example.test" with the role courier at store "Aveiro" and an initial password
    When "rita@example.test" logs in with that password
    Then the log-in succeeds with the role courier
