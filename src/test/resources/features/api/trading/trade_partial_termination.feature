@api @ADO#trade_partial_termination @ADO#trade_lifecycle
Feature: Trade Partial Termination API
  As a Trader
  I want to process PartialTermination lifecycle events for trades via the API
  So that the trade notional is automatically reduced when a partial termination occurs

  @ADO#positive @ADO#smoke @capability#partialTermination
  Scenario Outline: [TC-TRADE-PARTIAL-TERMINATION-<product_type>-API-001] Valid PartialTermination event reduces the <product_type> trade notional by the terminated amount
    Given a live '<product_type>' trade is created via api
    When maker has valid data for the 'PartialTermination' event
    And performs the 'PartialTermination' event via api
    Then the 'PartialTermination' event is submitted for checker approval
    When checker approves the pending task
    Then the trade is booked downstream and becomes 'Live' with all its details
    When maker retrieves the trade
    And the trade notional is reduced by the terminated amount

    Examples:
      | product_type    |
      | FX_TRF          |
      | FX_CO           |
      | FX_FSB          |
      | FX_PSCRIPT_TRF  |
      | FX_ARO          |
      | FX_ASO          |
      | FX_FF           |
      | FX_RAO          |
      | FX_RVO          |
      | FX_AO           |
      | FX_ACCUMULATOR  |
      | FX_PSCRIPT_EASO |
      | FX_PSCRIPT_BOBO |
      | FX_PSCRIPT_CCK  |
      | FX_PSCRIPT_VBD  |

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-PARTIAL-TERMINATION-API-002] Malformed PartialTermination event with unrecognised amount field for a trade is rejected
    Given a live 'FX_TRF' trade is created via api
    When maker has invalid data with 'an unknown amount field' for the 'PartialTermination' event
    And performs the 'PartialTermination' event via api
    Then the 'PartialTermination' event is rejected with a validation error

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-PARTIAL-TERMINATION-API-003] PartialTermination event is rejected when newNotional exceeds the original notional for a trade
    Given a live 'FX_TRF' trade is created via api
    When maker has invalid data with 'newNotional exceeding the original notional' for the 'PartialTermination' event
    And performs the 'PartialTermination' event via api
    Then the 'PartialTermination' event is rejected with a validation error

  @ADO#positive @ADO#regression @expected#none
  Scenario: [TC-TRADE-PARTIAL-TERMINATION-API-004] FX_TRF trade is Live again when the checker rejects its partial termination, its notional unchanged
    Given a live 'FX_TRF' trade is created via api
    And the original notional of the trade is noted
    When maker has valid data for the 'PartialTermination' event
    And performs the 'PartialTermination' event via api
    Then the 'PartialTermination' event is submitted for checker approval
    When checker rejects the pending task
    And maker retrieves the trade
    Then the trade is Live with its original notional
