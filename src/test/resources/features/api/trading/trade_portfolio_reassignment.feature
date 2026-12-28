@api @ADO#trade_portfolio_reassignment @ADO#trade_lifecycle
Feature: Trade Portfolio Reassignment Event API
  As a Trader
  I want to trigger portfolio reassignment events for live trades via API
  So that the trade's portfolio assignment is updated accurately in the system

  @ADO#positive @ADO#smoke @capability#portfolioReassignment
  Scenario Outline: [TC-TRADE-PORTFOLIO-REASSIGNMENT-<product_type>-API-001] PortfolioReassignment event updates portfolio assignment for an active <product_type> trade
    Given a live '<product_type>' trade is created via api
    When maker has valid data for the 'PortfolioReassignment' event
    And performs the 'PortfolioReassignment' event via api
    Then the 'PortfolioReassignment' event is submitted for checker approval
    When checker approves the pending task
    Then the trade is booked downstream and becomes 'Live' with all its details

    Examples:
      | product_type    |
      | FX_TRF          |
      | FX_CO           |
      | FX_FSB          |
      | FX_PSCRIPT_TRF  |
      | FX_ARO          |
      | FX_ASO          |
      | FXBO            |
      | FX_FF           |
      | FX_FVA          |
      | FX_OOS          |
      | FX_RAO          |
      | FX_RVO          |
      | FX_AO           |
      | FXStructure     |
      | FX_ACCUMULATOR  |
      | FX_PSCRIPT_EASO |
      | FX_PSCRIPT_BOBO |
      | FX_PSCRIPT_CCK  |
      | FX_PSCRIPT_VBD  |

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-PORTFOLIO-REASSIGNMENT-API-002] Invalid PortfolioReassignment event for a trade is rejected
    Given a live 'FX_TRF' trade is created via api
    When maker has invalid data for the 'PortfolioReassignment' event
    And performs the 'PortfolioReassignment' event via api
    Then the 'PortfolioReassignment' event is rejected with a validation error

  @ADO#positive @ADO#regression @expected#none
  Scenario: [TC-TRADE-PORTFOLIO-REASSIGNMENT-API-003] FX_TRF trade is Live again when the checker rejects its portfolio reassignment, its portfolio unchanged
    Given a live 'FX_TRF' trade is created via api
    And the original portfolio of the trade is noted
    When maker has valid data for the 'PortfolioReassignment' event
    And performs the 'PortfolioReassignment' event via api
    Then the 'PortfolioReassignment' event is submitted for checker approval
    When checker rejects the pending task
    And maker retrieves the trade
    Then the trade is Live with its original portfolio
