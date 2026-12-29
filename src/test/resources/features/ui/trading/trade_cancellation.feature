@playwright @ADO#trade_cancellation @ADO#trade_lifecycle
Feature: Trade Cancellation E2E
  As a Trader
  I want to cancel a live trade from the trade portal
  So that the cancellation persists correctly and the trade transitions through the correct lifecycle states

  @ADO#positive @ADO#smoke @capability#cancellation
  Scenario Outline: [TC-TRADE-CANCELLATION-<product_type>-UI-001] <product_type> trade cancelled in the portal is Dead once the checker approves it
    Given a Live '<product_type>' trade exists in the blotter
    And maker is logged in to the trade portal
    When perform cancellation for the trade from trade detail page
    Then the 'Withdrawal' event is submitted successfully
    And the cancellation request is pending checker approval in trade details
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

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-CANCELLATION-UI-002] Cancellation option is available for a Draft Pending Approval trade for maker
    Given a Draft Pending Approval 'FX_TRF' trade exists in the blotter
    And maker is logged in to the trade portal
    Then the Cancellation option is available for the Pending Approval trade


  @ADO#positive @ADO#regression
  Scenario: [TC-TRADE-CANCELLATION-UI-003] Checker sees Approve and Reject action options on a pending cancellation trade row
    Given a 'FX_TRF' trade in Pending Approval status with a Cancellation task is visible in the blotter

    When maker logs out and checker logs in to the trade portal
    And the Approve and Reject option is available for the trade

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-CANCELLATION-UI-004] Approve and Reject action options are absent for the trade submitter
    Given a 'FX_TRF' trade in Pending Approval status with a Cancellation task is visible in the blotter
    Then the Approve and Reject option is not available for the trade

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-CANCELLATION-UI-006] Cancellation option is not available for a Dead trade for maker
    Given a Dead 'FX_TRF' trade exists in the blotter
    And maker is logged in to the trade portal
    Then the Cancellation option is not available for the Dead trade
