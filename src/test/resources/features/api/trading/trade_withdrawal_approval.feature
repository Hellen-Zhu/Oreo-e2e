@api @ADO#trade_withdrawal_approval @ADO#trade_lifecycle
Feature: Trade Withdrawal Approval API
  As a Checker
  I want to approve or reject trade withdrawals via API
  So that the 4-eyes control is enforced and only an approved withdrawal closes the trade

  @ADO#positive @ADO#smoke @capability#cancellation
  Scenario Outline: [TC-TRADE-WITHDRAWAL-APPROVAL-<product_type>-API-001] Checker approves <product_type> withdrawal and trade transitions to Dead
    Given a live '<product_type>' trade with a pending Withdrawal is created via api
    When checker has valid data for withdrawal approval
    And performs the approval for the request
    When maker retrieves the trade
    Then the trade basic status is 'Dead'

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

  @ADO#positive @ADO#regression @capability#cancellation
  Scenario Outline: [TC-TRADE-WITHDRAWAL-APPROVAL-<product_type>-API-002] Checker rejects <product_type> withdrawal and trade returns to Live
    Given a live '<product_type>' trade with a pending Withdrawal is created via api
    When checker has valid data for withdrawal rejection
    And performs the rejection for the request
    When maker retrieves the trade
    Then the trade basic status is 'Live'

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
  Scenario: [TC-TRADE-WITHDRAWAL-APPROVAL-API-003] Maker is blocked from self-approving a FX_TRF withdrawal task
    Given a live 'FX_TRF' trade with a pending Withdrawal is created via api
    When maker has valid data for withdrawal self-approval
    And performs the approval for the request
    Then the 'withdrawal self-approval' request is rejected with permission denied

  @ADO#positive @ADO#regression @wip
  Scenario: [TC-TRADE-WITHDRAWAL-APPROVAL-API-004] Checker bulk approves all pending FX_TRF withdrawal tasks in one transaction
    Given multiple live 'FX_TRF' trades with a pending Withdrawal are created via api
    When checker has valid data for bulk withdrawal approval
    And performs the bulk approval for the request
    Then the 'withdrawal tasks' are approved successfully
