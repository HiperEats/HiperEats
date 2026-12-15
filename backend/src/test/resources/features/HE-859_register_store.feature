@HE-859
Feature: Register a store
  As an operator, I want to register a store with its address, location and fleet capacity, so that its scooters can be registered and its couriers can get accounts.

  Background:
    Given a user logged in with the role operator

  Scenario: A new store is registered with its address, location and fleet capacity
    When the operator registers the store "Glicínias" at "Rua Direita 10, Aveiro", located at 40.6405, -8.6538, with capacity 12
    Then the store "Glicínias" is registered at "Rua Direita 10, Aveiro", located at 40.6405, -8.6538, with capacity 12
    And the store "Glicínias" is among the stores of the platform

  Scenario: A store name already in use is refused
    Given the operator registered the store "Glicínias" with capacity 12
    When the operator registers the store "glicínias" at "Avenida Central 1, Aveiro", located at 40.64, -8.65, with capacity 5
    Then the store registration is refused because the name is already in use

  @BR13
  Scenario: A store with a fleet capacity below 1 is refused
    When the operator registers the store "Glicínias" at "Rua Direita 10, Aveiro", located at 40.6405, -8.6538, with capacity 0
    Then the store registration is refused as invalid

  Scenario Outline: A store without its <field> is refused
    When the operator registers the store "Glicínias" with no <field>
    Then the store registration is refused as invalid

    Examples:
      | field         |
      | address       |
      | latitude      |
      | longitude     |
      | fleetCapacity |

  @BR13
  Scenario: The new store receives scooters up to its fleet capacity
    Given the operator registered the store "Glicínias" with capacity 1
    When the operator registers a standard scooter at store "Glicínias"
    Then the scooter is registered at store "Glicínias"
    When the operator registers another standard scooter at store "Glicínias"
    Then the scooter is refused because store "Glicínias" is at its fleet capacity

  @BR2 @BR12
  Scenario: The location of the new store is where its parking area and its delivery radius are measured from
    Given the operator registered the store "Glicínias" at "Rua Direita 10, Aveiro", located at 40.6405, -8.6538, with capacity 12
    Then the platform places store "Glicínias" at 40.6405, -8.6538

  Scenario Outline: Only an operator registers a store
    Given a user logged in with the role <role>
    When the user registers the store "Glicínias"
    Then the request is forbidden

    Examples:
      | role          |
      | courier       |
      | technician    |
      | chain manager |
      | admin         |

  Scenario: A store cannot be registered without logging in
    When a client registers the store "Glicínias" without logging in
    Then the request is refused as not authenticated
