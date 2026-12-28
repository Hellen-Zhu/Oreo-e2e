@api @ADO#trade_early_termination @ADO#trade_lifecycle
Feature: Trade Early Termination API
  As a Trader
  I want the system to process EarlyTermination lifecycle events for trades
  So that the trade status is correctly updated to Terminated when an early termination occurs

  @ADO#positive @ADO#smoke @capability#earlyTermination
  Scenario Outline: [TC-TRADE-EARLY-TERMINATION-<product_type>-API-001] <product_type> trade is Terminated once the checker approves its EarlyTermination event
    Given a live '<product_type>' trade is created via api
    When maker has valid data for the 'EarlyTermination' event
    And performs the 'EarlyTermination' event via api
    Then the 'EarlyTermination' event is submitted for checker approval
    When checker approves the pending task
    Then the trade is booked downstream and becomes 'Dead' with all its details
    And the trade basic event status is 'Terminated'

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

  @ADO#negative @ADO#regression @capability#earlyTermination
  Scenario Outline: [TC-TRADE-EARLY-TERMINATION-<product_type>-API-002] Malformed EarlyTermination event is rejected with error recorded for a <product_type> trade
    Given a live '<product_type>' trade is created via api
    When maker has malformed data for the 'EarlyTermination' event
    And performs the 'EarlyTermination' event via api
    Then the 'EarlyTermination' event is rejected with a validation error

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

  @ADO#negative @ADO#regression @capability#earlyTermination
  Scenario Outline: [TC-TRADE-EARLY-TERMINATION-<product_type>-API-003] Duplicate EarlyTermination event is rejected with error recorded for a <product_type> trade
    Given a live '<product_type>' trade is created via api
    And maker has valid data for the 'EarlyTermination' event
    And performs the 'EarlyTermination' event via api
    And the 'EarlyTermination' event is submitted for checker approval
    And checker approves the pending task and the trade becomes 'Dead'
    When maker has duplicate data for the 'EarlyTermination' event
    And performs the 'EarlyTermination' event via api
    Then the 'EarlyTermination' event is rejected with a validation error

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
  Scenario: [TC-TRADE-EARLY-TERMINATION-API-004] FX_TRF trade is Rejected when the checker rejects its early termination
    Given a live 'FX_TRF' trade is created via api
    When maker has valid data for the 'EarlyTermination' event
    And performs the 'EarlyTermination' event via api
    Then the 'EarlyTermination' event is submitted for checker approval
    When checker rejects the pending task
    And maker retrieves the trade
    Then the trade basic status is 'Rejected'
