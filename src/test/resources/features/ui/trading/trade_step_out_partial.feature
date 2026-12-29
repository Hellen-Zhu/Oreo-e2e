@playwright @ADO#trade_step_out_partial @ADO#trade_lifecycle
Feature: Trade Step Out Partial E2E
  As a Trader
  I want to view the correct trade status after a Step Out Partial event is processed
  So that I can confirm the trade has been partially stepped out in the system

  @ADO#positive @ADO#smoke @capability#stepOutPartial
  Scenario Outline: [TC-TRADE-STEP-OUT-PARTIAL-<product_type>-UI-001] <product_type> trade stepped out in part in the portal remains Live once the checker approves it
    Given a Live '<product_type>' trade exists in the blotter
    And maker is logged in to the trade portal
    When perform the Step Out Partial event on the '<product_type>' trade
    Then the 'StepOutPartial' event is submitted successfully
    And the trade is pending checker approval in trade details
    When maker logs out and checker logs in to the trade portal
    And approves the trade from the trade detail page
    Then the trade is approved successfully
    And the trade is Live with the notional left after the step out in trade details

    Examples:
      | product_type    |
      | FX_TRF          |
      | FX_CO           |
      | FX_FSB          |
      | FX_PSCRIPT_TRF  |
      | FX_ACCUMULATOR  |
      | FX_PSCRIPT_EASO |
      | FX_PSCRIPT_BOBO |
      | FX_PSCRIPT_CCK  |
      | FX_PSCRIPT_VBD  |
