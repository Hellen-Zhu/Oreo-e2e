# Test Data

The reference for the JSON test data, the recorded API responses and `TestDataTool`: the one place for their format,
their rules and the tool's commands. Skills and standards link here instead of repeating it. The
[README](../README.md) has the overview; the skill `onboarding-e2e-product` walks through adding a product.

## Files

```
src/test/resources/data/
  api/common.json, ui/common.json       shared blocks; they apply only where a file names them in "use"
  api/<event>.json, ui/<event>.json     one per feature file name: its own blocks, defaults, byProduct, case rows
  api/expected/<event>/<caseId>.json    recorded API responses, one per case: in full, or a patch on a base case
  setup/<name>.json                     payloads that prepare a case (trade-create, risk-calc-success-mock ...)
  dat/<PRODUCT>/<PRODUCT>.dat           a product's default dat file; its variants in the same folder
```

API and UI data never read each other; only the code is shared.

## Products and capabilities

`ProductDatFiles` lists every product with its dat file and the capabilities it supports. A product is a
composition: the constant is named as the trade's `basic.compositionId` (`FX_TRF`, `FX_CO`, `FX_FSB`,
`FX_PSCRIPT_TRF`) and registers the default product ID the cases send as `basic.productId` (`FX_PSCRIPT`).
Composition and product ID are many to many: a case that sends another product ID names it with `productId` in its
data (below), as a variant dat file with `datFile`. Feature files name only the composition; the requests and the
report line of a case (`composition FX_CO, product ID FX_PSCRIPT`) read the product ID from the case, else the
registry. Nothing
checks that the trade created is of that composition. The capabilities
(`Capability`: `create`,
`stepInFull`, `stepInPartial` and one per lifecycle event, `earlyTermination`, `novationRemaining`, `cancellation`,
`allocation`, `amendment`, `partialTermination`, `partialNovationRemaining`, `stepOutFull`, `stepOutPartial`,
`portfolioReassignment`, named as in the replay project's `framework/products.ts`; then `fixings`, `cortexFormula` and
`productUpload`). They form two groups (`Capability.GROUPS`), each capability in exactly one (`CapabilityTest`):
- `SUPPORT_CAPABILITY`, the trade lifecycle: create, step in full / partial, the lifecycle events and `fixings`, what
  nearly every product supports (the replay project's `SUPPORT_CAPABILITY` has the events only);
- `PRODUCT_FEATURES`: `cortexFormula`, `productUpload`, what the product itself has rather than something of its
  trades, where products differ most.

A product names each group it has, whole, `except(<group>, ...)` when it lacks some, or `only(...)` when it has a few:
`FX_TRF(SUPPORT_CAPABILITY, PRODUCT_FEATURES)`, `<P>(except(SUPPORT_CAPABILITY, CANCELLATION), only(PRODUCT_UPLOAD))`; a group
it has none of is left out. A new constant joins the group it belongs to, and only if every product that names that
group supports it. `coverage` shows the matrix in the same two sections.
Approval, rejection and query are not capabilities: an Outline that approves, rejects or queries what an event made
carries that event's capability (`create`, `stepInFull`, `stepInPartial`, `cancellation`; a query of fixing data
`fixings`). Each
Scenario Outline whose case ID has `<product_type>` carries one tag `@capability#<name>` next to its other tags, and its
`Examples` is one table with the single column `product_type`: one row per product of that capability, in registry
order. Nobody edits those rows; `mvn -Ptest-data process-test-classes "-Dexec.args=sync-examples"` writes them ("Commands", below).
It prints one line per Outline it changes (`add X`, `remove Y`, `reordered`, `reformatted`), counts the unchanged ones, and writes nothing when a
feature file has a problem: an Outline without a tag or with two, an unknown name, a tag anywhere else, a table other
than one `product_type` column, a capability no product has. `TestDataTool check` fails on those problems and on
every Outline the tool would change; a capability no Outline carries is only a warning.
Scenarios without `<product_type>` (negative and permission cases) carry no tag and are not touched. To leave a product
out of an Outline for a while, take the capability off the product in `ProductDatFiles` and run the tool: a row
commented out, or a blank line, inside a product table stops the tool and fails the check.

## Where a value goes

Ask in order; stop at the first yes.

1. **Does it prepare a precondition rather than the action under test?** → `data/setup/` ("Setup data"). Reuse an
   existing file or `extends` one before adding one.
2. **Is it the same for every case of the event?** → the event file's `defaults`. When other events of the channel
   share the block, a `shared` block in `common.json` and `"use": ["<block>"]`.
3. **Does it differ by product, for every case of that product?** → `byProduct.<P>`.
4. **Does it differ for one case?** → a row in `cases` with that case's `id`.
5. **For one case and one product?** → the row's `byProduct.<P>`.

A value a step fills keeps its placeholder (`"tradeIds": ["PLACEHOLDER"]`) or a `${...}` the step resolves; never a
real trade or task ID, credentials, an address or a real counterparty. An amount that depends on the trade's
notional is a share of it, never a `byProduct` value per product: an event's `data` value `"50%"` or
`"[60%, 30%, 10%]"` is sent as the amounts of the trade's `basic.notionalAmount` (each rounded to the cent; in a
list whose shares sum to 100%, the last one is the rest), when the request is built with `build json request from
current scenario with trade id from stored variable '<var>' as user '<role>'` (`api/trade_allocation.json`, API-001
and API-002). A rejection that needs a wrong amount can be a share too (`"120%"`). In UI data the value is a share
or an amount as it is (`"50%"`, `"5000"`); the flow turns it into the amount with `the share '<key>' of the notional
of trade '<trade var>' is stored as '<amount var>'`, which stores `<amount var>` as typed into a form (`3468.75`)
and `<amount var>.display` as the portal shows it (`3,468.75`), and fails when the case has no value; with
`... if it is set` it stores nothing instead, for a value only some products give (`newNotional` of a partial termination
or a step out partial). A step out partial also gives what the trade has left, `expectedNotional` (`"90%"` beside a
`newNotional` of `"10%"`), which the case compares with the approved trade. A partial novation remaining gives the
notional that stays (`remainingNotional`); the flow computes the novated one with `the novated notional of trade
'<trade var>' is computed from the remaining notional '<key>'` (`originalNotional`, `newNotional`,
`equationLineValue`). Both steps are in `TradeLifecycleEventSteps` and read the trade's `basic.notionalAmount` through
the API. Example, `api/trade_early_termination.json`:
the event body is in `defaults`; API-001 (success) has a row only to `use` the retrieved-trade blocks; API-002
(malformed) a row that empties `data`; API-003 (duplicate) a row with a message rule.

## Case data

The case ID in the scenario name selects the file and the product:
`TC-TRADE-CREATION-FX_PSCRIPT_TRF-API-002` -> `data/api/trade_creation.json`, product `FX_PSCRIPT_TRF`. A product is a
`ProductDatFiles` constant; an ID without one (`TC-TRADE-CREATION-API-004`) is a case without a product. The product
stands right before the channel; the only other part an `Examples` column may fill is the number at the end. A case
for each value of something else (a dataset) is an Outline `[TC-REFDATA-SYNC-MANAGEMENT-API-<case>] <dataset> ...`
with the columns `| case | dataset |` (`001`, `002` ...); each case is its own row, with its value, as in
`api/refdata_sync_management.json`.

