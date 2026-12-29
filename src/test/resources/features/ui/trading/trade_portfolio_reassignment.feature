@playwright @ADO#trade_portfolio_reassignment @ADO#trade_lifecycle
Feature: Trade Portfolio Reassignment E2E
  As a Trader
  I want to view the updated portfolio assignment in the trade view after a PortfolioReassignment event is processed
  So that portfolio changes for CorrOption trades are accurately reflected in the UI

  @ADO#positive @ADO#smoke @capability#portfolioReassignment
  Scenario Outline: [TC-TRADE-PORTFOLIO-REASSIGNMENT-<product_type>-UI-001] <product_type> trade reassigned in the portal is Live in the new portfolio once the checker approves it
    Given a Live '<product_type>' trade exists in the blotter
    And maker is logged in to the trade portal
    When perform Portfolio Reassignment event on the '<product_type>' trade
    Then the 'PortfolioReassignment' event is submitted successfully
    And the trade is pending checker approval in trade details
    When maker logs out and checker logs in to the trade portal
    And approves the trade from the trade detail page
    Then the trade is approved successfully
    And the trade details show the updated portfolio assignment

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
