@api @ADO#trade_step_out_partial @ADO#trade_lifecycle
Feature: Trade Step Out Partial API
  As a Trader
  I want the system to process StepOutPartial lifecycle events for live FX trades via API
  So that the original trade retains the remaining notional and a new trade is created for the stepped-out portion

  @ADO#positive @ADO#smoke @capability#stepOutPartial
  Scenario Outline: [TC-TRADE-STEP-OUT-PARTIAL-<product_type>-API-001] Original trade remains Live as Novated after StepOutPartial for <product_type> trade
    Given a live '<product_type>' trade is created via api
    When maker has valid data for the 'StepOutPartial' event
    And performs the 'StepOutPartial' event via api
    Then the 'StepOutPartial' event is submitted for checker approval
    When checker approves the pending task
    Then the trade is booked downstream and becomes 'Live' with all its details
    And the original '<product_type>' trade remains Live as Novated after StepOutPartial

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
  Scenario: [TC-TRADE-STEP-OUT-PARTIAL-API-002] FX_TRF trade is Live again when the checker rejects its step out partial, its notional unchanged
    Given a live 'FX_TRF' trade is created via api
    And the original notional of the trade is noted
    When maker has valid data for the 'StepOutPartial' event
    And performs the 'StepOutPartial' event via api
    Then the 'StepOutPartial' event is submitted for checker approval
    When checker rejects the pending task
    And maker retrieves the trade
    Then the trade is Live with its original notional