```jsonc
{
  "_comment": "features/api/trading/trade_creation.feature",
  "defaults":  { "use": ["setup/trade-create"], "dynamicFields": { "data.trade.id": "type" } },
  "byProduct": { "FX_PSCRIPT_TRF": { "request": { "basic": { "buySellIndicator": "Sell", "productCommon_Premium": null } } } },
  "cases": [
    { "id": "TC-TRADE-CREATION-<product_type>-API-002", "_comment": "StepIn Partial", "use": ["setup/trade-create-stepin-partial"] },
    { "id": "TC-TRADE-CREATION-API-004", "request": { "basic": { "entity_CounterpartyLongName": "" } }, "dynamicFields": null }
  ]
}
```

- Layers, each optional, later wins: `defaults` -> `byProduct[P]` -> the case's row -> the row's `byProduct[P]`.
  A layer applies its `use` blocks in order, then its own `request` and `dynamicFields`. A case without a product
  gets `defaults` and its row only, and no product's values of a setup either: a UI case that needs them names the
  product's file in its row (`"use": ["setup/trade-creation/fx-trf"]`, `ui/trade_creation.json`).
- `use` names a block of `common.json` or of the event file's own `shared` (same shape: `request`, `dynamicFields`,
  `sharedFragments`),
  for data of this event only. A name in both files is an error. `setup/<name>` names a setup file instead: its
  `request` (with its `extends` chain) is the block, so a body the provisioning steps send and the cases send is kept
  once, in `data/setup/`. Its `${date:...}` are resolved as the case's. API trade
  creation takes the trade body so: `"use": ["setup/trade-create", "trade-response-parts"]`, the body the trade
  preconditions submit; a StepIn case adds `setup/trade-create-stepin-partial` or `setup/trade-create-stepin-full` (the
  same body with the StepIn udf entries) and the block with its mask. A product's own values of the trade body belong in
  its `data/setup/trade-creation/<composition>.json`, never in the event file's `byProduct`, which such a row's body
  replaces. A setup file without a `request` is an error. Setup data never `use`s case data: it is the layer both
  channels and the provisioning steps share.
- Objects merge key by key; arrays and values replace whole; `null` removes a key. `_comment` is a comment at any
  depth. To change one element of a list, give the whole list.
