@api @ADO#trade_allocation @ADO#trade_lifecycle
Feature: Trade Allocation Event API
  As a Trader
  I want to trigger allocation events for trades via API
  So that trades are split into sub-trades and submitted for Checker approval

  @ADO#positive @ADO#smoke @capability#allocation
  Scenario Outline: [TC-TRADE-ALLOCATION-<product_type>-API-001] 2-way equal allocation executes successfully for Live <product_type> trade
    Given a live '<product_type>' trade is created via api
    When maker has valid data with 'a 2-way equal split' for the 'Allocation' event
    And performs the 'Allocation' event via api
    Then the 'Allocation' event is submitted for checker approval
    When checker approves the pending task
    Then the new trades of the event are created
    And the trade is booked downstream and becomes 'Dead' with all its details
    And the allocated trades carry the requested notional amounts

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

  @ADO#positive @ADO#regression @capability#allocation
  Scenario Outline: [TC-TRADE-ALLOCATION-<product_type>-API-002] 3-way unequal allocation executes successfully for <product_type> trade
    Given a live '<product_type>' trade is created via api
    When maker has valid data with 'a 3-way unequal split' for the 'Allocation' event
    And performs the 'Allocation' event via api
    Then the 'Allocation' event is submitted for checker approval
    When checker approves the pending task
    Then the new trades of the event are created
    And the trade is booked downstream and becomes 'Dead' with all its details
    And the allocated trades carry the requested notional amounts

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
  Scenario: [TC-TRADE-ALLOCATION-API-003] Allocation rejected with 400 when notional don't sum to parent for FX_TRF trade
    Given a live 'FX_TRF' trade is created via api
    When maker has invalid data with 'notional amounts not summing to the parent trade' for the 'Allocation' event
    And performs the 'Allocation' event via api
    Then the 'Allocation' event is rejected with a validation error

  @ADO#negative @ADO#smoke
  Scenario: [TC-TRADE-ALLOCATION-API-004] Allocation rejected with 400 when sub-trade arrays are empty for trade
    Given a live 'FX_TRF' trade is created via api
    When maker has invalid data with 'an empty sub-trade list' for the 'Allocation' event
    And performs the 'Allocation' event via api
    Then the 'Allocation' event is rejected with a validation error

  @ADO#negative @ADO#smoke
  Scenario: [TC-TRADE-ALLOCATION-API-005] Allocation rejected with 400 when trade ID does not exist for FX_TRF trade
    When maker has data for the 'Allocation' event on a trade that does not exist
    And performs the 'Allocation' event via api
    Then the 'Allocation' event is rejected with a validation error

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-ALLOCATION-API-006] Allocation rejected with 400 when FX_TRF trade is already Allocated
    Given a trade is allocated with 2-way equal split via api
    When maker has valid data for the 'Allocation' event on the trade stored as 'allocatedParentTradeId'
    And performs the 'Allocation' event via api
    Then the 'Allocation' event is rejected with a validation error

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-ALLOCATION-API-007] Allocation rejected with 400 when notional exceed parent notional for FX_TRF trade
    Given a live 'FX_TRF' trade is created via api
    When maker has invalid data with 'notional exceeding the parent trade value' for the 'Allocation' event
    And performs the 'Allocation' event via api
    Then the 'Allocation' event is rejected with a validation error

  @ADO#negative @ADO#regression
  Scenario: [TC-TRADE-ALLOCATION-API-008] Allocation rejected with 400 when sub-trade array lengths are mismatched for FX_TRF trade
    Given a live 'FX_TRF' trade is created via api
    When maker has invalid data with 'mismatched sub-trade array lengths' for the 'Allocation' event
    And performs the 'Allocation' event via api
    Then the 'Allocation' event is rejected with a validation error

  @ADO#positive @ADO#regression @expected#none
  Scenario: [TC-TRADE-ALLOCATION-API-009] FX_TRF trade is Rejected when the checker rejects its allocation
    Given a live 'FX_TRF' trade is created via api
    When maker has valid data for the 'Allocation' event
    And performs the 'Allocation' event via api
    Then the 'Allocation' event is submitted for checker approval
    When checker rejects the pending task
    And maker retrieves the trade
    Then the trade basic status is 'Rejected'
