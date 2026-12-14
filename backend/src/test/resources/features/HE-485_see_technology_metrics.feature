@HE-485
Feature: See the technology-facing metrics
  As a client manager, I want to see API latency, error rate and telemetry lag, so that I know the
  platform meets its SLOs.

  # Values come from the platform metrics that Prometheus reads (HE-478), over the last 5 minutes,
  # with the limits of docs/slos.md and the queries of the alerts on the SLOs. Assumptions, to confirm
  # with the Product Owner: the admin sees them too, as the business KPIs (HE-484); a metric at its
  # limit, as the page shows it (2 decimals), meets its SLO, as in the alerts; with no requests in the
  # window a metric has no value and is not highlighted.

  Background:
    Given a user logged in with the role chain manager

  Scenario: The latency and the server errors of each critical flow, and the telemetry lag, are shown with their SLO
    Given the latency of "Start a use" is 320 ms
    And the server errors of "Start a use" are 0.5 %
    And the server errors of "Log in" are 0.2 %
    And the server errors of "Whole API" are 0.4 %
    And the telemetry lag of "Scooter telemetry" is 1.5 s
    When the user opens the technology metrics
    Then the latency of "Start a use" shows 320 ms against SLO1, at most 500 ms
    And the server errors of "Start a use" show 0.5 % against SLO5, at most 1 %
    And the server errors of "Log in" show 0.2 % against SLO6, at most 1 %
    And the server errors of "Whole API" show 0.4 % against SLO5, at most 1 %
    And the telemetry lag of "Scooter telemetry" shows 1.5 s against SLO2, at most 5 s
    And the metrics are over the last 5 minutes

  Scenario Outline: A metric above its SLO is highlighted
    Given the <kind> of "<flow>" is <value> <unit>
    When the user opens the technology metrics
    Then the <kind> of "<flow>" is <result>

    Examples:
      | kind          | flow                   | value  | unit | result         |
      | latency       | Start a use            | 500    | ms   | within its SLO |
      | latency       | Start a use            | 500.01 | ms   | above its SLO  |
      | latency       | Log in                 | 1000   | ms   | within its SLO |
      | latency       | Log in                 | 1001   | ms   | above its SLO  |
      | latency       | Operator dashboard     | 1001   | ms   | above its SLO  |
      | latency       | Reports                | 1001   | ms   | above its SLO  |
      | latency       | See available scooters | 501    | ms   | above its SLO  |
      | server errors | Start a use            | 1      | %    | within its SLO |
      | server errors | Start a use            | 1.1    | %    | above its SLO  |
      | server errors | Log in                 | 1.1    | %    | above its SLO  |
      | server errors | See my shift           | 1.1    | %    | above its SLO  |
      | server errors | Whole API              | 1      | %    | within its SLO |
      | server errors | Whole API              | 1.1    | %    | above its SLO  |
      | telemetry lag | Scooter telemetry      | 5      | s    | within its SLO |
      | telemetry lag | Scooter telemetry      | 5.1    | s    | above its SLO  |

  Scenario: The errors of one flow are highlighted even when the whole API is within its SLO
    Given the server errors of "Log in" are 5 %
    And the server errors of "Whole API" are 0.1 %
    When the user opens the technology metrics
    Then the server errors of "Log in" is above its SLO
    And the server errors of "Whole API" is within its SLO

  Scenario: A metric with no requests in the window has no value and is not highlighted
    Given the latency of "End a use" had no requests
    When the user opens the technology metrics
    Then the latency of "End a use" has no value
    And the latency of "End a use" is within its SLO

  Scenario: The metrics cannot be read when Prometheus is down
    Given the platform metrics cannot be read
    When the user opens the technology metrics
    Then the technology metrics are unavailable

  Scenario Outline: Only the chain manager and the admin see the technology metrics
    Given a user logged in with the role <role>
    When the user opens the technology metrics
    Then the technology metrics request is <result>

    Examples:
      | role          | result    |
      | chain manager | allowed   |
      | admin         | allowed   |
      | operator      | forbidden |
      | technician    | forbidden |
      | courier       | forbidden |