- Dates and times, in a text value, alone or in a longer text, are filled in each time a step reads the data
  (`request()`, `flattenRequest()`, a setup's `request()` / `response()`), in UTC whatever this machine's time zone.
  `T` is the start of the scenario (the hook fixes it, so every read in a scenario gives the same values; the offline
  tool takes the moment it runs):
  - `${date:T}`, `${date:T+N}`, `${date:T-N}`: the date plus or minus N calendar days, `yyyy-MM-dd`
    (`DateUtil.resolveDate`).
  - `${datetime:T}`, `${datetime:T+N}`, `${datetime:T-N}`: the time, to the second, plus or minus N days;
    `${datetime:T+N HH:mm}` or `HH:mm:ss` (also after `T`, `T-N`): that UTC time on that date. Written
    `yyyy-MM-dd'T'HH:mm:ss'Z'` (`DateUtil.resolveDateTime`): `"effectiveDateTime": "${datetime:T}"` is
    `2026-11-24T08:15:42Z` when the scenario starts then, `"${datetime:T+1 09:00}"` is `2026-11-25T09:00:00Z`.

  Any other `${...}` is left for the step that fills it. Another expression (`${date:tomorrow}`,
  `${datetime:T+1 24:00}`) is a load error. Not business days. Steps that read today themselves (`store today plus N
  business day as ...`, the fixings check) take the UTC date too, when they run (`DateUtil.today()`).
- `${tradeId}`, in a request's text value, alone or in a longer text, at any path: the ID of the trade the request
  is sent on, which the data cannot know (`"tradeId": "${tradeId}"`, never an ID copied from a captured request).
  What sends the request fills it in (`TestData.withTradeId`): the amendment's step `set request body from current
  scenario for the trade stored as '<var>'` (the stored trade), the event steps `... with trade id from stored
  variable '<var>'`, `TradeApiClient.updateTrade` (the setup bodies of the trade preconditions) and the SIT
  seed (its new trade). `set request body from current scenario` and `... from test data '<name>'` fail on a body
  that gives one.
- A row exists only for a case that differs from the defaults. Its `id` is the feature's, as written: an Outline's
  `TC-TRADE-CREATION-<product_type>-API-002` covers every product; product differences go into the row's `byProduct`.
  A case matched by two rows is an error.
- Any other key is a load error. `basic.productId` is never written: the step sets it to the product ID the registry
  gives the composition.
- A field that only some products' forms have is case data, not an `Examples` column: its value goes into those
  products' `byProduct`, and the step that fills it ends in `if it is set` (`type inner value '<key>' from stored
  variable into '<element>' if it is set` types nothing when the case has no value). Example: `targetAmount` of
  `ui/trade_novation_remaining.json`, which the old feature chose with an `input_profile` column.
- An element that only some products' API body has, in a list such as `data`: the list without it in `defaults`, the
  whole list with it once in a block of the file, and one line per product that has it:

  ```jsonc
  "shared":    { "target-amount": { "request": { "data": [
                   { "key": "novationDate", "value": "${date:T}", "type": "Date" },
                   { "key": "newTargetAmount", "value": 1000, "type": "Numeric" } ] } } },
  "defaults":  { "request": { "data": [ { "key": "novationDate", "value": "${date:T}", "type": "Date" } ] } },
  "byProduct": { "FX_TRF": { "use": ["target-amount"] }, "FX_PSCRIPT_TRF": { "use": ["target-amount"] } }
  ```

  A row of a case without a product that needs it names the block too (`"use": ["target-amount"]`).
- `datFile`: the dat file the case uploads or sends, a file name of the product's folder `data/dat/<P>/`; without it
  (or `null`, back from a variant) the product's default `<P>.dat`. A variant of a product (same product ID, another
  structure) is data, not a product: the layer that needs it names it (`byProduct` for every case of that product in
  the file, a row or the row's `byProduct` for one case). A case is added for a variant only when its steps or checks
  differ; its recorded response is its own. Checked at load (a file name, no folder) and when the case's data is
  built (the file exists for the case's product); a case without a product uses the folder of its step's product.
  `upload '<P>' dat file`, `set multi-part dat file for product '<P>'` and the trade provisioning steps read it, and
  the report shows `[test-data:datFile]` and the `[dat file]` sent.
- `productId`: the product ID the case sends; without it (or `null`) the composition's default of `ProductDatFiles`.
  It works as `datFile`: `byProduct` for every case of that product in the file, a row or the row's `byProduct` for
  one case. To test a composition with another of its product IDs, add a case (a new row with a new case ID) that
  names it; the registry, the `Examples` and the other cases do not change. Checked at load (a non-blank text, no
  list to check it against: a wrong product ID fails on the system). The hook stores it as `_tc.productId`; the
  trade creation and provisioning steps, `set path parameter '<name>' to the product ID of '<C>'` and `store the
  product ID of '<C>' as '<key>'` read it, and the report shows `[test-data:productId]`.
- The hook puts the request into ctx as before (`_tc.key`, `_tc.request`, `_tc.request.<field>`, flat leaves such as
  `basic.entity_CounterpartyLongName`) and writes the applied layers to the report (`[test-data:layers]`). A UI flow reads a
  value by its path: `defaults.request.ccy` of `ui/trade_early_termination.json` is `from stored variable 'ccy'`, a
  nested one `'basic.tradeDate'`. UI data has no `dynamicFields`, `expectedBase` or recordings.

## Setup data

`data/setup/<name>.json`: `request` and / or `response`, `_comment`, and `extends` (another setup file, or a list of
them merged in order, each over the one before, all merged under this one, their lists replaced whole:
`trade-create-stepin-full` is `"extends": "trade-create"` with the StepIn udf entries; `${date:...}` as in case data). Read by the steps `... from test data '<name>'` and by `TestData.setup("<name>")`; its `request()` /
`response()` fail when the file (with its `extends` chain) has no such part, so a caller never checks for null and
asks `hasRequest()` / `hasResponse()` only when the part is optional. `byProduct` gives a product (a composition of
`ProductDatFiles`; in a setup of the SIT seed, one of `seed/catalog.json` `itradeableTypes`) its own values: `"byProduct": { "FX_TRF": { "request": { "basic": { "portfolio_BookingEntityTradePortfolioName": "..." } } } }`,
a `request` only, merged over the whole chain's request for that product (`SetupData.forProduct`), each file's
`byProduct` over its parents' product by product. A product's request can be kept in a file of its own, which its
entry names: `"FX_TRF": { "extends": "trade-creation/fx-trf" }` (a name or a list, as a setup's `extends`; the
entry's own `request`, if any, over it). That file is a setup holding one product's request (its own `extends` chain
included), never a `byProduct`. A setup of the SIT seed (`seed/setup/` only) may also name the dat file its trade is
booked with, `"dat": "<file>.dat"`: its own, or a product's (in its entry or in the file the entry extends), along
the `extends` chain as the request (`SetupData.dat()`, `docs/sit-seed.md`).
The trade preconditions (`a live '<product_type>' trade is created via api`, the UI provisioning steps),
`set multi-part form parameter ... for product ...`, a case's
`use: ["setup/<name>"]` (the case's product) take it; a step that names
no product sends the request as it is. `trade-create` does so for every composition: its entry only extends the
product's own file in the module's folder, `trade-creation/<composition>.json` (lower case, `_` as `-`:
`trade-creation/fx-trf`), and gives nothing else. That file holds every value of the product, merged over the common
body: its portfolio, risk portfolio and trader's PSID (placeholders here, the environment's on the company copy), its
`effectiveDateTime` and any field of its own (its dates). The New Trade form requires `entity_Person_TraderPSID` and
`effectiveDateTime`: every product's file gives both, and the API sends them too. A new product gets both, its file and
its entry. The SIT seed has setups of its own, `seed/setup/` (`seed-trade`, `docs/sit-seed.md`): it never reads these,
and the E2E cases never read the seed's.
A changed `byProduct` value that the response echoes (`_shared/basic/<C>`) is recorded again.
A precondition sends its setup unless its subject is what the case gives, merged as every case's data ("Case data"):

- the trade of the UI's `a saved Draft / Draft Pending Approval '<product_type>' trade exists in the blotter`: the
  case's own trade, when its request has a `basic`;
- the event of a pending or rejected Withdrawal or Amendment, API and UI: the case's own event, when its request is that
  event (the setup's `eventType`; an amendment, a `trade`).

The trade under an event is always the setup's: an event's case gives the event's values, never the trade's. So are the
withdrawal of a dead trade and the allocation of an allocated one. The preconditions store what they sent: the trade's
request as `tradeRequest` (the product ID included), the event's as `eventRequest`, each value by its path: `'tradeRequest.basic.entity_CounterpartyLongName'`,
`'eventRequest.trade.basic.entity_CounterpartyLongName'`. An outcome that compares with the trade as it was created reads
these and needs no case data; `basic.<field>` is the case's own data only. A scenario that makes several trades keeps the
last one's.
The setup trade
and the API case blocks hold the same values but are kept apart on purpose: what an API case sends must not change
how a UI case prepares its trade. `trade-amendment` is the body the amendment preconditions (API `a live '<product_type>'
trade with a pending Amendment is created via api`, UI `... with an Amendment task exists in the blotter`) post to
`/trades/{id}/update` as it is, its fields under `trade.basic`; `trade-withdrawal` is the event the preconditions
that withdraw a trade (a pending or a rejected Withdrawal, a dead trade; API and UI) trigger, its `tradeIds` replaced
with the trade.
The SIT seed's own setups are `seed/setup/<name>.json`, which only the seed reads (`docs/sit-seed.md`).
Names are lower case with `-`, after one folder when the file is in one: a product's own file is in the folder of its
module, named as the module's event file with `-` (`trade-creation/fx-trf`, of `trade_creation`), so that `setup/`
lists the bodies a step names. `{currentSysSeconds}` in `product-create` and in a schema file becomes a second of the
run (`ProductApiClient`), so that each run creates a product of its own; `{compositionId}` in
`product-event-configure` becomes the product's composition ID, every `_` a `-`.

## Recorded responses

`response matches current scenario` (behind the outcomes of `api/common_api.snippet`, `the '<x>' is retrieved
successfully`, `the '<x>' request is rejected with ...`, after the status code check) compares the response strictly with `data/api/expected/<event>/<caseId>.json`:

| Situation | Run | Result |
|---|---|---|
| Regression | `mvn test` | strict comparison |
| New product or case | `mvn test`, then the compaction | its file is recorded and the scenario fails once: compact, review the file against the requirement, commit, run again |
| The API changed on purpose | `OREO_EXPECTED=update mvn test ...` (or `-Doreo.expected=update`), then the compaction | the files are rewritten in full and compacted again: review `git diff`, commit |

The values that change from run to run are masked by the case's `dynamicFields` (path -> rule) when the file is
recorded:

| Rule | Still checked |
|---|---|
| `type` | presence and type of the value; on an array (`${json-unit.any-array}`), that it is an array, of any length and content; not on an object |
| `type-tree` | the whole structure (array lengths included), and the type of every leaf |
| `regex:<pattern>` | the value matches the pattern |
| `var:<name>` | the value equals the scenario variable `<name>` of this run (`createdTradeId`, stored by `a live '<product_type>' trade is created via api`) |
| `request:<path>` | the value equals what this run's request has at `<path>`: a date the request gives as `${date:T+1}`, an amount given as a share |
| `sort:<key>[,<key>...]` | everything: masks nothing, puts an array's elements in the order of those keys' values (as text) in the recording and in the response compared with it; for an array whose order changes from run to run |
| `ignore` | nothing; only when the others cannot work |

A path is keys joined by `.`, `[n]` for one array element, `[*]` for all, `[<key>=<value>]` for the elements whose
`<key>` is `<value>` (`{basic}.tags[name=TransactionId].value`: one tag, wherever it is). `*` as a key is every
value of an object, for keys that change per product or that a path cannot name (`FX:EURSGD@[BFIX]-1500-JP TYO`):
`"data.fixings.*": "type"` checks that each fixing is an array while every key stays in the file, compared exactly. A rule whose path is not in the response fails the recording, so rules are written after a run
shows what changes (`suggest <event>`), never guessed; the exception is a new field the requirement says is dynamic
("A new response field"). Mask only what is truly dynamic: never a business message or value, and never to make a
case pass. A rule goes into the narrowest layer that covers it ("Where a value goes"): every case → `defaults`, one
product → `byProduct`, one case → the row.

A path may start at a shared part instead of the response root: `{basic}.tradeDate`, or `{instrument}` for the whole
part. It takes the part's path in the case's event (`sharedFragments`, "Shared parts"): `data.trade.basic.tradeDate`
in creation, `data.basic.tradeDate` in an event without `trade`, from one rule. The block `trade-response-parts` of
`api/common.json` holds them beside the parts. A case without the part (`"sharedFragments": null`, or the part `null`)
has none of its rules. Never edit an expected file by hand: change the rule and record again.

An API case that never compares its response with a recording (`trade_audit`: it calls a series of APIs, then checks
the database) carries the tag `@expected#none`, on its Scenario or Scenario Outline line, or once on the Feature or
Rule line for all of them. It has no expected file: `check` neither asks for one nor accepts one left from before
the tag, and `response matches current scenario` fails in it. Not on an `Examples` table, not on a UI case.

`var:<name>` records `"${var:<name>}"`, and only when the actual value is the variable's value; before each
comparison the variable's value of that run is put in its place. It takes text, a number or a boolean, and a
scenario that has not stored the variable fails. Example, a risk query by the trade of the case:
`"dynamicFields": { "data.tradeId": "var:createdTradeId" }`.

`request:<path>` works the same way with the request of the run: it records `"${request:<path>}"`, only when the
actual value is the request's value at `<path>`, and each comparison puts in the value this run sent (an event's
request as sent, its shares as amounts; otherwise the case's request, its dates and times resolved at the scenario's
start, so a `${datetime:T}` compares too). The expected file
never holds the date, so it does not go stale, and the response is still checked against the exact value given. The
path starts at the request body and names one value (no `*`, `[*]` or `{part}`); a key on an array takes the
`value` of the element with that `key`, so an event's `{ "key": "settleDate", "value": "${date:T+2}" }` is
`data.settleDate`. Numbers compare by value (`35000` = `35000.00`), text exactly: a response that writes the date in
another format (`2026-11-20T00:00:00Z`), or moves it to a business day, does not match; there `regex:` is the rule,
and the business rule is reported as open, not guessed. Example, an early termination whose request gives
`settleDate`: `"dynamicFields": { "<path of the date in the response>": "request:data.settleDate" }`, the response
path taken from a recording (`suggest <event>`).

