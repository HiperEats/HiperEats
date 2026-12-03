@HE-214
Feature: See my shift
  As a courier, I want to see my shift, so that I know when I can take a scooter.

  # Shifts are loaded as data: no endpoint creates or changes them (shift planning is out of scope).
  # Times are in Europe/Lisbon; the time of each scenario is set first, so "today" cannot change
  # during it. The 401 without a token and the 405 for changing a shift are covered by the web slice
  # test CourierControllerTest, and the demo data and the table by DemoShiftsIT and ShiftRepositoryIT.

  Scenario: A courier with a shift today sees its start and end
    Given the time is 12:00
    And a user logged in with the role courier
    And the courier has a shift today from 18:00 to 22:00
    When the courier asks for their shift
    Then the courier sees a shift today from 18:00 to 22:00

  Scenario: A courier with two shifts today sees both
    Given the time is 09:00
    And a user logged in with the role courier
    And the courier has a shift today from 11:00 to 15:00
    And the courier has a shift today from 18:00 to 22:00
    When the courier asks for their shift
    Then the courier sees a shift today from 11:00 to 15:00
    And the courier sees a shift today from 18:00 to 22:00

  Scenario: A courier with no shift today is told so
    Given the time is 12:00
    And a user logged in with the role courier
    And the courier has a shift tomorrow from 18:00 to 22:00
    When the courier asks for their shift
    Then the courier is told they have no shift today

  @BR3
  Scenario Outline: A moment is inside a shift from its start, included, to its end, excluded
    Given the time is <time>
    And a user logged in with the role courier
    And the courier has a shift today from 18:00 to 22:00
    When the courier asks for their shift
    Then the courier <result>

    Examples:
      | time  | result           |
      | 17:59 | is not on shift  |
      | 18:00 | is on shift      |
      | 21:59 | is on shift      |
      | 22:00 | is not on shift  |

  Scenario: The courier sees today's date with the shifts
    Given the time is 12:00
    And a user logged in with the role courier
    When the courier asks for their shift
    Then the courier sees today's date

  @BR3
  Scenario Outline: The courier sees which shifts are over, in progress and still to come
    Given the time is <time>
    And a user logged in with the role courier
    And the courier has a shift today from 11:00 to 15:00
    And the courier has a shift today from 18:00 to 22:00
    When the courier asks for their shift
    Then the shift from 11:00 to 15:00 is <first>
    And the shift from 18:00 to 22:00 is <second>

    Examples:
      | time  | first         | second        |
      | 10:59 | still to come | still to come |
      | 11:00 | in progress   | still to come |
      | 16:00 | over          | still to come |
      | 19:00 | over          | in progress   |
      | 22:00 | over          | over          |

  Scenario Outline: A user who is not a courier cannot see a shift
    Given a user logged in with the role <role>
    When the user asks for their shift
    Then the shift is refused because the user is not a courier

    Examples:
      | role          |
      | operator      |
      | technician    |
      | chain manager |
      | admin         |
