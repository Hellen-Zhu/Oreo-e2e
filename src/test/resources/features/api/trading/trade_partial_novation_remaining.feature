@api @ADO#trade_partial_novation_remaining @ADO#trade_lifecycle
Feature: Trade PartialNovationRemaining API
  As a Maker
  I want to trigger PartialNovationRemaining events for Live FX trades via API
  So that trades are partially novated with the original trade retaining the remaining notional and a new trade created for the novated portion

  @ADO#positive @ADO#smoke @capability#partialNovationRemaining
  Scenario Outline: [TC-TRADE-PARTIAL-NOVATION-REMAINING-<product_type>-API-001] Should be able to perform PartialNovationRemaining event for a live <product_type> trade
    Given a live '<product_type>' trade is created via api
    When maker has valid data for the 'PartialNovationRemaining' event
    And performs the 'PartialNovationRemaining' event via api
    Then the 'PartialNovationRemaining' event is submitted for checker approval
    When checker approves the pending task
    Then the trade is booked downstream and becomes 'Live' with all its details
    And original trade is partially novated successfully

    Examples:
      | product_type    |
      | FX_TRF          |
      | FX_CO           |
      | FX_FSB          |
      | FX_PSCRIPT_TRF  |
      | FX_FF           |
      | FX_RVO          |
      | FX_AO           |
      | FX_ACCUMULATOR  |
      | FX_PSCRIPT_EASO |
      | FX_PSCRIPT_BOBO |
      | FX_PSCRIPT_CCK  |
      | FX_PSCRIPT_VBD  |

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-PARTIAL-NOVATION-REMAINING-API-002] PartialNovationRemaining event rejected when triggering trade id not found for a trade
    Given a live 'FX_TRF' trade is created via api
    When maker has data for the 'PartialNovationRemaining' event on a trade that does not exist
    And performs the 'PartialNovationRemaining' event via api
    Then the 'PartialNovationRemaining' event is rejected with a validation error

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-PARTIAL-NOVATION-REMAINING-API-003] PartialNovationRemaining event rejected when notional data is missing for a trade
    Given a live 'FX_TRF' trade is created via api
    When maker has invalid data with 'a missing remaining notional' for the 'PartialNovationRemaining' event
    And performs the 'PartialNovationRemaining' event via api
    Then the 'PartialNovationRemaining' event is rejected with a validation error

  @ADO#positive @ADO#regression @expected#none
  Scenario: [TC-TRADE-PARTIAL-NOVATION-REMAINING-API-004] FX_TRF trade is Live again when the checker rejects its partial novation remaining, its notional unchanged
    Given a live 'FX_TRF' trade is created via api
    And the original notional of the trade is noted
    When maker has valid data for the 'PartialNovationRemaining' event
    And performs the 'PartialNovationRemaining' event via api
    Then the 'PartialNovationRemaining' event is submitted for checker approval
    When checker rejects the pending task
    And maker retrieves the trade
    Then the trade is Live with its original notional