### Lifecycle events: the retrieved trade

A lifecycle event waits for the checker: its response only says that the request was taken, the trade says what the
event did once it is approved. So the response is checked lightly (`the '<event>' event is submitted for checker
approval`: 200, `SUCCESS`, a checker task, stored as `createdTaskId`), and the recording is the trade the event ran on,
read after the approval (below). The positive row says so with the blocks of `api/common.json`:

```jsonc
{ "id": "TC-TRADE-ALLOCATION-<product_type>-API-001", "use": ["live-trade-parts", "retrieved-trade"] }
```

`live-trade-parts` gives the parts of the trade once booked downstream their shared files and rules (the Live basic's
own, the submitted instrument's: "Shared parts", below); `retrieved-trade` gives them their paths (`data.trade.basic`,
`data.trade.instrument`) and masks the trade ID, the trace's and the Cortex trace's; other values that change from run
to run go into the row after the first recording (`suggest <event>`). A rejection keeps the event's response, with
`"dynamicFields": null`. The trades an event creates are neither recorded nor checked: no
response names them.

An approval's success (`the trade is booked downstream and becomes '<status>' with all its details`) records the
same way: the approval is answered at once (200, checked), the trade is found once the downstream booking is back,
read until it has the status, and that read is the recording, with the same blocks in its row
(`api/trade_creation_approval.json`). A rejection's case checks the trade's status only (`@expected#none`).

## Base and patch

The variants of a case return mostly the same response, so a variant's file holds only its differences from a
base case of the same product. The event file declares the base once:

```jsonc
"defaults": { "expectedBase": "TC-TRADE-CREATION-<product_type>-API-001", ... }
```

`<product_type>` becomes the case's product, so `FX_TRF-API-002` builds on `FX_TRF-API-001`. A case without a
product, and the base case itself, have no base; a `byProduct` entry or a row may name another base, or `null`.
A base has no base of its own.

```json
{
  "_base": "TC-TRADE-CREATION-FX_TRF-API-001",
  "_patch": [
    { "op": "replace", "path": "/data/trade/basic/eventStatus", "value": "..." },
    { "op": "add", "path": "/data/trade/basic/udf", "value": [ "..." ] }
  ]
}
```

The case is compared strictly with the base's file plus the ops. Recording always writes the full response; the
compaction, `mvn -Ptest-data process-test-classes "-Dexec.args=compact trade_creation"` ("Commands", below; `compact all` for every event), then turns the variants into
patches. Objects are compared key by key, arrays of the same length element by element, other arrays are replaced
whole. A case with a base is always written as its patch: the form follows the data, never the length, so a new shared
part (`shared`, `compact all`) or a new recording does not turn a patch into a full file or back. The base itself is
written in full, its shared parts as references; the patch applies to the base with those references resolved, so a
change of a shared part reaches the variants through their base. A patch that is not shorter than the case's full
form is written all the same and reported (`[warn]` in `check` and `compact`): `"expectedBase": null` in the case's
row (a rejected request, say) keeps it in full, with its shared parts as references. Any problem (a base without a
file, a patch that does not apply) stops it before a file is written, and a second run changes nothing. Then review
`git diff` and commit. A change every variant shares (a new response field) shows in the base files only.

Re-record a base together with its variants. A base recorded alone can leave a variant's patch that no longer fits
(an `add` on a key the base now has); that case then fails with an error naming the op. The way out is in the error:
record the case again with `OREO_EXPECTED=update` (update mode does not read the file), then compact.

## Shared parts

Several events return the same part of a trade: creation and query both return `data.trade.basic` and
`data.trade.instrument`. Each is kept once per product in `data/api/expected/_shared/<name>.json`, and an expected file
refers to it at the place of the part, with only the keys that differ:

```jsonc
// expected/trade_creation/TC-TRADE-CREATION-FX_TRF-API-001.json
"trade": { "basic": { "_shared": "basic/FX_TRF" }, "instrument": { "_shared": "instrument/FX_TRF" }, ... }
// another event, the same trade in another state
"basic": { "_shared": "basic/FX_TRF", "status": "Live" }
```

`sharedFragments` maps a part's name to its file or to its path, in any layer: a value with `/` is the file
(`expected/_shared/<file>.json`; `<product_type>` becomes the case's product, a case without a product does not share
it), a value without is the path of the part in this event's response. The block `trade-response-parts` of
`api/common.json` names the two trade parts, their files and their dynamic values (written against the part,
"Recorded responses"); every event whose response holds them names the block in `use` and gives their paths:

```jsonc
// api/common.json
"trade-response-parts": {
  "sharedFragments": { "basic": "basic/<product_type>", "instrument": "instrument/<product_type>" },
  "dynamicFields": { "{basic}.tradeDate": "type", "{basic}.maturityDate": "type", "{basic}.productCommon_PremiumPaymentDate": "type" } }
// trade_creation.json, trade_query.json
"defaults": { "use": ["setup/trade-create", "trade-response-parts"],
              "sharedFragments": { "basic": "data.trade.basic", "instrument": "data.trade.instrument" } }
// an event whose response holds the submitted parts without "trade"
"defaults": { "use": ["trade-response-parts"],
              "sharedFragments": { "basic": "data.basic", "instrument": "data.instrument" } }
```

