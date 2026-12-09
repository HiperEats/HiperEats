@HE-33
Feature: Reserve scooter
  As a courier, I want to reserve a scooter, so that it is waiting for me when the order is ready.

  Background:
    Given a courier who works at store "Aveiro" with a shift from 18:00 to 22:00
    And the courier is logged in
    And store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    And the reservation validity is 15 minutes

  Scenario: Other couriers no longer see a reserved scooter
    Given the time is 19:00
    When the courier reserves "AV-01" for a delivery 1 km away
    Then scooter "AV-01" is reserved
    And another courier of store "Aveiro" does not see "AV-01" among the available scooters

  @BR5
  Scenario: The use starts at the last moment of the reservation
    Given the courier reserved "AV-01" at 19:00:00 for a delivery 1 km away
    When the courier starts the use of "AV-01" at 19:15:00
    Then the use starts

  @BR5
  Scenario: The reservation expires when the use does not start in time
    Given the courier reserved "AV-01" at 19:00:00 for a delivery 1 km away
    When the time is 19:15:01
    Then the reservation has expired
    And scooter "AV-01" is available

  @BR1
  Scenario Outline: The battery must cover the round trip plus a 20 % margin
    Given the time is 19:00
    And store "Aveiro" has an available long-range scooter "AV-08" with battery <battery> %
    When the courier reserves "AV-08" for a delivery <distance> km away
    Then the reservation <result>

    # Long range is 50 km at full battery (1 % = 0.5 km); the required range is 2 x distance x 1.2:
    # 7.2 km for 3 km (15 % gives 7.5 km, 14 % gives 7.0 km) and exactly 6.0 km for 2.5 km (12 %).
    Examples:
      | distance | battery | result                                       |
      | 3        | 15      | is accepted                                  |
      | 3        | 14      | is refused because the battery is not enough |
      | 2.5      | 12      | is accepted                                  |
      | 2.5      | 11      | is refused because the battery is not enough |

  @BR2
  Scenario Outline: The delivery address must be within the delivery radius of the store
    Given the time is 19:00
    And store "Aveiro" has an available long-range scooter "AV-08" with battery 100 %
    When the courier reserves "AV-08" for a delivery <distance> km away
    Then the reservation <result>

    Examples:
      | distance | result                                                |
      | 3.00     | is accepted                                           |
      | 3.01     | is refused because the address is outside the radius |

  @BR14
  Scenario Outline: A standard scooter serves deliveries up to 2 km
    Given the time is 19:00
    And store "Aveiro" has an available <type> scooter "AV-09" with battery 100 %
    When the courier reserves "AV-09" for a delivery <distance> km away
    Then the reservation <result>

    Examples:
      | type       | distance | result                                            |
      | standard   | 2.00     | is accepted                                       |
      | standard   | 2.01     | is refused because it needs a long-range scooter |
      | long-range | 2.01     | is accepted                                       |

  @BR3
  Scenario Outline: A scooter can be reserved only during the courier's shift
    Given the time is <time>
    When the courier reserves "AV-01" for a delivery 1 km away
    Then the reservation <result>

    Examples:
      | time  | result                                     |
      | 17:59 | is refused because it is outside the shift |
      | 18:00 | is accepted                                |
      | 21:59 | is accepted                                |
      | 22:00 | is refused because it is outside the shift |

  @BR4
  Scenario Outline: A courier with another active booking cannot reserve
    Given the time is 19:00
    And the courier already has an active <booking> of another scooter
    When the courier reserves "AV-01" for a delivery 1 km away
    Then the reservation is refused because the courier already has an active booking
    And scooter "AV-01" is still available

    Examples:
      | booking     |
      | use         |
      | reservation |

  @BR4 @BR5
  Scenario Outline: A reservation past its validity does not block the courier's next reservation
    Given the time is 19:00
    And the courier reserved "AV-01" at 19:00:00 for a delivery 1 km away
    And store "Aveiro" has an available standard scooter "AV-02" with battery 80 %
    When the time is 19:15:01
    And the courier reserves "<scooter>" for a delivery 1 km away
    Then the reservation is accepted
    And scooter "<scooter>" is reserved

    Examples:
      | scooter |
      | AV-02   |
      | AV-01   |

  @BR4 @BR5
  Scenario: A reservation still within its validity blocks the courier's next reservation
    Given the time is 19:00
    And the courier reserved "AV-01" at 19:00:00 for a delivery 1 km away
    And store "Aveiro" has an available standard scooter "AV-02" with battery 80 %
    When the time is 19:15:00
    And the courier reserves "AV-02" for a delivery 1 km away
    Then the reservation is refused because the courier already has an active booking
    And scooter "AV-02" is available

  Scenario: A scooter that is not available cannot be reserved
    Given the time is 19:00
    And scooter "AV-01" is in maintenance
    When the courier reserves "AV-01" for a delivery 1 km away
    Then the reservation is refused because the scooter is not available

  Scenario: Two couriers reserve the same scooter at the same time
    Given the time is 19:00
    And another courier of store "Aveiro" is on shift
    When both couriers reserve "AV-01" for a delivery 1 km away at the same time
    Then exactly one reservation is accepted
    And the other courier is told that the scooter is not available

  @BR6
  Scenario: A courier cannot reserve a scooter of another store
    Given the time is 19:00
    And store "Ílhavo" has an available standard scooter "IL-01" with battery 80 %
    When the courier reserves "IL-01" for a delivery 1 km away
    Then the reservation is refused because the scooter belongs to another store

  Scenario: An unknown scooter cannot be reserved
    Given the time is 19:00
    When the courier reserves "XX-99" for a delivery 1 km away
    Then the reservation is refused because the scooter does not exist

  Scenario: Only a courier can reserve a scooter
    Given a user logged in with the role operator
    When the user reserves "AV-01" for a delivery 1 km away
    Then the request is forbidden
