@playwright @ADO#trade_novation_remaining @ADO#trade_lifecycle
Feature: Trade Novation Remaining E2E
  As a Trader
  I want to view the correct trade status after a Novation Remaining event is processed
  So that I can confirm the trade has been partially novated in the system

  @ADO#positive @ADO#smoke @capability#novationRemaining
  Scenario Outline: [TC-TRADE-NOVATION-REMAINING-<product_type>-UI-001] <product_type> trade novated in the portal is Dead and its new trade Live once the checker approves it
    Given a Live '<product_type>' trade exists in the blotter
    And maker is logged in to the trade portal
    When perform the Novation Remaining event on the '<product_type>' trade
    Then the novation remaining is submitted successfully
    And the trade is pending checker approval
    When maker logs out and checker logs in to the trade portal
    And approves the trade from the trade detail page
    Then the trade is approved successfully
    And the original trade is closed as Dead and the new trade is Live in trade details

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
