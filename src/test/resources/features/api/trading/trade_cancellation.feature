@api @ADO#trade_cancellation @ADO#trade_lifecycle
Feature: Trade Cancellation API
  As a Trader
  I want to trigger a cancellation event on a trade via the API
  So that the cancellation is accepted by the backend and the trade transitions to the correct state

  @ADO#positive @ADO#smoke @capability#cancellation
  Scenario Outline: [TC-TRADE-CANCELLATION-<product_type>-API-001] Cancellation event is accepted for a live <product_type> trade
    Given a live '<product_type>' trade is created via api
    When maker has valid data for the 'Cancellation' event
    And performs the 'Cancellation' event via api
    Then the 'Cancellation' event is submitted for checker approval
    When maker retrieves the trade
    Then the 'trade details' are retrieved successfully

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

  @ADO#negative @ADO#smoke
  Scenario: [TC-TRADE-CANCELLATION-API-002] Backend rejects a cancel request submitted by a checker for FX_TRF trade
    Given a live 'FX_TRF' trade is created via api
    When checker has valid data for the 'Cancellation' event
    And performs the 'Cancellation' event via api
    Then the 'Cancellation' event is rejected with permission denied

  @ADO#negative @ADO#regression @capability#cancellation
  Scenario Outline: [TC-TRADE-CANCELLATION-<product_type>-API-003] Cancellation is rejected for a Draft Pending Approval <product_type> trade
    Given a '<product_type>' trade is submitted to pending approval via api
    When maker has valid data for the 'Cancellation' event
    And performs the 'Cancellation' event via api
    Then the 'Cancellation' event is rejected with a validation error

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
  Scenario: [TC-TRADE-CANCELLATION-API-004] Cancellation is rejected for a dead FX_TRF trade
    Given a dead 'FX_TRF' trade is created via api
    When maker has valid data for the 'Cancellation' event
    And performs the 'Cancellation' event via api
    Then the 'Cancellation' event is rejected with a validation error