**The Live trade has a basic of its own.** Once approved and booked downstream, the trade `GET /trades/<id>` returns is
not the submitted one: its `basic` gains the downstream booking's `tags` and fields (`tradeState`, `sourceSystemLinkId`,
`tradeEvent_EventId`, ...), loses others (`eventStatus`, `riskPortfolio`, ...) and gives its numbers as decimals. A
reference cannot remove a key, so such a part could not refer to the submitted one and stayed in full in every case. Its
`instrument` is the submitted one, which the approval does not change. The block `live-trade-parts` gives `basic` a file
of its own, `expected/_shared/live/basic/<product_type>.json`, with its own rules, and `instrument` the submitted
trade's file, `instrument/<product_type>`; the rows that record a retrieved trade (an approval's or a lifecycle event's
success) name it before `retrieved-trade`, which gives the paths. A part's file is the last layer's: a row that named
both blocks of parts would get the Live basic and both sets of rules. So would a row of an event whose `defaults` name
`trade-response-parts`: an approval's response (`data.basic`) is not what such a row records, and its `defaults` give it
neither the parts' paths nor rules.

```jsonc
// api/common.json
"live-trade-parts": {
  "sharedFragments": { "basic": "live/basic/<product_type>", "instrument": "instrument/<product_type>" },
  "dynamicFields": { "{basic}.auditTimestamp": "type", "{basic}.tradeDate": "type", ...,
                     "{basic}.sourceSystemLinkId": "type", "{basic}.tradeEvent_EventId": "type",
                     "{basic}.tags": "sort:name,group", "{basic}.tags[name=TransactionId].value": "type",
                     "{basic}.tags[name=ORIGIN_ID].value": "type",
                     "{basic}.tags[name=MIFID_EXE_TIME].value": "type" } },
"retrieved-trade": {
  "sharedFragments": { "basic": "data.trade.basic", "instrument": "data.trade.instrument" },
  "dynamicFields": { "data.trade.id": "type", "data.trade.trace[*].timestamp": "type",
                     "data.trade.trace[*].traceId": "type", ..., "data.trade.cortexTrace": "type-tree" } }
// trade_creation_approval.json, trade_allocation.json, ...: the positive row
{ "id": "TC-TRADE-ALLOCATION-<product_type>-API-001", "use": ["live-trade-parts", "retrieved-trade"] }
```

A value the downstream booking makes per run is a rule of `live-trade-parts`, written against the part, read from
retrieved Live trades: its timestamps (`auditTimestamp`, `effectiveDateTime`, `executionDateTime`) and dates
(`tradeDate`, `maturityDate`, `productCommon_PremiumPaymentDate`) and the downstream booking's link and event IDs
(`sourceSystemLinkId`, `tradeEvent_EventId`). Its tags stay checked one by one (name, group, type and value), but two
runs of one product listed them in another order: `"{basic}.tags": "sort:name,group"` keeps them in the order of their
names, in the recording and in the response compared with it, and a tag whose value is the run's is masked by its name,
wherever it is: `"{basic}.tags[name=MIFID_EXE_TIME].value": "type"`. A failure names the tag by its place in that order
(`tags[7].value`); the recording shows which tag it is. Each product compares its own tags with its own recording, so
products may have other tags: the block masks only those every Live trade has (`TransactionId`, `ORIGIN_ID`,
`MIFID_EXE_TIME`), a product's own goes to the event's `byProduct` (`trade_creation_approval`'s `FX_TRF`: the tags that
repeat its dates), and `suggest` names them so. The instrument's rules are not inherited from `trade_creation`: a
product whose instrument has values of the run masks them in the event's `byProduct`, as `{instrument}.<path>`. A value
outside the parts is `retrieved-trade`'s when every retrieved trade has it: the trade ID, each trace entry's
`timestamp`, `traceId`, `comments` and `metadata.effectiveTimestamp` (`[*]` skips an entry without the key; the entries'
action, category, type and user stay checked) and the Cortex trace, checked by its structure. What only some products
have is the event's `byProduct`'s: cashflows whose number changes from run to run (`"data.trade.cashflows": "type"`, an
array of any length: what `type-tree` cannot check, and `ignore` would not check at all), `tradeDetailsSchedule` or
`tradeDetailsSchedulePayoffs`. A rule must match: a shared one a product's response lacks is set to `null` for it. A new
one comes from `suggest <event>` after a recording, never guessed.

A part with a file and no path, or a path and no file, is a load error. `null` removes one part (`{ "instrument":
null }`: file, path and rules) or every part (`"sharedFragments": null`): a case whose response does not hold the
parts (a rejected request) says so, and none of their rules apply to it. A case whose response holds the part but
should not share it nulls that part only; its other parts keep their rules.

