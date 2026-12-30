@playwright @ADO#trade_withdrawal_approval @ADO#trade_lifecycle
Feature: Trade Withdrawal Approval E2E
  As a Checker
  I want to approve and reject trade withdrawals in the portal
  So that only an approved withdrawal closes the trade

  @ADO#positive @ADO#smoke
  Scenario: [TC-TRADE-WITHDRAWAL-APPROVAL-UI-001] Trade transitions to Dead status after checker confirms withdrawal approval
    Given a 'FX_TRF' trade in Pending Approval status with a Withdrawal task is visible in the blotter

    When maker logs out and checker logs in to the trade portal
    And approves the pending trade from trade portal
    Then the trade is approved successfully
    And the trade is closed as Dead

  @ADO#positive @ADO#smoke
  Scenario: [TC-TRADE-WITHDRAWAL-APPROVAL-UI-002] Trade is Live again after checker confirms withdrawal rejection
    Given a 'FX_TRF' trade in Pending Approval status with a Withdrawal task is visible in the blotter

    When maker logs out and checker logs in to the trade portal
    And rejects the pending trade from trade portal
    Then the trade is rejected successfully
    And the trade is Live

  @ADO#positive @ADO#regression @wip
  Scenario: [TC-TRADE-WITHDRAWAL-APPROVAL-UI-003] Checker bulk approves multiple pending withdrawal trades in one action
    Given checker is logged in to the trade portal
    And multiple 'FX_TRF' trades in Pending Approval status with Withdrawal tasks are visible in the blotter
    When selects all pending withdrawal trades and submits a bulk approval
    Then all selected trades are closed as Dead

  # Needs Stella's ACK for an event; the other approving cases go by the trade's status when it does not come in time.
  @ADO#positive @ADO#regression
  Scenario: [TC-TRADE-WITHDRAWAL-APPROVAL-UI-004] Stella acknowledges the booking of an approved withdrawal
    Given a 'FX_TRF' trade in Pending Approval status with a Withdrawal task exists in the blotter
    When checker is logged in to the trade portal
    And approves the trade from the trade detail page
    Then the trade booking is acknowledged by Stella
