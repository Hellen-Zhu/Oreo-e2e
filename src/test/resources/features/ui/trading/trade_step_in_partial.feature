@playwright @ADO#trade_step_in_partial @ADO#trade_lifecycle
Feature: Trade Step In Partial E2E
  As a Trader  I want to create and submit Step In Partial trades in the portal
  So that trades progress through the correct trade states and are visible in the blotter

  @ADO#positive @ADO#regression @capability#stepInPartial
  Scenario Outline: [TC-TRADE-STEP-IN-PARTIAL-<product_type>-UI-001] Should be able to create a <product_type> StepIn Partial trade
    When maker is logged in to the trade portal
    And creates a new '<product_type>' StepIn partial trade
    Then trade is created with pending approval status and info
    When maker logs out and checker logs in to the trade portal
    And approves the trade from the trade detail page
    Then the trade is approved successfully
    And the trade is Live with the booked details in trade details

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
