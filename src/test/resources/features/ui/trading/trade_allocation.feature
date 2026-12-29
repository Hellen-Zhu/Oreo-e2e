@playwright @ADO#trade_allocation @ADO#trade_lifecycle
Feature: Trade Allocation E2E
  As a Trader
  I want to allocate a Live FX TRF trade in the portal
  So that the notional is distributed across sub-trades and submitted for Checker approval

  @ADO#positive @ADO#smoke @capability#allocation
  Scenario Outline: [TC-TRADE-ALLOCATION-<product_type>-UI-001] <product_type> trade split into two equal sub-trades in the portal is Dead once the checker approves it
    Given a Live '<product_type>' trade exists in the blotter
    And maker is logged in to the trade portal
    When perform equal allocation for the trade
    Then the 'Allocation' event is submitted successfully
    And the trade is pending checker approval in trade details
    When maker logs out and checker logs in to the trade portal
    And approves the trade from the trade detail page
    Then the trade is approved successfully
    And the trade is closed as Dead in trade details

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

  @ADO#positive @ADO#regression
  Scenario: [TC-TRADE-ALLOCATION-UI-002] Live trade split into four sub-trades with a 30/30/30/10 allocation is pending checker approval
    Given a Live 'FX_TRF' trade exists in the blotter
    And maker is logged in to the trade portal
    When perform unequal allocation for the trade
    Then the 'Allocation' event is submitted successfully
    And the trade is pending checker approval in trade details
