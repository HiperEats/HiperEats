@HE-32 @wip
Feature: Start use
  As a courier, I want to start using a scooter right away, so that I can leave with the order.

  Background:
    Given a courier who works at store "Aveiro" with a shift from 18:00 to 22:00
    And the courier is logged in
    And store "Aveiro" has an available standard scooter "AV-01" with battery 80 %

  @BR12
  Scenario: The use starts and the platform unlocks the scooter
    Given the time is 19:40
    When the courier starts a use of "AV-01" for a delivery 1 km away
    Then the use starts
    And scooter "AV-01" is in use
    And the platform sends an unlock command to "AV-01"

  @BR3
  Scenario Outline: A use can start only during the courier's shift
    Given the time is <time>
    When the courier starts a use of "AV-01" for a delivery 1 km away
    Then the use <result>

    Examples:
      | time  | result                                     |
      | 17:59 | is refused because it is outside the shift |
      | 18:00 | starts                                     |
      | 21:59 | starts                                     |
      | 22:00 | is refused because it is outside the shift |

  @BR4
  Scenario Outline: A courier with another active booking cannot start a use
    Given the time is 19:40
    And the courier already has an active <booking> of another scooter
    When the courier starts a use of "AV-01" for a delivery 1 km away
    Then the use is refused because the courier already has an active booking
    And scooter "AV-01" is still available

    Examples:
      | booking     |
      | use         |
      | reservation |

  @BR5 @BR12
  Scenario: The courier who reserved the scooter starts its use
    Given the courier reserved "AV-01" at 19:30:00 for a delivery 1 km away
    When the courier starts the use of "AV-01" at 19:40:00
    Then the use starts
    And scooter "AV-01" is in use
    And the platform sends an unlock command to "AV-01"

  @BR1
  Scenario Outline: The battery must cover the round trip plus a 20 % margin
    Given the time is 19:40
    And store "Aveiro" has an available long-range scooter "AV-08" with battery <battery> %
    When the courier starts a use of "AV-08" for a delivery <distance> km away
    Then the use <result>

    # Long range is 50 km at full battery (1 % = 0.5 km); the required range is 2 x distance x 1.2:
    # 7.2 km for 3 km (15 % gives 7.5 km, 14 % gives 7.0 km) and exactly 6.0 km for 2.5 km (12 %).
    Examples:
      | distance | battery | result                                       |
      | 3        | 15      | starts                                       |
      | 3        | 14      | is refused because the battery is not enough |
      | 2.5      | 12      | starts                                       |
      | 2.5      | 11      | is refused because the battery is not enough |

  @BR2
  Scenario Outline: The delivery address must be within the delivery radius of the store
    Given the time is 19:40
    And store "Aveiro" has an available long-range scooter "AV-08" with battery 100 %
    When the courier starts a use of "AV-08" for a delivery <distance> km away
    Then the use <result>

    Examples:
      | distance | result                                                |
      | 3.00     | starts                                                |
      | 3.01     | is refused because the address is outside the radius |

  @BR14
  Scenario Outline: A standard scooter serves deliveries up to 2 km
    Given the time is 19:40
    And store "Aveiro" has an available <type> scooter "AV-09" with battery 100 %
    When the courier starts a use of "AV-09" for a delivery <distance> km away
    Then the use <result>

    Examples:
      | type       | distance | result                                                    |
      | standard   | 2.00     | starts                                                    |
      | standard   | 2.01     | is refused because it needs a long-range scooter          |
      | long-range | 2.01     | starts                                                    |

  Scenario: A scooter that is not available cannot be used
    Given the time is 19:40
    And scooter "AV-01" is in maintenance
    When the courier starts a use of "AV-01" for a delivery 1 km away
    Then the use is refused because the scooter is not available

  Scenario: Two couriers start a use of the same scooter at the same time
    Given the time is 19:40
    And another courier of store "Aveiro" is on shift
    When both couriers start a use of "AV-01" for a delivery 1 km away at the same time
    Then exactly one use starts
    And the other courier is told that the scooter is not available

  @BR6
  Scenario: A courier cannot use a scooter of another store
    Given the time is 19:40
    And store "Ílhavo" has an available standard scooter "IL-01" with battery 80 %
    When the courier starts a use of "IL-01" for a delivery 1 km away
    Then the use is refused because the scooter belongs to another store

  Scenario: An unknown scooter cannot be used
    Given the time is 19:40
    When the courier starts a use of "XX-99" for a delivery 1 km away
    Then the use is refused because the scooter does not exist

  Scenario: Only a courier can start a use
    Given a user logged in with the role operator
    When the user starts a use of "AV-01" for a delivery 1 km away
    Then the request is forbidden
