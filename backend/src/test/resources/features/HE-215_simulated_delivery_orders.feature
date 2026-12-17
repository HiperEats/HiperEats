@HE-215
Feature: Simulated delivery orders
  As a courier, I want each booking to be for a delivery order that the platform knows, so that the
  delivery distance checked by BR1, BR2 and BR14 comes from the order and not from what I type.

  Background:
    Given a courier who works at store "Aveiro" with a shift from 18:00 to 22:00
    And store "Aveiro" is at 40.6405, -8.6538 and the order generator calls it "AV"
    And the courier is logged in
    And the time is 19:40

  Scenario: The platform stores an order of the generator with the distance from its store
    When the order generator sends an order for "AV" to "Rua Direita 10, Aveiro" at 40.6495, -8.6538
    Then the courier sees an open order to "Rua Direita 10, Aveiro" 1.00 km away

  Scenario: An order the generator sends twice is stored once
    When the order generator sends the same order for "AV" twice
    Then the courier sees 1 open order

  Scenario: An order for a store the platform does not know is dropped
    When the order generator sends an order for "ZZ" to "Rua Direita 10, Aveiro" at 40.6495, -8.6538
    Then the courier sees 0 open orders

  @BR14
  Scenario: The distance checked is the order's, not the one the courier sends
    Given store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    And an order of store "Aveiro" to "Rua de Aveiro 5" 2.50 km away
    When the courier starts a use of "AV-01" for the order, saying it is 1 km away
    Then the booking is refused because it needs a long-range scooter

  @BR1 @BR2
  Scenario Outline: A use for an order is checked against the order's distance
    Given store "Aveiro" has an available long-range scooter "AV-08" with battery <battery> %
    And an order of store "Aveiro" to "Rua de Aveiro 5" <distance> km away
    When the courier starts a use of "AV-08" for the order
    Then the booking <result>

    # Long range: 1 % = 0.5 km; 3 km needs 2 x 3 x 1.2 = 7.2 km (15 % gives 7.5 km, 14 % gives 7.0 km).
    Examples:
      | distance | battery | result                                                |
      | 3.00     | 15      | is accepted                                           |
      | 3.00     | 14      | is refused because the battery is not enough          |
      | 3.01     | 100     | is refused because the address is outside the radius |

  Scenario: A reservation is for an order and keeps its address and distance
    Given store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    And an order of store "Aveiro" to "Rua de Aveiro 5" 1.20 km away
    When the courier reserves "AV-01" for the order
    Then the booking is accepted
    And the booking is for "Rua de Aveiro 5" 1.20 km away
    And the courier sees 0 open orders

  Scenario: An order that does not exist cannot be booked
    Given store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    When the courier starts a use of "AV-01" for an order that does not exist
    Then the booking is refused because the order does not exist
    And scooter "AV-01" is still available

  Scenario: An order of another store cannot be booked
    Given store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    And an order of store "Ílhavo" to "Rua de Ílhavo 5" 1 km away
    When the courier starts a use of "AV-01" for the order
    Then the booking is refused because the order is for another store
    And scooter "AV-01" is still available

  Scenario: An order another courier has taken cannot be booked
    Given store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    And store "Aveiro" has an available standard scooter "AV-02" with battery 80 %
    And an order of store "Aveiro" to "Rua de Aveiro 5" 1 km away
    And another courier of store "Aveiro" is on shift
    And the other courier reserved "AV-02" for the order
    When the courier starts a use of "AV-01" for the order
    Then the booking is refused because the order is already taken
    And scooter "AV-01" is still available

  Scenario: An order is open again when its reservation is cancelled
    Given store "Aveiro" has an available standard scooter "AV-01" with battery 80 %
    And an order of store "Aveiro" to "Rua de Aveiro 5" 1 km away
    And the courier reserves "AV-01" for the order
    When the courier cancels the reservation
    Then the courier sees 1 open order
