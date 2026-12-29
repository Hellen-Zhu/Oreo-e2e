@playwright @ADO#trade_partial_termination @ADO#trade_lifecycle
Feature: Trade Partial Termination E2E
  As a Trader
  I want to view the updated notional and trade state after a PartialTermination event is processed
  So that I can confirm the trade reflects the correct remaining position

  @ADO#positive @ADO#smoke @capability#partialTermination
  Scenario Outline: [TC-TRADE-PARTIAL-TERMINATION-<product_type>-UI-001] <product_type> trade partially terminated in the portal is Live with the reduced notional once the checker approves it
    Given a Live '<product_type>' trade exists in the blotter
    And maker is logged in to the trade portal
    When perform Partial Termination event on the '<product_type>' trade
    Then the 'PartialTermination' event is submitted successfully
    And the trade is pending checker approval in trade details
    When maker logs out and checker logs in to the trade portal
    And approves the trade from the trade detail page
    Then the trade is approved successfully
    And the trade notional reflects the partial termination reduction in trade detail page

    Examples:
      | product_type    |
      | FX_TRF          |
      | FX_CO           |
      | FX_FSB          |
      | FX_PSCRIPT_TRF  |
      | FX_ARO          |
      | FX_ASO          |
      | FX_FF           |
      | FX_RAO          |
      | FX_RVO          |
      | FX_AO           |
      | FX_ACCUMULATOR  |
      | FX_PSCRIPT_EASO |
      | FX_PSCRIPT_BOBO |
      | FX_PSCRIPT_CCK  |
      | FX_PSCRIPT_VBD  |
