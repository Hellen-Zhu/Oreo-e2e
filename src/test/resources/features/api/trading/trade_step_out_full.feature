@api @ADO#trade_step_out_full @ADO#trade_lifecycle
Feature: Trade Step Out Full API
  As a Trader
  I want the system to process StepOutFull lifecycle events for live FX trades via API
  So that the original trade is fully novated and a new trade is created for the stepped-out position

  @ADO#positive @ADO#smoke @capability#stepOutFull
  Scenario Outline: [TC-TRADE-STEP-OUT-FULL-<product_type>-API-001] Original trade remains Live as Novated after StepOutFull for <product_type> trade
    Given a live '<product_type>' trade is created via api
    When maker has valid data for the 'StepOutFull' event
    And performs the 'StepOutFull' event via api
    Then the 'StepOutFull' event is submitted for checker approval
    When checker approves the pending task
    Then the trade is booked downstream and becomes 'Live' with all its details
    And the original trade remains Live as Novated after StepOutFull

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

  @ADO#positive @ADO#regression @expected#none
  Scenario: [TC-TRADE-STEP-OUT-FULL-API-002] FX_TRF trade is Live again when the checker rejects its step out full
    Given a live 'FX_TRF' trade is created via api
    When maker has valid data for the 'StepOutFull' event
    And performs the 'StepOutFull' event via api
    Then the 'StepOutFull' event is submitted for checker approval
    When checker rejects the pending task
    And maker retrieves the trade
    Then the trade basic status is 'Live'