When the file is read, a reference becomes the shared part with the reference's keys replacing the part's keys of the
same name; the case is compared with that full response, as before. The compaction writes both the shared files and
the references, in a file kept in full (a patch on a base works on the base's full response):

- a part with no file yet is taken from the first case that has it: first the events of `sharedSources`, in their
  order, then the other events by name; case IDs in order within an event;
- a part that lacks a key of the shared one stays in full in the case's file (a reference cannot remove a key), as
  does a part that is not an object (a whole-part placeholder);
- `compact all` takes every part again from the first case that has it and deletes the shared files no case uses;
  `compact <event>` keeps the shared files there are, and takes a missing one from the source events (whose own files
  it does not rewrite);
- `shared <case ID>` makes the parts of one chosen case the shared ones, for example after recording it again
  because the API changed the part: `compact <event>` alone would keep the old part and leave every new key in
  the case's file.

`sharedSources` in `api/common.json` names the events whose recordings are the shared parts, here
`["trade_creation", "trade_creation_approval"]`: the submitted trade's parts are creation's, the Live trade's the
approval's (creation has none), and the other events (a lifecycle event's retrieved trade, say) refer to them, with
their own differences (`"version": 2`, the event's tags) beside the reference. Without it, the event first by name would
give the parts. A source without recordings is skipped; an event whose path differs (`data.basic` without `trade`) gives
its own paths for the same names.

A part looks the same in every event only when every event masks its dynamic values with the same rules
(`dynamicFields`): an unmasked date in one event is a key that differs, kept in that event's files. Re-record a shared
part's events together, then `compact all`.

## Commands

The offline tool is normal test-source code in `src/test/java/com/example/module/oreo/tools/`, entry point
`TestDataTool.java`. It uses the runtime data code of `src/main/java/com/example/module/oreo/testdata/`, which the glue
uses too; neither imports the glue (CLAUDE.md, section 1). Decisions about the data that are not code live in
`src/test/resources/test-data.properties`: `check.knownMissingSetups`, the setup files named but not written yet, and
`check.maxCasesPerFeature.<api|ui>`, the most cases one feature file may run.
The `test-data` Maven profile compiles it, refreshes test resources and supplies dependencies automatically.
From the project root on the company machine, use the same commands
in PowerShell, macOS and Linux (each line is a separate operation):

```shell
mvn -Ptest-data process-test-classes
mvn -Ptest-data process-test-classes "-Dexec.args=sync-examples"
mvn -Ptest-data process-test-classes "-Dexec.args=case TC-TRADE-CREATION-FX_TRF-API-001"
mvn -Ptest-data process-test-classes "-Dexec.args=suggest trade_creation"
mvn -Ptest-data process-test-classes "-Dexec.args=suggest trade_creation --write"
mvn -Ptest-data process-test-classes "-Dexec.args=compact trade_creation"
mvn -Ptest-data process-test-classes "-Dexec.args=shared TC-TRADE-CREATION-FX_TRF-API-001"
mvn -Ptest-data process-test-classes "-Dexec.args=shared TC-TRADE-CREATION-<product_type>-API-001"
mvn -Ptest-data process-test-classes "-Dexec.args=unused-steps"
mvn -Ptest-data process-test-classes "-Dexec.args=coverage"
mvn -Ptest-data process-test-classes "-Dexec.args=coverage --by productId"
mvn -Ptest-data process-test-classes "-Dexec.args=coverage --by tradeType"
mvn -Ptest-data process-test-classes "-Dexec.args=coverage --by tradeTypeProductId"
mvn -Ptest-data process-test-classes "-Dexec.args=coverage --html"
mvn -Ptest-data process-test-classes "-Dexec.args=seed-report"
mvn -Ptest-data process-test-classes "-Dexec.args=seed-payload SEED-TRADE-024"
```

The first command defaults to `check`. Each command first runs the unit tests of the code that decides what a
case sends and what its response is compared with (`ResponseMaskerTest`, `ExpectedResponsesTest`, `JsonPatchTest`,
`TestDataRepositoryTest`, `JsonLayersTest`, `ResponseSuggestionsTest`, `UnusedStepsTest`, `CoverageTest`, `CoverageHtmlTest`, `CapabilityTest`, `SeedDataTest`; their data is written in the
tests themselves, none of it lives under
`src/test/resources`, except that `SeedDataTest` also checks the seed's catalog against its features): a failing one stops Maven before the tool reads any data. The commands stop before the
`test` phase: they do not run Cucumber. A failed check fails Maven. Plain `mvn test` retains its existing behavior and does not activate
this profile. The company Maven repository needs `org.codehaus.mojo:exec-maven-plugin:3.6.4`.
After deleting resource files, add `clean` before `process-test-classes` to remove stale copied files.

The Genie dependencies are SNAPSHOTs, which Maven checks against the remote repository once a day and downloads again
whenever a new one is published, even though the local repository has them. These commands read only local files, so
run them offline once the dependencies are there: `mvn -o -Ptest-data process-test-classes "-Dexec.args=coverage"`
(`-o`: no remote at all; a missing dependency fails with "offline mode", then run once without it), or with
`-nsu` (no snapshot updates; a missing dependency is still downloaded). To make `-nsu` the default of your own
machine, set the environment variable `MAVEN_ARGS=-nsu` (Maven 3.9 or later); never in `pom.xml` or a committed
`.mvn/maven.config`, as the pipeline needs the latest SNAPSHOTs. To take a new Genie SNAPSHOT, run once without them,
or with `-U`.

- `check`: one `[ok]` or `[FAIL]` line per check, its problems and `[warn]` lines below it; exit code 1 on a problem.
  Run it before committing a change to the data, the features, `ProductDatFiles`, `Capability`, or a step or snippet
  that names setup data. It checks that:
  1. every data file loads (event files, `common.json`, setup files); every `byProduct` product has its dat file;
  2. every case of every feature resolves; its event file and channel match the feature;
  3. every row and event file has its feature;
  4. every API case has its expected file and every expected file its case; a case tagged `@expected#none` has none,
     and a file left for it is a problem;
  5. the `dynamicFields` rules agree with the expected files (warning: a placeholder without a rule);
  6. the expected files resolve and are compacted (warning: a file `compact` would still change);
  7. every setup name the code, snippets or features use has its `data/setup/` file, except those of
     `check.knownMissingSetups` (the user's decision; never add a name to get `[ok]`);
  8. the product Outlines' `Examples` match the registry ("Products and capabilities");
  9. every product with a capability has its default dat file;
  10. no feature file runs more cases than `check.maxCasesPerFeature.<api|ui>` (warning only; a split by business
      behavior renames case IDs, so it is the user's decision:
      [generation standard §3.3](standards/bdd-feature-generation-standards.md#33-feature-size));
  11. no API snippet only renames a shared outcome of `api/common_api.snippet` (its body one outcome step, or the
      status check of a status an outcome covers, plus `response matches current scenario`).

  It does not check case-ID uniqueness across features, scenario tags or step wording.
- `sync-examples`: writes the product Outlines' `Examples` from `ProductDatFiles` ("Products and capabilities").
- `unused-steps`: lists the snippets and Java steps no feature reaches, walking from the feature steps through the
  snippet bodies, and the steps nothing here defines (Genie's built-ins, or a step that is missing). It writes nothing
  and never fails. It lists first what nothing calls, then what only unused snippets call, with those callers after
  `<-`: such a step is called in a snippet file, but no feature reaches that snippet, so delete the first list, then
  run it again. A Java step marked `[method called from Java]` is used by its method: only the annotation is unused.
  Run it on the company copy before deleting anything: the public copy has fewer features and fewer steps.
- `coverage`: prints the product x capability matrix: one row per capability, one column per product of
  `ProductDatFiles`, each cell the product Outlines that run for that product, `API/UI`: `4/5` is 4 API cases and 5 UI
  cases, `1/0` API cases only, `0/1` UI cases only (`@wip` ones counted apart); the report says so above the table.
  `-` is a capability the product does not support, `NONE` one it supports with no Outline running for it, `*` an
  Outline still without the product's row (`sync-examples` adds it). Below the matrix: the gaps (supported, no case,
  and `sync-examples` would not change it: a scenario to write) and the cells to sync. It writes nothing and never
  fails. Only product Outlines are counted: a Scenario with a fixed product says no capability. Whether each case has
  its data and recording is what `check` reports. Run it after `sync-examples` when a product is added, and give the
  product's column to QA for the review. `--by` changes what a column is, for readers who look at products another
  way: `--by productId` one column per product ID a case sends with its composition (`FX_PSCRIPT / FX_CO`: the
  composition's default from `ProductDatFiles`, and another column for the cases whose data sends another
  `productId`; such a column has no gaps of its own, the default one answers for the composition), `--by tradeType`
  one column per trade type, the `tradeType` of the composition's recorded trade (`expected/_shared/basic/<C>.json`;
  `(not recorded)` before its first recording), its compositions counted together, and `--by tradeTypeProductId`
  one column per trade type and product ID its compositions' cases send (`FXTRF / FX_PSCRIPT`), the compositions
  that send it counted together: which product IDs a trade type has, as the default and the other columns of
  `--by productId` do (`--by tradeType` and this one print which compositions each column gathers, a line each).
  `coverage --html` prints the
  matrix and also writes it as a page, `target/coverage/coverage.html`, for readers outside the team, every view in
  it behind a switch (composition, product ID / composition, trade type, trade type / product ID): one tab per capability group (the trade
  lifecycle first), one row per composition, product ID or trade type, each cell two dots, API and UI, the counts on
  hover, a row's cases on a click, with the product ID each sends. The
  page is one file with nothing loaded from elsewhere: it opens offline, and a pipeline can publish it as a build
  artifact. Its data is written beside it, `coverage.json`, for other tools. Both are generated: never commit
  them. The page's template is `src/test/resources/tools/coverage-report.html`; it changes with `CoverageHtml`, so
  copy both together. The template names the form of data it reads (`data-format` on its data element):
  `coverage --html` refuses a template of another form, and a page that cannot read its data says so instead of
  showing an empty table.
- `seed-report [<run ID>|all]`: the summary of a run of the SIT seed for UAT (the latest by default, `all` for every
  run), `target/seed/seed-report-<run ID or all>.csv` and the same as a page (`.html`, from the template
  `src/test/resources/tools/seed-report.html`), from the seed's manifests ([sit-seed.md](sit-seed.md)), a row per
  booking with its trade ID, Itradeable Type, portfolio and risk portfolio; never fails on a failed booking, it
  lists it.
- `seed-dats`: each seed case's dat path and its state (to export, real, the E2E default, shared with an earlier
  case), `target/seed/seed-dats.csv` ([sit-seed.md](sit-seed.md), "Dat files from Cortex").
- `seed-payload <case ID>` or `seed-payload all`: what a seed case's booking sends, its trade part as the seed sends
  it (`SeedData.bookingRequest`) and its dat file, `target/seed/payload/<case ID>.json`, printed for one case; a
  case its own file does not let book is written with why ([sit-seed.md](sit-seed.md)). Fails only on a case
  whose data does not resolve.
- `suggest <event> [--write]`: reads the event's recordings and prints the `dynamicFields` rules they need and the
  `expectedBase` that suits them; `--write` adds the rules to `data/api/<event>.json` ("Suggestions", below).
- `compact <event>` or `compact all`: the compaction of "Base and patch" and "Shared parts". It lists the files it
  rewrites, with their form, and counts the unchanged ones; `shared` reports the same way.
- `case TC-TRADE-CREATION-FX_PSCRIPT_TRF-API-002`: prints the merged data of one case: the applied layers, the dat
  file, the request, the `dynamicFields`, the `expectedBase`, the expected file (full, or patch on which base) and the
  expected response in full.
- `shared TC-TRADE-CREATION-FX_TRF-API-001` (or the path of its expected file, or `TC-TRADE-CREATION-<product_type>-API-001`
  for every product's case that has a recording): the shared parts the case declares
  become what its file holds (resolved: base, patch and references applied), then every event is compacted again
  against them, so every case still expects what it did; a case whose part now differs keeps the keys that differ
  beside its reference, or its part in full when it lacks a key of the new part. A part the case holds as a
  placeholder, not an object, is kept, and so are the parts it does not declare. Nothing is written on a problem.

The unit tests stay out of a plain `mvn test` (the pipeline runs `OreoTest` only). They are JUnit 4, and the profile
fails when none ran: should it report no tests (a JUnit Platform without the vintage engine), add
`org.junit.vintage:junit-vintage-engine` in test scope. Change a rule of the data code together with its test; a
failing one is fixed, never skipped with `-DskipTests`.

Run from the project root (the tool finds the project through `target/test-classes/data`), always through the Maven
command, never the compiled class directly (it would read stale classes and resources). In PowerShell quote each `-D`
argument whole.


### Suggestions

`suggest` is for the step between a recording and `compact`. It prints what the recordings show; with `--write` it
adds the `dynamicFields` rules to the event's data file, for a person to judge in `git diff`.

1. **`dynamicFields`.** A plain value (not yet a placeholder) is reported when it looks generated: a date or date-time,
   a UUID, an ID such as `CHK-12345` or `TRD0001234`, a hex trace ID, an epoch time (rule `type`), or a text that holds
   one (rule `regex:` with the rest of the text kept literally, `.*` for the generated part). Stronger evidence: a value
   that changed since the committed recording of the same case, whatever it looks like, so a re-recording
   (`OREO_EXPECTED=update`, not committed) followed by `suggest` finds the values a pattern misses. Each rule is placed
   in the narrowest layer that covers it: `defaults` when every case with the path has it and every product has such a
   case, `byProduct.<P>` when every case of P has it (a product's only case too: a `<product_type>` row is every
   product's), otherwise the case's row, in its `byProduct.<P>` on a `<product_type>` row; an array index found in
   several elements becomes `[*]`. In an array a `sort:` rule orders, an element is named by its first sort key
   (`tags[name=LAST_RISK_DATE].value`), not by its index. A recorded case that inherits a new `defaults` rule but has no
   such path (a rejected case) gets the path as `null` in its row. `As data` lists each object of the event file and the
   rules it gets; `--write` adds them there, after the object's last member and in its layout (one member per line, or
   on the row's one line), creating the objects it lacks, and changes nothing else. It never replaces: a path the object
   has already, an object that is `null` (`"dynamicFields": null`) and a case without a row of its own are listed as
   `not as data`, for a person. So is a value the request sends as it is: fixed data, not a value of the run (dynamic
   only when the request's is, a `${date:...}`). Judge each, in `git diff` after `--write`: the ID this scenario created
   is better `var:createdTradeId`; a value that differs per product but not per run is data, not a rule. Then record
   again: a rule masks a value only when the response is recorded.
2. **`expectedBase`.** Per product with two recorded cases or more, every case is tried as the base of the others,
   each written as its patch or in full, whichever is shorter (in full: `"expectedBase": null` in its row), and the
   characters left are
   counted; the declared base is shown beside the best. When the declared base is within 10% of the best for every
   product it says to keep it (the plain case is the easier base to read a patch against); otherwise the best as
   `defaults` (`TC-<EVENT>-<product_type>-API-<NNN>`) when every product's best has the same number, per product when
   they differ, none when no patch is shorter than its full response.

Mask first, then choose the base: the base is measured on the recordings as they are, and an unmasked date makes
every variant differ from it.
## Maintenance

| Task | What to change |
|---|---|
| New product | `ProductDatFiles` constant (composition ID, default product ID) with its capabilities, and `data/dat/<P>/<P>.dat`; `mvn -Ptest-data process-test-classes "-Dexec.args=sync-examples"` writes it into the Outlines' Examples; `byProduct` only where its data or dynamic fields differ; run the API cases, compact, review the recorded files, commit (no base to declare: `defaults` covers every product). The skill `.claude/skills/onboarding-e2e-product` walks through it |
| New positive case | nothing when it runs on the defaults; otherwise a row with the feature's ID; after the recording, compact |
| New negative case | a row with the `request` change and `"dynamicFields": null` |
| New API case that checks the database, not the response | the tag `@expected#none` on it (or on its Feature); no expected file |
| New event | `data/<channel>/<event>.json`, named after the feature file; shared blocks through `use`. For its Outlines with `<product_type>`: a `Capability` constant named as in the replay project's `framework/products.ts`, the tag `@capability#<name>` on them, the capability on the products that support it, then `mvn -Ptest-data process-test-classes "-Dexec.args=sync-examples"` |
| A field turns out dynamic | its rule in the event file (`defaults` or `byProduct`), then record again |
| A new field in every product's response | "A new response field", below |
| The API changed a response on purpose; a case fails its comparison | "Updating a recorded response", below |
| A shared part (`basic`, `instrument`) has to change | "Updating a shared part", below |
| A new field in every product's request | its value in the block the event's rows `use` (trade creation, API and UI: `setup/trade-create`) or in `defaults.request`; a product whose value differs overrides it in its row; then record its responses as for a new response field |
| A field of one product's trade body (its trader's PSID, its dates, a field of its own) | `data/setup/trade-creation/<composition>.json` (`trade-creation/fx-trf`), which its entry in `setup/trade-create.json` only extends: never in the entry itself; the trade preconditions, the API trade creation cases and the UI New Trade form take it with `trade-create`; record the product's API cases again |
| A case on a trade of another kind (back-to-back, a StepIn) | the case's row; the product's trade stays its plain single-leg one: `"request": { "basic": { "btbType": "BTB-3", "btbPortfolio": "<portfolio>" } }`, which the API request and the UI New Trade form both take. A StepIn of a product whose file gives `udf` (a list, so replaced whole): the row's `byProduct` gives the StepIn tags, then the product's; for the StepIn preconditions, the `byProduct` of `setup/trade-create-stepin-*.json` |
| A UI case whose draft or pending trade needs values of its own (today's trade date) | the case's row, only what differs: `"request": { "basic": { "tradeDate": "${date:T}" } }`. Its file's defaults `use` the trade, `setup/trade-create`, and the product's file when the case IDs name no product (`ui/trade_creation_approval.json`): the step sends the case's merged trade. Not for a live trade or a StepIn one: those are the setup's |
| A case whose precondition submits an event with values of its own (the approval of a withdrawal with another reason) | the same way: its file's defaults `use` the event, `setup/trade-withdrawal` or `setup/trade-amendment`, and its row gives only what differs: `"request": { "reason": "..." }`. Without that `use` the row is not the whole event and the setup is sent |
| Change the default counterparty or portfolio | `setup/trade-create.json` (a product's portfolio: its file, `setup/trade-creation/<composition>.json`): the trade preconditions, the API trade creation cases and the UI New Trade form all take it from there; record the API cases again |
| New setup payload | `data/setup/<what-it-prepares>.json`, referenced by that name |

### A new response field

The API adds a field to the response of every product (or of several events). Record it, never add it to the expected
files by hand: the recording is what proves the system returns it.

1. **Decide what the value is, from the requirement** (not from a recording): fixed (the same for every product, or
   per product but the same on every run), dynamic (a timestamp, a generated ID), or the value of a scenario variable.
2. **A dynamic value gets its rule before the recording**, in the layer that covers every case that returns the field:
   - in `basic` or `instrument`: the block `trade-response-parts` of `api/common.json` for the submitted trade,
     `live-trade-parts` for the trade once booked downstream (both, when both have the field), written against the
     part (`"{basic}.<field>": "type"`), so every event that uses the block masks the shared part the same way,
     wherever its response holds the part;
   - in one event's response only: that event's `defaults.dynamicFields`;
   - returned by some products only: their rows (`byProduct`), since a rule whose path is not in the response fails
     the recording.

   A fixed value needs no rule: it is compared exactly. A value equal to a scenario variable takes `var:<name>`;
   one equal to a value of the request (a date the request gives as `${date:...}`) takes `request:<path>`.
3. **Record every case that returns the field, events together** when the field is in a shared part:
   `OREO_EXPECTED=update` as an environment variable, with the narrowest `--name` filter that covers them (the API
   cases book real trades).
4. `suggest <event> --write` for each recorded event: a value still reported as generated needs a rule; review the
   rules it wrote in `git diff`, record again.
5. `compact all` (not `compact <event>`, and not `shared <case ID>`: the shared parts are taken again from the
   `sharedSources` recordings, now with the field), then `check`.
6. Review `git diff`: a field in a shared part adds one line to each product's `_shared/<part>/<P>.json` and leaves
   the case files as they were; elsewhere, one line to each product's base file, the variants' patches unchanged. A
   dynamic value shows as its placeholder, never as a real value.

### Updating a recorded response

The API changed a response on purpose and a case now fails its comparison. On the company machine, from the
repository root; the example is `TC-TRADE-CREATION-FX_TRF-API-001`, put the case's own ID in its place.

1. **Confirm the change is intended**: read the failure against the requirement. A recording shows what the system
   did, not what it should do; a disagreement is reported, not recorded.
2. **A value that differs on every run (an ID, a date) is not an update**: add its `dynamicFields` rule ("Recorded
   responses", above) and continue with step 3.
3. **Re-record** in update mode, which overwrites the file with the full response without reading it. A base case
   (`...-API-001`) is re-recorded with its variants in the same run (`--name ^\[TC-TRADE-CREATION-FX_TRF-API-\d+\].*$`),
   or their patches may no longer apply:

   ```shell
   OREO_EXPECTED=update mvn -B test -Dtest=OreoTest "-Dcucumber.options=--name ^\[TC-TRADE-CREATION-FX_TRF-API-001\].*$"
   ```

   PowerShell: `$env:OREO_EXPECTED = "update"` before the command, `Remove-Item Env:OREO_EXPECTED` after it.
   `-Doreo.expected=update` is the same switch as a system property; the environment variable also reaches the
   runner's forked JVMs. Unset it afterwards, or every later run re-records instead of comparing.
4. **Compact** the event: the variants become patches on their base again.

   ```shell
   mvn -Ptest-data process-test-classes "-Dexec.args=compact trade_creation"
   ```

5. **Check** the data offline:

   ```shell
   mvn -Ptest-data process-test-classes
   ```

6. **Review `git diff`** of `data/api/expected/` against the requirement: a wrong value recorded is a wrong
   expectation. Never edit an expected file by hand.
7. **Run the case again without update mode**: it must pass.

   ```shell
   mvn -B test -Dtest=OreoTest "-Dcucumber.options=--name ^\[TC-TRADE-CREATION-FX_TRF-API-001\].*$"
   ```

A new case needs none of this: its first run records the file and fails once; compact, review, commit.

### Updating a shared part

`data.trade.basic` and `data.trade.instrument` are kept once per product in `data/api/expected/_shared/`, taken from the
events of `sharedSources` in `api/common.json`: the submitted trade's (`basic/`, `instrument/`) from `trade_creation`,
the Live trade's basic (`live/basic/`) from `trade_creation_approval`; a Live trade's instrument is the submitted one;
the other events refer to them ("Shared parts", above). For the Live basic, read `TC-TRADE-CREATION-APPROVAL-` for
`TC-TRADE-CREATION-` below, and `live-trade-parts` for `trade-response-parts`. On the company machine, choose by why the
part changed.

**A. The API changed the part on purpose** (a key added, removed or renamed):

1. Re-record the case that gives the part, for every product:

   ```shell
   OREO_EXPECTED=update mvn -B test -Dtest=OreoTest "-Dcucumber.options=--name ^\[TC-TRADE-CREATION-.*-API-001\].*$"
   ```

2. Make its part the shared one; `<product_type>` stays as written (every product's case). Every other case is
   compacted again and still expects what it expected: the keys that differ stay beside its reference.

   ```shell
   mvn -Ptest-data process-test-classes "-Dexec.args=shared TC-TRADE-CREATION-<product_type>-API-001"
   ```

3. Check, then review `git diff` (step C below).

**B. A `dynamicFields` rule was added or changed, or the API added a field** ("A new response field", above):

1. Put the rule in place first: `trade-response-parts` (or `live-trade-parts`) in `api/common.json` for `basic` /
   `instrument`.
2. Re-record every event that holds the part, together, with the narrowest filter that covers them (the API cases
   book real trades):

   ```shell
   OREO_EXPECTED=update mvn -B test -Dtest=OreoTest "-Dcucumber.options=--name <narrowest filter covering those events>"
   ```

3. Check the rules of each recorded event; add the ones still reported (`--write` adds them: review `git diff`) and
   record again:

   ```shell
   mvn -Ptest-data process-test-classes "-Dexec.args=suggest trade_creation --write"
   ```

4. Rebuild every shared part from the `sharedSources` recordings. Not `compact <event>` and not `shared`: they keep
   the old part, and every case gets the new key beside its reference.

   ```shell
   mvn -Ptest-data process-test-classes "-Dexec.args=compact all"
   ```

5. Check, then review `git diff` (step C below).

**C. Both: check and review**

```shell
mvn -Ptest-data process-test-classes
```

- A shared-part change shows in each product's `_shared/<part>/<P>.json`; the case files keep only their
  differences. Dynamic values appear as placeholders, never as real values; no real trade or task ID.
- A case with `expectedBase` is always written as a patch on its base, whatever the length; `[warn] ... is not
  shorter than its full form` suggests `"expectedBase": null` in that case's row.
