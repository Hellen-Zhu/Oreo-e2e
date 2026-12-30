@playwright @ADO#trade_creation_approval @ADO#trade_lifecycle
Feature: Trade Creation Approval E2E
  As a Checker
  I want to approve and reject submitted trades in the portal
  So that new trades become Live or Rejected and are visible in the blotter

  @ADO#positive @ADO#smoke
  Scenario: [TC-TRADE-CREATION-APPROVAL-UI-001] Trade is Live after Maker submits and Checker approves
    Given a Draft Pending Approval 'FX_TRF' trade exists in the blotter
    When checker is logged in to the trade portal
    And approves the pending trade from trade portal
    Then the trade is approved successfully
    And the trade is Live

  @ADO#positive @ADO#regression
  Scenario: [TC-TRADE-CREATION-APPROVAL-UI-002] Trade is Rejected when Checker rejects the submission
    Given a Draft Pending Approval 'FX_TRF' trade exists in the blotter
    When checker is logged in to the trade portal
    When rejects the pending trade from trade portal
    Then the trade is rejected successfully
    And the trade is Rejected

  @ADO#positive @ADO#regression
  Scenario: [TC-TRADE-CREATION-APPROVAL-UI-003] StepIn Full trade is Live after Maker submits and Checker approves
    Given a Draft Pending Approval 'FX_TRF' StepIn Full trade exists in the blotter

    When checker is logged in to the trade portal
    And approves the trade from the trade detail page
    Then the trade is approved successfully
    And the StepIn Full trade is Live in trade details

  @ADO#positive @ADO#regression
  Scenario: [TC-TRADE-CREATION-APPROVAL-UI-004] StepIn Partial trade is Rejected after Maker submits and Checker rejects
    Given a Draft Pending Approval 'FX_TRF' StepIn Partial trade exists in the blotter

    When checker is logged in to the trade portal
    And rejects the trade from the trade detail page
    Then the trade is rejected successfully
    And the trade is Rejected in trade details

  @ADO#negative @ADO#smoke
  Scenario: [TC-TRADE-CREATION-APPROVAL-UI-005] Approve and Reject actions are absent for the Maker who submitted the trade
    Given a Draft Pending Approval 'FX_TRF' trade exists in the blotter
    And maker is logged in to the trade portal
    Then cannot approve or reject the Pending Approval trade

  @ADO#positive @ADO#smoke
  Scenario: [TC-TRADE-CREATION-APPROVAL-UI-006] Applicable lifecycle actions are available for Maker on Live trade
    Given a Live 'FX_TRF' trade exists in the blotter
    And maker is logged in to the trade portal
    Then can perform lifecycle actions on the Live trade

  # Needs Stella's ACK for a new trade; the other approving cases go by the trade's status when it does not come in time.
  @ADO#positive @ADO#regression
  Scenario: [TC-TRADE-CREATION-APPROVAL-UI-007] Stella acknowledges the booking of an approved trade
    Given a Draft Pending Approval 'FX_TRF' trade exists in the blotter
    When checker is logged in to the trade portal
    And approves the trade from the trade detail page
    Then the trade booking is acknowledged by Stella

  # About the blotters themselves: the other cases find the trade by the portal's search, whichever blotter lists it.
  # The case's own data: today's trade date.
  @ADO#positive @ADO#regression
  Scenario: [TC-TRADE-CREATION-APPROVAL-UI-008] Approved trade moves from the Pending Approval Blotter to the Validation Blotter
    Given a Draft Pending Approval 'FX_TRF' trade with the case's own data exists in the blotter
    When checker is logged in to the trade portal
    And filters and approves the pending trade in the Pending Approval Blotter
    Then the trade is approved successfully
    And the trade is no longer in the Pending Approval Blotter
    And the trade can be filtered in the Validation Blotter
