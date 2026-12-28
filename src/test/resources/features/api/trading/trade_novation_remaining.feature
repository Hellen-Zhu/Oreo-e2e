@api @ADO#trade_novation_remaining @ADO#trade_lifecycle
Feature: Trade NovationRemaining API
  As a Maker
  I want to trigger NovationRemaining events for Live FX trades via API
  So that trades are novated with the original trade retaining the remaining notional and a new trade created for the novated portion

  @ADO#positive @ADO#smoke @capability#novationRemaining
  Scenario Outline: [TC-TRADE-NOVATION-REMAINING-<product_type>-API-001] Should be able to perform NovationRemaining event for a live <product_type> trade
    Given a live '<product_type>' trade is created via api
    When maker has valid data for the 'NovationRemaining' event
    And performs the 'NovationRemaining' event via api
    Then the 'NovationRemaining' event is submitted for checker approval
    When checker approves the pending task
    Then the trade is booked downstream and becomes 'Dead' with all its details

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

  @ADO#positive @ADO#regression @expected#none
  Scenario: [TC-TRADE-NOVATION-REMAINING-API-002] FX_TRF trade is Live again when the checker rejects its novation remaining
    Given a live 'FX_TRF' trade is created via api
    When maker has valid data for the 'NovationRemaining' event
    And performs the 'NovationRemaining' event via api
    Then the 'NovationRemaining' event is submitted for checker approval
    When checker rejects the pending task
    And maker retrieves the trade
    Then the trade basic status is 'Live'
