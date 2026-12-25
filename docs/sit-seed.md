# SIT seed

The SIT seed books trades in bulk for UAT: a live trade per product and a trade per lifecycle event, with a summary
of the trade IDs. It is not a test suite. It lives in this project because it calls the same API as the E2E cases,
through the same client (`TradeApiClient`): when the API changes, one fix serves both. Its data is its own: trade
bodies and event requests (`seed/setup/`), dat files (`seed/dat/`). The seed never reads the E2E's (`data/setup/`,
`data/api/`, `data/dat/`), nor the E2E cases the seed's: changing one never changes the other.

## What is where

| What | Where |
|---|---|
| Runner, never run by a plain `mvn test` (surefire excludes it) | `src/test/java/com/example/module/oreo/SeedTest.java` |
| Catalog: composition → Itradeable Type, what a pair needs beyond its IDs, variants, events, the amendment | `src/test/resources/seed/catalog.json` (`SeedData`) |
| What a run books: one row per seed case (a new trade, or an event or the amendment on a new trade) or variant | `src/test/resources/seed/features/*.feature` |
| The new trades booked from the booking page instead (the same cases) | `seed/features/seed_new_trades_ui.feature` |
| Steps | `glue/api/SeedSteps.java`; from the booking page, the flow `snippet/ui/flows/seed_trade.snippet` and the three steps it fills the form in with, `page new trade fills in the stored trade basic`, `... the stored Advanced UDF fields` and `... the other stored Advanced UDF fields` (`new_trade_page.snippet`) |
| Manifest: one file per run, one line per trade submitted, then one per booking or failure, with what it sent (request, dat, event request) | `target/seed/manifest-<run ID>.jsonl` (generated, never committed) |
| Summary for UAT | `TestDataTool seed-report [<run ID>\|<run ID>,<run ID>\|<run ID>..\|all]` → `target/seed/seed-report-<runs>.csv` and `.html` |
| The page's template | `src/test/resources/tools/seed-report.html`: new trades and lifecycle events in two sections, each with its search, status filter and copy |
| Each seed case's dat file and whether it is still to export | `TestDataTool seed-dats` → `target/seed/seed-dats.csv`, new trades then events and step-ins |

The seed features are outside `features/`: `OreoTest`, `check` and `sync-examples` do not see them.

## Bookings and catalog

