@playwright @ADO#trade_creation @ADO#trade_lifecycle
Feature: Trade Creation E2E
  As a Trader  I want to create and submit FX TRF trades in the portal
  So that trades progress through the correct trade states and are visible in the blotter

  @ADO#positive @ADO#smoke @sanity @capability#create
  Scenario Outline: [TC-TRADE-CREATION-<product_type>-UI-001] <product_type> trade booked in the portal is Live once the checker approves it
    When maker is logged in to the trade portal
    And creates a new '<product_type>' trade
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

  @ADO#positive @ADO#smoke
  Scenario: [TC-TRADE-CREATION-UI-002] Should be able to create a draft Trade
    When maker is logged in to the trade portal
    And creates a draft 'FX_TRF' trade
    Then trade is created with draft status and info

  @ADO#positive @ADO#smoke
  Scenario: [TC-TRADE-CREATION-UI-003] Should be able to book a trade from a draft Trade
    Given a saved Draft 'FX_TRF' trade exists in the blotter
    And maker is logged in to the trade portal
    And book trade from the draft 'FX_TRF' trade
    Then trade is created with pending approval status and info
