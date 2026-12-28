@playwright @ADO#trade_novation_partial_remaining @ADO#trade_lifecycle
Feature: Trade Partial Novation Remaining Party E2E
  As a Trader
  I want to view the correct trade status after a Partial Novation Remaining event is processed
  So that I can confirm the trade has been partially novated in the system

  @ADO#positive @ADO#smoke @capability#partialNovationRemaining
  Scenario Outline: [TC-TRADE-PARTIAL-NOVATION-REMAINING-<product_type>-UI-001] <product_type> trade partially novated in the portal is Live with the remaining notional once the checker approves it
    Given a Live '<product_type>' trade exists in the blotter
    And maker is logged in to the trade portal
    When perform the Partial Novation Remaining event on the '<product_type>' trade from portal page
#    Then the partial novation remaining is submitted successfully
    Then the trade is pending checker approval
    When maker logs out and checker logs in to the trade portal
    And approves the trade from the trade detail page
    Then the trade is approved successfully
    And trade is partially novated with remaining notional retained and counterparty transferred for '<product_type>'

    Examples:
      | product_type    |
      | FX_TRF          |
      | FX_CO           |
      | FX_FSB          |
      | FX_PSCRIPT_TRF  |
      | FX_FF           |
      | FX_RVO          |
      | FX_AO           |
      | FX_ACCUMULATOR  |
      | FX_PSCRIPT_EASO |
      | FX_PSCRIPT_BOBO |
      | FX_PSCRIPT_CCK  |
      | FX_PSCRIPT_VBD  |

  @ADO#positive @ADO#smoke
  Scenario: [TC-TRADE-PARTIAL-NOVATION-REMAINING-UI-002] FX_FSB trade partially novated from the trade detail page is pending checker approval
    Given a Live 'FX_FSB' trade exists in the blotter
    And maker is logged in to the trade portal
    When perform the Partial Novation Remaining event on the 'FX_FSB' trade from detail page
    Then the trade is pending checker approval in trade details