A new trade is a **seed case** of the Excel's new-trade sheet: its case ID (`SEED-TRADE-001`, the scenario name), its
**composition** (the E2E's, mapped from the Itradeable Type in the catalog), **product ID** and **taxonomy**, the ISDA
taxonomy of column A after the asset class (`ComplexExotic`, `SimpleExotic:Digital`, `Metals:Precious:Exotic`). The
taxonomy labels the booking in the manifest and the report and can pick a catalog entry; it is never sent to the API.
An event row is a seed case too (`SEED-EVENT-001`): the event on a new live trade of a composition and product ID. An
amendment row too (`SEED-EVENT-002`, `012`), its own step and Outline: the amendment is the trade's update, not a
lifecycle event, booked the same way otherwise and reported among the events. A step-in row is a seed case too
(`SEED-STEPIN-001` full and `002` partial, FX_TRF), in the lifecycle events feature: a variant's body with the case's
own dat file and portfolio, reported among the events. Each row is one booking:

```gherkin
Given seed case 'SEED-TRADE-024' books a live trade of composition 'FX_PSCRIPT_TRF' and product ID 'FX_PSCRIPT' with taxonomy 'ComplexExotic' via api
Given seed case 'SEED-STEPIN-001' books a live 'stepin-full' trade of composition 'FX_TRF' and product ID 'FX_TRF' via api
Given seed case 'SEED-EVENT-004' books event 'termination' on a new live trade of composition 'FX_TRF' and product ID 'FX_TRF' via api
Given seed case 'SEED-EVENT-002' books an amendment on a new live trade of composition 'FX_TRF' and product ID 'FX_TRF' via api
```

One composition can be booked under several product IDs, and one pair under several taxonomies, each its own row.
A case ID is any name, its format unchecked (`SEED-UDP-TRADE-001` too). An event case is the case of a row that books an
event or the amendment (`books event ...`, `books an amendment ...`), whatever its ID: that, never its name, lets it
book without a file of its own (below), and a trade or step-in row needs its file even when its ID reads `SEED-EVENT-`.
`SeedDataTest` fails when a case ID is used twice, when two variant rows book the same composition, product ID and
variant (two seed cases may book one pair with their own `cases` entries), when a row's dat file or setup is missing,
and when a case that is not an event row has an `eventRequest`. Continue
the numbering for a new row; never renumber, UAT knows the cases by their IDs.

The catalog maps each composition to its Itradeable Type, holds what a pair needs beyond its two IDs and what each
case sends of its own:

```json
{
  "itradeableTypes": {
    "FX_PSCRIPT_TRF": "Cortex.Finance.Tradeable.PayoffScript.Ctrl.TRFGeneric",
    "FX_TRF":         "Cortex.Finance.Tradeable.TRF"
  },
  "trades": [
    { "composition": "FX_EXAMPLE", "productId": "FX_EXAMPLE_1", "dat": "OTHER.dat", "setup": "seed-trade-example" },
    { "composition": "FX_EXAMPLE", "productId": "FX_EXAMPLE_1", "taxonomy": "Metals:Precious:Exotic", "dat": "FX_EXAMPLE_1_METALS.dat" }
  ],
  "cases": {
    "SEED-TRADE-035": { "dat": "FX_TRF_METALS.dat" },
    "SEED-EVENT-004": { "eventRequest": { "<field every copy sends>": "<value>" } }
  },
  "variants": {
    "stepin-full": { "setup": "seed-stepin-full" }
  },
  "eventSetup": "seed-event-trade",
  "events": {
    "termination": { "request": "seed-termination-request", "dat": "termination.dat" }
  },
  "amendment": { "request": "seed-amendment-request", "dat": "amendment.dat" }
}
```

- **`itradeableTypes`**: each composition the seed books, with its full Itradeable Type of the Excel (column E,
  `Cortex.FX.FXVanilla.Tradeable.FXAverageRateOption`), one to one: the one place where the two names meet. The
  sheet's composition column is the E2E's except `FX_PSCRIPT_FSB`, booked as `FX_FSB`. A row whose composition is not
  in it fails, and so does an Itradeable Type given to two compositions. The manifest and the report carry the
  Itradeable Type beside the composition, so UAT reads its own name.
- **Dat file**: always in `seed/dat/<C>/`, `<productId>.dat` by default, registered composition or not; a case's
  own `dat` is `seed/dat/<C>/<dat>`. The seed never books an E2E file of `data/dat`: the seed's files stay apart from
  the E2E cases', and each product ID of a composition has its own template. Do not register a seed-only composition in `ProductDatFiles`: it would join every
  product Outline of the E2E cases.
- **`trades`**: a pair whose dat file name (`dat`) or body (`setup`, default `seed-trade`) is not the default, or
  a pair with one taxonomy (`taxonomy`): an entry with the row's taxonomy wins over one without, so one pair books
  another dat file or body per taxonomy. A body is a setup of the seed's own (`SeedData.setup`),
  `seed/setup/<name>.json`, which may `extends` another of `seed/setup/`, never an E2E one (`data/setup/`): changing
  a seed body changes no E2E case, and an E2E body no booking. `seed-trade` is the seed's trade body: the
  counterparty, direction and premium, and by composition (`byProduct`) the portfolio and risk portfolio of one of
  its seed cases (placeholders here, the SIT ones on the company copy).
- **`cases`**: what one seed case books of its own that every copy shares, by case ID, over `trades`; a case with none
  has no entry. `request` is merged over the setup body (objects deeply, arrays and values replaced, `null` deletes a
  field). The catalog holds no SIT value: a case's portfolio (`basic.portfolio_BookingEntityTradePortfolioName`) and
  risk portfolio (`basic.riskPortfolio`) are in its own file (next item; an event case's are its body's), never here
  (`SeedDataTest`). No booking of the seed sends an entity (`basic.entity_GeneralLedgerBusinessUnitName`): neither the
  catalog nor the setup body has one (`SeedDataTest`). `dat` and `setup` replace the pair's. An event case (an event
  row's) books its trade with them too, and its `eventRequest` is merged the same way over its event's request (the E2E
  case's): the fields one event booking needs of its own. **Dat file**, always a file of `seed/dat/<C>/`, never
  `data/dat`, the first given of: the case's own (`dat` here), its event's (`events`), its body's (a seed setup's `dat`,
  by product: `eventSetup` below), the pair's (`trades`, else `<productId>.dat`, the new trade's). The catalog gives
  each event its file, named after it: `SEED-EVENT-004` (termination on FX_TRF) books `seed/dat/FX_TRF/termination.dat`,
  with no entry here; one case that needs another names it. Placeholders until exported from Cortex. `seed-dats` and the
  manifest show the file each case books. Every case listed must be a row of the features (`SeedDataTest`), and a value
  starting with `TODO` stops the catalog from loading. An event case needs no file of its own: it books its new trade
  with its body (its portfolios `seed-trade`'s, by composition: the SIT ones on the company copy) and its case ID as
  Comment, and its event with its event's request, the template. A file it has goes over
  them, any field, as it is given: its `request` over the body (its trade's times, portfolios, Comment), its
  `eventRequest` over the template (such as a backdated `effectiveFrom`, Times, below), and its `sampleTrade` into the
  Comment. The manifest and the report carry the portfolio and risk portfolio each booking sent.
- **A case's real values: `seed/cases/<case ID>.json`**, one file per case, git-ignored but an event or step-in case's
  (committed, its SIT values placeholders to replace on the company copy), never in the catalog: `{"sampleTrade": "<the
  old system's trade ID>", "request": {"basic": {..., "traderComments": "<case ID> (Sample Trade <trade ID>)"}},
  "eventRequest": {...}}`. The seed (`SeedData.catalog()`) merges its `request` and `eventRequest` over the catalog
  entry's, as the entry goes over the setup body (objects deeply, `null` deletes); its dat file and body stay in the
  catalog. The catalog keeps the structure, small and committed, and the company copy never changes it: a pull meets no
  local change, and one case is one file to read. **A booking needs its case's file, giving
  `request.basic.portfolio_BookingEntityTradePortfolioName` and `request.basic.riskPortfolio`** (the UI fills the risk
  portfolio from the portfolio; the API takes it as sent): without them nothing is sent and the manifest has the booking
  as `failed`, saying what is missing (`SeedData.requireOwnValues`); the setup body's portfolio is never booked. The
  comment is never checked: the booked trade's Comment is the file's `request.basic.traderComments` as it is, or, when
  the file gives none, the case ID and Sample Trade (`<case ID> (Sample Trade <trade ID>)`, the case ID alone with no
  `sampleTrade`: `SeedData.comment`), which names its seed case and the old trade it copies in SIT. The file's
  `request.basic.productId` (its Sample Trade's) is never booked: the booking sends its case's own over it
  (`SeedData.bookingRequest`). A hold case's file gives `request.basic.bookHold` `true`, sent as it is; the others give
  none. An event case (an event row's, whatever its ID) needs no file (above): one it has is merged as it is. The
  offline checks do not ask for the files, which the public copy has none of. The files are written on the company
  copy, from each case's Sample Trade. Each file must be `<case ID>.json` of a row of the features, and a value
  starting with `TODO` refuses its booking (`SeedDataTest`). A case file or setup `byProduct` that still sets
  `entity_GeneralLedgerBusinessUnitName` sends it: delete it there.
- **Times**: a booking sends the trade's times (`basic.effectiveDateTime`, `basic.executionDateTime`) as its setup body
  and its case's `request` give them, as any other field: none is added, derived from another or checked, and a case
  that gives none sends none. Every event's request has a
  top-level `effectiveFrom`, the time the event is effective from: the template's, unless an event case's own file
  gives it, as any field of its `eventRequest`, sent as it is given. Backdated with its trade's time:
  `{"request": {"basic": {"effectiveDateTime": "2026-08-01T09:00:00Z"}}, "eventRequest": {"effectiveFrom":
  "2026-08-03T10:49:38.000Z"}}` (the form the trade ticket sends).
- **`variants`**: another body for any pair, by name (StepIn Full, StepIn Partial), the `variant` column: the
  catalog's, `seed-stepin-full` and `seed-stepin-partial`, are `seed-trade` with the StepIn udf entries (the old
  counterparty and the novation date: placeholders here, the SIT ones on the company copy). A step-in
  case (`SEED-STEPIN-001`) is booked with it and its own entry in `cases`: its dat file (`"dat": "stepin-full.dat"`,
  as for an event case, without an event's), and the portfolio and risk portfolio of its own file.
- **`events`**: sent on a new live trade of the pair with the request of the event's `request`, a seed setup
  (`seed/setup/seed-<event>-request.json`, its `byProduct` for one composition), never an E2E case's: any composition of
  the catalog books it. The seed case's `eventRequest` goes over it, its shares of the notional (`[50%, 50%]`) sent as
  amounts of the live trade's notional as the E2E step sends them, and the checker approves the task when the event
  creates one. `setup` is the body of the new trade every case of the event books, in every composition (with the
  setup's `byProduct`): one place, over the pair's `trades` entry, a case's own `setup` winning; none books the pair's.
  `dat` is the dat file of each of its cases that names none, in its composition's folder (`termination.dat`). It is
  sent to `POST /trades/trigger-event`, its `tradeIds` replaced and, when its request gives
  `tradeLinkIdsBySourceTradeId` (the seed case's `eventRequest`, a placeholder: `{"PLACEHOLDER": "PLACEHOLDER"}`), that
  link decided by Stella (below): `{"<trade ID>": "<Stella trade ID>"}`, the trade's `ReferenceLeg`, on a back-to-back
  trade, none on a single-leg one. A request that gives none is sent without, and its trade's Stella read is only
  recorded. A `${tradeId}` of the body is the new trade's ID (`docs/test-data.md`), filled in before the body is shown
  and sent. An event without a `request`, with a `via`, or named `amendment`: the catalog refuses each. A request file
  that is missing stops the case before its trade is booked. Only `seed-allocation-full-request` and
  `seed-termination-request` are here, copied from the E2E cases' data of this copy, and `seed-amendment-request`, the
  booking UI's AMEND request the amendment cases' files give; the other events' are written on the company copy.
- **`amendment`**: the amendment, not a lifecycle event: its own entry, step (`books an amendment ...`) and Outline
  (`@seed-amendment`). It is booked as an event is (`request`, `setup`, `dat`, the case's `eventRequest`, `eventSetup`),
  but sent as the trade's update, `POST /trades/<id>/update`, its task read from `msg`: no `tradeIds`, no link, no
  shares of the notional.
- **`eventSetup`** (optional): the `setup` of every event, and the amendment, without its own, one place for all the
  events; an event's own `setup` wins over it, and a case's own over both. Trade and variant cases never book it. Its
  `byProduct` gives each composition its body, the row's composition choosing. The catalog's is `seed-event-trade`,
  which extends `seed-trade` and only names each composition's file (`docs/test-data.md`, "Setup data"):
  `"FX_TRF": { "extends": "seed-trade-fx-trf" }` (the TRF trade of `SEED-EVENT-001` to `010`), `FX_PSCRIPT_TRF` the
  TRF Generic one of `011` to `020`. A product's request is `seed/setup/seed-trade-<composition>.json`, the fields
  it sends over `seed-trade` and nothing else: no product ID (the row's is set), no portfolio (`seed-trade`'s
  `byProduct` gives each composition's), no real value. It may also name the dat file its trade is booked with,
  `"dat": "<file>.dat"` in `seed/dat/<C>/`: the dat of every event case of the product whose case and event name
  none. A new product's events are then one line in `seed-event-trade` and its file, with no entry in `cases`. An
  event case whose product ID needs another body than its composition's names its own `setup` (`cases`).
- **Back-to-back events**: the same events (and the amendment) on a back-to-back trade, beside the single-leg ones:
  their own cases (`SEED-EVENT-021` to `030`), rows (`@seed-btb-trf-event`, an `Examples` block of each Outline) and
  case files, each case naming `"setup": "seed-btb-event-trade"` in `cases`. That setup extends `seed-event-trade`
  and only names each composition's back-to-back fields, merged over its single trade's body:
  `"FX_TRF": { "extends": "seed-btb-trade-fx-trf" }`, a request only (no `extends`, no `byProduct`) giving
  `btbType`, `btbPortfolio` (the client's leg) and the risk legs' `portfolio_BookingEntityTradePortfolioName` and
  `riskPortfolio`, which win over `seed-trade`'s (placeholders here, the SIT ones on the company copy). The dat file
  is the single trade's. Their case files give `tradeLinkIdsBySourceTradeId` (a placeholder; `SEED-EVENT-024`'s
  only that), which asks for the link; the single-leg cases' give none. Whether a booking is back-to-back is Stella's
  answer (below), never the row's: a back-to-back row whose trade Stella books single-leg sends no link, and its
  manifest line shows no package. A composition's back-to-back events are its line in `seed-btb-event-trade`, its
  `seed-btb-trade-<composition>.json`, its rows and their `cases` entries, and their case files.

**A new product** is its Itradeable Type in `itradeableTypes` (when the composition is new), a row (next case ID,
composition, product ID, taxonomy) in `seed_new_trades.feature`, plus its dat file in
`seed/dat/<C>/` when the composition is not registered. **A new event** is an event in the catalog (its `request`,
`seed/setup/seed-<event>-request.json`, and its `dat`, `<event>.dat` in each composition's folder) and its rows (next
`SEED-EVENT` case ID, event, composition, product ID) in `seed_lifecycle_events.feature`.

## Run (company machine)

Every run books real trades on the environment of the properties file. `SeedTest` reads `sit.properties`;
`-Dgenie.properties` picks another. Before a run, `seed-payload` shows what a case's booking would send, offline:
the trade part (the `trade` part of the multipart request, as `SeedSteps` sends it: `SeedData.bookingRequest`, the
same code) and its dat file, written to `target/seed/payload/<case ID>.json` and, for one case, printed; `all`
writes every case's. A time the case gives none of is the command's now (a booking's is its own), and a case its
own file does not let book is written too, `NOT BOOKED as it is` with why. An event case's event is sent after its
trade, with the trade's IDs, and is not written; nor is a booking from the booking page, whose body the page
builds. During a run, each API booking shows its trade part, and an event case its event's body, pretty, just
before sending it (`[seed] <case ID>: ...`), so a failed request shows it too: in the step's output in the report
and in the log (a forked feature's console only with `mvn test -X`). After a run, the manifest holds both as sent
(`request`, `eventRequest`). Narrow the run when you can:

```shell
mvn -Ptest-data process-test-classes -DskipTests "-Dexec.args=seed-payload SEED-TRADE-024"
mvn -Ptest-data process-test-classes -DskipTests "-Dexec.args=seed-payload all"
mvn -B test -Dtest=SeedTest
mvn -B test -Dtest=SeedTest "-Dcucumber.options=--tags @seed-trade"
mvn -B test -Dtest=SeedTest "-Dcucumber.options=--tags @seed-event"
mvn -B test -Dtest=SeedTest "-Dcucumber.options=--tags @seed-amendment"
mvn -B test -Dtest=SeedTest "-Dcucumber.options=--tags @seed-btb-trf-event"
mvn -B test -Dtest=SeedTest "-Dcucumber.options=--name ^\[SEED-TRADE-024\].*$"
mvn -B test -Dtest=SeedTest "-Dcucumber.options=--name ^\[SEED-EVENT-004\].*$"
mvn -Ptest-data process-test-classes "-Dexec.args=seed-report"
mvn -Ptest-data process-test-classes "-Dexec.args=seed-report 20261120-153000"
mvn -Ptest-data process-test-classes "-Dexec.args=seed-report 20261120-153000,20261120-171200"
mvn -Ptest-data process-test-classes "-Dexec.args=seed-report 20261120-153000.."
mvn -Ptest-data process-test-classes "-Dexec.args=seed-report all"
mvn -Ptest-data process-test-classes -DskipTests "-Dexec.args=seed-report"
```

Pick the cases of a run with `--name` (one case, `^\[SEED-TRADE-001\].*$`, or several, `^\[SEED-TRADE-(001|007)\].*$`)
or `--tags`, not by editing the features. A row commented out (`# | SEED-TRADE-002 | ...`) is left out of the run and
still counts as the row of its `cases` entry. A trade or step-in case books only with its own file,
`seed/cases/<case ID>.json`, giving its portfolio and risk portfolio: one without fails before anything is
sent. An event case's file is optional.
`seed-report` reports what a run booked, however few cases it ran.
`-Ptest-data` runs the test data's unit tests before the tool; `-DskipTests` skips them when only the report is
wanted.

**Each run has its own manifest**, `manifest-<run ID>.jsonl`, the run ID its start time (`20261120-153000`), never
appended to an earlier run's. `SeedTest` starts the run in the JVM that forks the features and writes
`target/seed/current-run` (its process ID and the run ID); each forked JVM finds that its parent started the run and
writes to the same file. A seed step run without `SeedTest` (from the IDE) starts a run of its own.

`OREO_SEED_ENV=sit` (an environment variable, which reaches the forked JVMs) labels each line of the manifest with the
environment.

The steps check only that a booking happened: a trade ID and an approved task. Each trade goes to the manifest as soon
as it is submitted, before its approval: a line with `status` `submitted` and its trade and task IDs. The booking's
result follows as a line of its own, `booked`, or `failed` with its error and, once submitted, its trade ID. A failed
booking fails its scenario. A booking whose latest line is still `submitted` (the run was killed or timed out after the
submit) is reported failed, its trade ID kept: look the trade up, it may still be pending.

Once a trade is live, the seed waits for Stella to accept its booking: it reads
`GET /stella/request-messages/status?trackingId=BOOKING-<approved task ID>` (`TradeApiClient.waitForStellaAck`; an
amendment's or a cancellation's tracking ID starts `APPROVAL-` instead) until every message's `status` is `ACK`, each
read following the answer to the last (no pause), for 60 s at most; a read that fails meanwhile counts as not yet.
Then it reads once the trades Stella booked for it, `GET /stella/request-messages?tradeId=<trade ID>`
(`TradeApiClient.stellaTrades`): each identifier of Stella's acknowledgements, its Stella trade ID, leg
(`ReferenceLeg`, `BtbToRisk`, `RiskToBtb`) and back-to-back package. They go to the booking's line, `stellaTrades`,
to the scenario log and to the run's log. Neither fails a booking: when Stella does not accept it in time (the error
names the statuses read) or a read fails, the reason goes to `stellaError`. An event case's are its trade's, read
before the event is sent; a child trade's are not read. A triggered event whose request gives
`tradeLinkIdsBySourceTradeId` is sent as they say (`SeedData.withTradeLink`), replacing the request's: a back-to-back
trade (one with a package) links to its `ReferenceLeg`, a single-leg one (none with a package) sends no link. When
Stella named none of the trade's trades (no `ACK` in those 60 s, or a read failed), or no `ReferenceLeg` of a
back-to-back one, that event is not sent and the case fails with the reason. An event whose request gives no link never
asks: it is sent as it is, whatever Stella says.

To rerun only the failed ones, use `--name` with their scenario names
(`[SEED-TRADE-001]`, `[SEED-EVENT-004]`, `[SEED-STEPIN-001]`): the rerun is a run of
its own, and `seed-report` merges it with the first run, so nothing is booked twice:

```shell
mvn -B test -Dtest=SeedTest "-Dcucumber.options=--name ^\[(SEED-TRADE-001|SEED-EVENT-004)\].*$"
mvn -Ptest-data process-test-classes "-Dexec.args=seed-report 20261120-153000.."
```

`seed-report` reports the latest run; `seed-report <run ID>` another one; `seed-report <run ID>,<run ID>,...` those
runs merged; `seed-report <run ID>..` that run and every later one (a first run and its reruns); `seed-report all` every
run. Merged, the latest run's line of each booking wins (a rerun's result over the first run's failure), the page shows
each row's run, and the files are named after the runs (`seed-report-<run>+<run>`, `seed-report-<run>-on`). It keeps the latest line of each booking
(environment, case, composition, product ID, taxonomy, variant, event) and writes it twice: a CSV, one row per booking
(run, trade ID, then case, Itradeable Type, portfolio, risk portfolio, child trade IDs for allocation, Stella's trade
IDs, their legs and packages, each joined by commas, status, error, Stella's read error), and an HTML page beside it,
`seed-report-<runs>.html`, for UAT: counts, then the new trades and the lifecycle events (step-ins included), each a
table with the Itradeable Type to search, filter by status and sort (no status, taxonomy or variant column: a failed
row's case is red, its error under it), the Stella trade IDs by the trade ID, joined by commas with one copy button and
a `query` button that copies them as a query of Kibana's Discover (`Trade_Id : <ID> or Trade_Id : <ID>`) (each one's leg
and the package on hover; "not acknowledged yet" when Stella named none, "not read" when the read failed, its error on
hover), a copy button by each trade ID and child trade ID and by each field of the Excel (Itradeable Type in full,
composition, product ID, portfolio, risk portfolio, event), a button that copies, for the rows shown, the case, trade
ID, Stella trade IDs, their Kibana query and child trade IDs (tab-separated under a header: Excel takes them as
columns), and one that copies the Stella trade IDs of the rows shown as one Kibana query. Each row folds out
(▸, or "Show payloads" for the rows shown) what the booking sent, as the manifest keeps it: the dat file, the trade part
of the create request (its product ID set) and, for an event, the event's body (its trade ID and amounts set), each with
a copy button; a line of a run before the manifest kept them says so. The page opens offline. A manifest and a report
hold the SIT values sent: they stay on the company machine, never in a commit. The console prints the counts by kind and
by Itradeable Type and the failures.

## Booking from the booking page

`seed_new_trades_ui.feature` (`@playwright @seed-trade-ui`) books the trade cases of `seed_new_trades.feature`
(`@seed-trade`) from the booking page instead of the API: the page has fields the API booking leaves out and derives
others, so the trade is booked as a user would book it. Same case IDs, case files, dat files and manifest; each row:

```gherkin
Given seed case 'SEED-TRADE-024' books a live trade of composition 'FX_PSCRIPT_TRF' and product ID 'FX_PSCRIPT' with taxonomy 'ComplexExotic' via ui
```

1. `SeedSteps` reads the case as the API booking does (catalog entry and own file, a trade or step-in case refused
   without its portfolios) and stores every value of the file by its dot path (`basic.entity_CounterpartyLongName`,
   `basic.marketers[0].marketerId`, `basic.udf[0].key`), the product ID as `productId`, the dat file's classpath
   path as `seed.dat`. The setup body is not used: a field the case's file does not give stays as the page has it.
2. The maker signs in, opens New Trade and uploads the dat file. `page new trade fills in the stored trade basic`, `...
   the stored Advanced UDF fields` and `... the other stored Advanced UDF fields` have one line per field of the page,
   each `... if it is set`: nothing happens when the case has no value. A dropdown is typed into (a currency key by key)
   and its option of the same text clicked (Premium Pay / Receive too: the page's `Rec` / `Pay` for the file's `REC` /
   `PAY`; it and the premium's CCY only when the file has a premium amount, not 0); a date is set and a date-time
   (Effective Timestamp, Execution Date Time: text fields, `2026-08-01T09:00:00Z`) typed as the file has it; a Y / N
   field's radio is chosen by `true` / `false`; the first marketer goes into Coverage Marketer, whose option is the
   one containing the ID (`<name> <ID>`), and its % (the page has one); the Advanced UDF tags go into the input of
   their key, on the Advanced UDF card, open with the page. Counterparty FM ID, the entity, Booking Marketer, CI, XVA
   Suppression and the notional currency are the page's own: never filled in. Risk Portfolio is filled in from
   `portfolio_BookingEntityTradePortfolioName`: `riskPortfolio` has no field of its own. The fields of the
   back-to-back legs show once BTB Type is chosen, each type its own (the snippet's comment lists them): BTB Portfolio
   is filled in from `btbPortfolio`; Hub, Wash and Destination Portfolio and BTB Counterparty are not yet. The E2E
   trade creation flows go the same way, from their product's data: the dat file, the Trade Basic card, then CVA, FVA
   and Comment; a StepIn fills in the card's StepIn fields after them.
3. Book (the properties file's risk engine mode) and the confirmation; the answer of the create call is kept.
4. `SeedSteps` approves the trade as the checker through the API until it is Live, as the API booking does.

The manifest lines are the API booking's, with `channel` `ui` (`api` for the other features). Their `request` holds
the values the page was given, and `notFilled` the values no step took: the page's own fields above and any field a
case gains that the page snippet has no line for. A scenario that fails before the approval (sign-in, a field, Book)
still writes its `failed` line, with the trade and task IDs when Book answered. The report shows a "Booked via" column
when a trade came from the booking page.

**Run one of the two, never both.** Each books every trade case: a run with neither tag books each case twice. The
booking page's scenario names start with `UI` (`UI [SEED-TRADE-024] ...`), so a `--name ^\[SEED-...\]` filter of the
runs above never selects them:

```shell
mvn -B test -Dtest=SeedTest "-Dcucumber.options=--tags @seed-trade-ui"
mvn -B test -Dtest=SeedTest "-Dcucumber.options=--name ^UI \[SEED-TRADE-024\].*$"
```

The feature is `@wip` while the page's elements it fills have placeholder test IDs (`TODO ...` in
`elements/pages/new_trade_page.json`; an element still `TODO` is not found, so its step fails before anything is
booked). Fill them in,
check the open points below on one case, then remove `@wip`; from then on a run with no filter books the trade cases
twice, so name a tag.

## Dat files from Cortex

Each seed case books a dat file exported from Cortex from the case's Sample Trade (the Excel): TDS Browser, Trade ID,
Load (F9), double-click the trade's INSTRUMENT ("Trade <trade ID>_1"), Export > View ("Viewer - {value}"),
double-click its `{Object ITradeable}` ("View"), Export > Save As..., "Cortex object file (*.dat)".

1. `seed-dats` lists every seed case (commented-out rows too), its kind (`trade`, or `event` for an event or a
   step-in; the new trades first, then the events and step-ins together), the dat path it books and its state: `placeholder` or
   `missing` (to export), `ok` (real), `shared` (an earlier case, `sameAs`,
   books the same file).

   ```
   mvn -Ptest-data process-test-classes -DskipTests "-Dexec.args=seed-dats"
   ```

2. Export the Sample Trade of each case still to export, copy its file to the case's dat path (`datFile` in
   `seed-dats.csv`) and run `seed-dats` again: what is left is still `placeholder`. A real dat file is company
   data: it stays on the company copy and is never committed (`.dat` files in the repo are placeholders).

## Maintenance

- **Data goes stale.** Trades are dated `T+N` and other people change them in SIT. Rebook on a schedule (each sprint,
  after an SIT refresh), for example from a manual pipeline job with `OREO_SEED_ENV` and a `--tags` filter as
  parameters. Keep each run's CSV with the release it supported.
- **Never commit** manifests, reports, real trade IDs, entities or portfolios. Real values for SIT go into
  `seed/cases/<case ID>.json` (git-ignored; an event or step-in case's is committed with placeholders, which the company
  copy replaces and never commits; or a setup's `byProduct`) on the company copy only.
- **A failing seed is a signal.** A product that no longer books in SIT is worth raising, like a failing case.

## Open

- The Excel's events and the catalog: Withdrawal is `withdrawal` (Cancellation), Amendment is the catalog's
  `amendment` (its own step), StepInFull / StepInPartial are the variants `stepin-full`, `stepin-partial`.
  OptionEvent_knockout is left out for now: it needs market data that triggers the knock-out.
- To confirm: RemainingPartyFull / RemainingPartyPartial are NovationRemaining / PartialNovationRemaining, and the
  Excel's FX_PSCRIPT with payoff script TRFGeneric is the composition FX_PSCRIPT_TRF under product ID FX_PSCRIPT (the
  lifecycle rows book it so).
- The new-trade sheet: `SEED-TRADE-001` to `038` are its first 38 rows; rows 39 to 41 (FX_VOLOPTION, FX_AMER_OPT
  twice) wait for their composition and taxonomy. Each dat file in `seed/dat/<C>/` is a
  placeholder here: the real template is on the company copy, and so is each case's portfolio (its own file).
- `008` and `009` (FXBO + FX_BO_MULTIDIGI) book different dat files: `008` names `FX_BO_MULTIDIGI_Precious.dat`
  (the name it is exported under from Cortex) in its `cases` entry, `009` takes the pair's default
  `FX_BO_MULTIDIGI.dat`; both are placeholders here.
- `037` FX_TRF_DLYSTTL books `FX_TRF.dat` unless an entry names another dat.
- To confirm: three Itradeable Types are cut off at the cell's edge in the sheet and are written as seen:
  `...PayoffScript.Ctrl.CrossCurrency` (FX_PSCRIPT_CCK), `...Ctrl.FloatingStrikeB` (FX_FSB),
  `...Ctrl.VolBarrierDigi` (FX_PSCRIPT_VBD).
- The public copy has only some events' requests (allocation, early termination, the amendment). The other events,
  cancellation among them, resolve on the company copy.
- Booking from the booking page, to check on the page with one case: the Advanced UDF tags' keys (the page has an input
  of its own per tag; the step still finds a tag's input by its key, a `TODO`); how to pick Trade Date and Premium Date
  (set on their container, the date is not taken and nothing fails: the trade keeps the page's default, for Trade Date
  the next business day; each opens a calendar dialog, `create-trade-trade-date-calendar-dialog` and
  `create-trade-premium-date-calendar-dialog`, which offers the business days of the selected CCY only); whether BC
  Frequency is a plain input, as it looks; whether an option shows the value as the case gives it (a counterparty's may read `<code> -
  <name>`); the format the date fields take (the file's `yyyy-MM-dd` is set as it is); whether the page is ready for
  its fields as soon as the dat file is uploaded (it goes in first); and the risk engine mode `sit.properties` gives
  Book (a mock mode would book with a mocked risk call).
