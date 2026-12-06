@HE-35
Feature: Create account
  As an admin, I want to create an account with a role, so that each person gets only the access their job needs.

  Background:
    Given a user logged in with the role admin
    And a store "Aveiro"

  Scenario: A courier account belongs to one store
    When the admin creates an account for "rita@example.test" with the role courier at store "Aveiro"
    Then the account is created with the role courier
    And the account belongs to store "Aveiro"

  Scenario: A courier account without a store is refused
    When the admin creates an account for "rita@example.test" with the role courier and no store
    Then the account is refused because the role needs a store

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
    Then the account is refused because the role needs a store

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
      | new@example.test  | courier | Porto  | the store does not exist   |

  Scenario: An unknown role is refused
    When the admin creates an account for "new@example.test" with the unknown role "pilot" at store "Aveiro"
    Then the account is refused because the role does not exist

  Scenario Outline: The initial password has at least 8 characters and is not the email
    When the admin creates an account for "rita@example.test" with the role courier at store "Aveiro" and the initial password "<password>"
    Then the account <result>

    Examples:
      | password          | result                                                    |
      | Short-1           | is refused because the password does not meet the policy |
      | Short-12          | is created with the role courier                          |
      | rita@example.test | is refused because the password does not meet the policy |

  Scenario: The new account can log in and sees only its role
    Given the admin created an account for "rita@example.test" with the role courier at store "Aveiro" and the initial password "Secret-123"
    When "rita@example.test" logs in with password "Secret-123"
    Then the login succeeds with the role courier
