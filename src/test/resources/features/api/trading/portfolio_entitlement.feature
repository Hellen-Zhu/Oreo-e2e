# Draft: every scenario is @wip until the rule is confirmed. Open:
# - the outsider, a maker with no entitlement to the portfolio the maker books in: no account yet, so no role (TestUser)
# - the check is made once for every lifecycle event, so Cancellation stands for them all (API-003)
# - what a refused request answers: permission denied is assumed, for viewing a trade too (API-005)
# - whether the checker's approval and rejection are checked as well
# - trades of other portfolios are left out of the blotter: no scenario yet, its request is not given
@api @ADO#portfolio_entitlement @ADO#trade_lifecycle
Feature: Portfolio Entitlement API
  As a portfolio owner
  I want only entitled users to view, book and change the trades of my portfolio
  So that nobody acts on a portfolio they have no access to

  @ADO#negative @ADO#regression @wip
  Scenario: [TC-PORTFOLIO-ENTITLEMENT-API-001] Trade creation is rejected for a maker without entitlement to its portfolio
    Given outsider has valid data for 'FX_TRF' New trade submission
    When performs the Trade Creation action via api
    Then the 'trade creation' request is rejected with permission denied

  @ADO#negative @ADO#regression @wip
  Scenario: [TC-PORTFOLIO-ENTITLEMENT-API-002] Amendment is rejected for a maker without entitlement to the trade's portfolio
    Given a live 'FX_TRF' trade is created via api
    When outsider has valid data for Trade Amendment
    And performs the Trade Amendment action via api
    Then the 'Trade Amendment' request is rejected with permission denied
    When maker retrieves the trade
    Then the trade basic status is 'Live'

  @ADO#negative @ADO#regression @wip
  Scenario: [TC-PORTFOLIO-ENTITLEMENT-API-003] Lifecycle event is rejected for a maker without entitlement to the trade's portfolio
    Given a live 'FX_TRF' trade is created via api
    When outsider has valid data for the 'Cancellation' event
    And performs the 'Cancellation' event via api
    Then the 'Cancellation' event is rejected with permission denied
    When maker retrieves the trade
    Then the trade basic status is 'Live'

  @ADO#negative @ADO#regression @wip
  Scenario: [TC-PORTFOLIO-ENTITLEMENT-API-004] Portfolio reassignment is rejected when the maker has no entitlement to the new portfolio
    Given a live 'FX_TRF' trade is created via api
    When maker has valid data with 'a new portfolio outside the entitlement' for the 'PortfolioReassignment' event
    And performs the 'PortfolioReassignment' event via api
    Then the 'PortfolioReassignment' event is rejected with permission denied
    When maker retrieves the trade
    Then the trade basic status is 'Live'

  @ADO#negative @ADO#regression @wip
  Scenario: [TC-PORTFOLIO-ENTITLEMENT-API-005] Trade details are refused to a maker without entitlement to the trade's portfolio
    Given a live 'FX_TRF' trade is created via api
    When outsider retrieves the trade
    Then the 'trade details' request is rejected with permission denied

  @ADO#positive @ADO#regression @wip
  Scenario: [TC-PORTFOLIO-ENTITLEMENT-API-006] Maker is given the portfolios they are entitled to book in
    When maker retrieves their writable portfolios
    Then the 'writable portfolios' are retrieved successfully
