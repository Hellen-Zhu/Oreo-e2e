# SIT seed

The SIT seed books trades in bulk for UAT: a live trade per product and a trade per lifecycle event, with a summary
of the trade IDs. It is not a test suite. It lives in this project because it sends the same requests as the E2E cases:
the same API client (`TradeApiClient`), setup bodies (`data/setup/`), dat files and event requests (the E2E cases'
data). When the API changes, one fix serves both.

## What is where

| What | Where |
|---|---|
| Runner, never run by a plain `mvn test` (surefire excludes it) | `src/test/java/com/example/module/oreo/SeedTest.java` |
| Catalog: composition → Itradeable Type, what a pair needs beyond its IDs, variants, events | `src/test/resources/seed/catalog.json` (`SeedData`) |
| What a run books: one row per seed case (a new trade, or an event on a new trade) or variant | `src/test/resources/seed/features/*.feature` |
| The new trades booked from the booking page instead (the same cases) | `seed/features/seed_new_trades_ui.feature` |
| Steps | `glue/api/SeedSteps.java`; from the booking page, the flow `snippet/ui/flows/seed_trade.snippet` and `page new trade fills in the stored trade basic` (`new_trade_page.snippet`) |
| Manifest: one file per run, one line per trade submitted, then one per booking or failure, with what it sent (request, dat, event request) | `target/seed/manifest-<run ID>.jsonl` (generated, never committed) |
| Summary for UAT | `TestDataTool seed-report [<run ID>\|<run ID>,<run ID>\|<run ID>..\|all]` → `target/seed/seed-report-<runs>.csv` and `.html` |
| The page's template | `src/test/resources/tools/seed-report.html`: new trades and lifecycle events in two sections, each with its search, status filter and copy |
| Each seed case's dat file and whether it is still to export | `TestDataTool seed-dats` → `target/seed/seed-dats.csv`, new trades then events and step-ins |
| Export dat files from Cortex by trade ID (Windows, pywinauto) | `scripts/cortex_dat_export.py` |
| Fetch the Sample Trades by trade ID from the old system's trade query, a back-to-back trade's package too (Python, nothing to install) | `scripts/legacy_trade_fetch.py` |
| The fetched trades as the cases' request values, a payload per case, a report for MO and each case's own file; its `RULES` map each request field to the old system's (Python, offline) | `scripts/legacy_trade_payload.py` → `<dir>/payloads/` |
| The gaps its `--check` expects in the old system's trades, each with its why (committed) | `scripts/legacy_known_gaps.json` |

The seed features are outside `features/`: `OreoTest`, `check` and `sync-examples` do not see them.

## Bookings and catalog

A new trade is a **seed case** of the Excel's new-trade sheet: its case ID (`SEED-TRADE-001`, the scenario name), its
**composition** (the E2E's, mapped from the Itradeable Type in the catalog), **product ID** and **taxonomy**, the ISDA
taxonomy of column A after the asset class (`ComplexExotic`, `SimpleExotic:Digital`, `Metals:Precious:Exotic`). The
taxonomy labels the booking in the manifest and the report and can pick a catalog entry; it is never sent to the API.
An event row is a seed case too (`SEED-EVENT-001`): the event on a new live trade of a composition and product ID.
A step-in row is a seed case too (`SEED-STEPIN-001` full and `002` partial, FX_TRF), in the lifecycle events
feature: a variant's body with the case's own dat file and portfolio, reported among the events. Each row is one booking:

```gherkin
Given seed case 'SEED-TRADE-024' books a live trade of composition 'FX_PSCRIPT_TRF' and product ID 'FX_PSCRIPT' with taxonomy 'ComplexExotic' via api
Given seed case 'SEED-STEPIN-001' books a live 'stepin-full' trade of composition 'FX_TRF' and product ID 'FX_TRF' via api
Given seed case 'SEED-EVENT-004' books event 'termination' on a new live trade of composition 'FX_TRF' and product ID 'FX_TRF' via api
```

One composition can be booked under several product IDs, and one pair under several taxonomies, each its own row.
`SeedDataTest` fails when a case ID is not `SEED-<KIND>-<3 digits>` or is used twice, when two variant rows book the
same composition, product ID and variant (two seed cases may book one pair with their own `cases` entries), when a
row's dat file or setup is missing, when an event's composition is not registered, and when a case that is not an
event row has an `eventRequest`. Continue the numbering for a new row; never renumber, UAT knows the cases by their IDs.

The catalog maps each composition to its Itradeable Type, holds what a pair needs beyond its two IDs and what each
case sends of its own:

```json
{
  "itradeableTypes": {
    "FX_PSCRIPT_TRF": "Cortex.Finance.Tradeable.PayoffScript.Ctrl.TRFGeneric",
    "FX_TRF":         "Cortex.Finance.Tradeable.TRF"
  },
  "trades": [
    { "composition": "FX_EXAMPLE", "productId": "FX_EXAMPLE_1", "dat": "OTHER.dat", "setup": "trade-create-example" },
    { "composition": "FX_EXAMPLE", "productId": "FX_EXAMPLE_1", "taxonomy": "Metals:Precious:Exotic", "dat": "FX_EXAMPLE_1_METALS.dat" }
  ],
  "cases": {
    "SEED-TRADE-035": { "dat": "FX_TRF_METALS.dat" },
    "SEED-EVENT-004": { "dat": "termination.dat", "eventRequest": { "<field every copy sends>": "<value>" } }
  },
  "variants": {
    "stepin-full": { "setup": "trade-create-stepin-full" }
  },
  "events": {
    "termination": { "case": "TC-TRADE-EARLY-TERMINATION-<product_type>-API-001", "setup": "seed-event-trade" },
    "amendment": { "case": "TC-TRADE-AMENDMENT-<product_type>-API-001", "via": "update" }
  }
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
- **`trades`**: a pair whose dat file name (`dat`) or body (`setup`, default `trade-create`) is not the default, or
  a pair with one taxonomy (`taxonomy`): an entry with the row's taxonomy wins over one without, so one pair books
  another dat file or body per taxonomy. A body is a setup (`SeedData.setup`): the seed's own,
  `seed/setup/<name>.json`, else the E2E's, `data/setup/<name>.json`. A seed setup may `extends` an E2E one
  (`trade-create`), never has the name of one (an error), and the E2E cases never read it: a body only the seed
  books goes there, so that changing it changes no E2E case.
- **`cases`**: what one seed case books of its own that every copy shares, by case ID, over `trades`; a case with
  none has no entry. `request` is merged over the setup body (objects deeply, arrays and values replaced, `null`
  deletes a field). The catalog holds no SIT value: a case's portfolio (`basic.portfolioId`) and risk portfolio
  (`basic.riskPortfolio`) are in its own file (next item), never here (`SeedDataTest`). No booking of the seed sends
  an entity (`basic.scbEntity`): neither the catalog nor the setup body has one (`SeedDataTest`). `dat` and `setup`
  replace the pair's. An event case (`SEED-EVENT-...`) books its trade with them too, and its `eventRequest` is
  merged the same way over its event's request (the E2E case's): the fields one event booking needs of its own. Each
  event books its own dat file, named after the event: `SEED-EVENT-004` (termination on FX_TRF) books
  `seed/dat/FX_TRF/termination.dat`. Every event case names its file in its entry (`"dat": "termination.dat"`, a
  file of `seed/dat/<C>/`); one that names none is refused (`SeedData.forEvent`) rather than booked with the pair's
  new-trade file. Placeholders until exported from Cortex. Every case
  listed must be a row of the features (`SeedDataTest`), and a value starting with `TODO`
  stops the catalog from loading. An event case books its new trade with the portfolios of its own file, and its
  event sends its E2E case's request. The manifest and the report carry the portfolio and risk portfolio each booking
  sent.
- **A case's real values: `seed/cases/<case ID>.json`**, one file per case, git-ignored (the whole folder), never
  in the catalog: `{"sampleTrade": "<the old system's trade ID>", "request": {"basic": {..., "comment":
  "<case ID> (Sample Trade <trade ID>)"}}, "eventRequest": {...}}`. The seed
  (`SeedData.catalog()`) merges its `request` and `eventRequest` over the catalog entry's, as the entry goes over the
  setup body (objects deeply, `null` deletes); its dat file and body stay in the catalog. The catalog keeps the
  structure, small and committed, and the company copy never changes it: a pull meets no local change, and one case
  is one file to read. **A booking needs its case's file, giving `request.basic.portfolioId`,
  `request.basic.riskPortfolio` and `request.basic.comment`, its case ID and Sample Trade** (`<case ID> (Sample
  Trade <trade ID>)`, the case ID alone for a file with no `sampleTrade`: `SeedData.comment`; the UI fills the risk
  portfolio from the portfolio; the API takes it as sent; the comment is the booked trade's Comment, which names its
  seed case and the old trade it copies in SIT): without them nothing is sent and the manifest has the booking as
  `failed`, saying what is missing (`SeedData.requireOwnValues`); the setup body's portfolio is never booked. The
  offline checks do not ask for the files, which the public copy has none of; a file there must give its own case
  ID and Sample Trade as comment (`SeedDataTest`: a file copied from another case's, or written before the comment
  named the Sample Trade: run the script again). `legacy_trade_payload.py` writes these files (step 2 below), and its
  `--from-cases <file>` writes them once from the `cases` of a catalog holding real values, a `cases.local.json` or
  an earlier `cases.json`, leaving out any value a committed catalog had (a placeholder), with OREO's portfolios
  (`--portfolios`, step 2 below). A case the script writes
  no file for (not in the trades file) gets it by hand. Each file must be `<case ID>.json` of a row of the
  features, and a value starting with `TODO` refuses its booking (`SeedDataTest`). A case file or setup `byProduct`
  that still sets `scbEntity` sends it: delete it there.
- **Times**: every booking sends `basic.effectiveTimestamp` as the booking's time (`2026-11-20T11:42:59Z`) and
  `basic.mifidExeTime` as the same instant (`2026-11-20T11:42:59.000Z`), as the trade ticket does. A case's `request`
  that gives either keeps it (the script writes the old trade's deal date, moved when it is after 2026-09-01,
  below); `mifidExeTime` follows a given `effectiveTimestamp`.
- **`variants`**: another body for any pair, by name (StepIn Full, StepIn Partial), the `variant` column. A step-in
  case (`SEED-STEPIN-001`) is booked with it and its own entry in `cases`: its dat file (`"dat": "stepin-full.dat"`,
  a file of `seed/dat/<C>/`, required as for an event case), and the portfolio and risk portfolio of its own file.
- **`events`**: sent on a new live trade of the pair with the request of an E2E positive case (`case`, the Outline's
  ID), the seed case's `eventRequest` over it, its shares of the notional (`[50%, 50%]`) sent as amounts of the live
  trade's notional as the E2E step sends them, and the checker approves the task when the event creates one. `setup`
  is the body of the new trade every case of the event books, in every composition (with the setup's `byProduct`):
  one place, over the pair's `trades` entry, a case's own `setup` winning; none books the pair's. `via` is how it
  is sent: `trigger-event` (the default, `POST /trades/trigger-event`, its `tradeIds` replaced) or `update` (the
  amendment, `POST /trades/<id>/update`, its task read from `msg`). The pair's composition must be registered,
  because the case data is per composition.

**A new product** is its Itradeable Type in `itradeableTypes` (when the composition is new), a row (next case ID,
composition, product ID, taxonomy) in `seed_new_trades.feature`, plus its dat file in
`seed/dat/<C>/` when the composition is not registered. **A new event** is an event in the catalog and its rows
(next `SEED-EVENT` case ID, event, composition, product ID) in `seed_lifecycle_events.feature`; it needs a positive
E2E case first.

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
still counts as the row of its `cases` entry. A case books only with its own file, `seed/cases/<case ID>.json`,
giving its portfolio, risk portfolio and its case ID and Sample Trade as comment: one without fails before
anything is sent.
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
submit) is reported failed, its trade ID kept: look the trade up, it may still be pending. To rerun only the failed ones, use `--name` with their scenario names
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
(run, trade ID, then case, Itradeable Type, portfolio, risk portfolio, child trade IDs for allocation,
status, error), and an HTML page beside it, `seed-report-<runs>.html`, for UAT: counts, then the new trades and the
lifecycle events (step-ins included), each a table with the Itradeable Type to search, filter by status and sort, each
failure's error under its row, a copy button by each trade ID and child trade ID and by each field of the Excel (Itradeable Type in full,
composition, product ID, taxonomy, portfolio, risk portfolio, event), and a button that copies the case,
trade ID and child trade IDs of the rows shown. Each row folds out (▸, or "Show payloads" for the rows shown) what the
booking sent, as the manifest keeps it: the dat file, the trade part of the create request (its product ID set) and,
for an event, the event's body (its trade ID and amounts set), each with a copy button; a line of a run before the
manifest kept them says so. The page opens offline. A manifest and a report hold the SIT values sent: they stay on the
company machine, never in a commit. The console prints the counts by kind and by
Itradeable Type and the failures.

## Booking from the booking page

`seed_new_trades_ui.feature` (`@playwright @seed-trade-ui`) books the trade cases of `seed_new_trades.feature`
(`@seed-trade`) from the booking page instead of the API: the page has fields the API booking leaves out and derives
others, so the trade is booked as a user would book it. Same case IDs, case files, dat files and manifest; each row:

```gherkin
Given seed case 'SEED-TRADE-024' books a live trade of composition 'FX_PSCRIPT_TRF' and product ID 'FX_PSCRIPT' with taxonomy 'ComplexExotic' via ui
```

1. `SeedSteps` reads the case as the API booking does (catalog entry and own file, refused without its portfolios) and
   stores every value of the file by its dot path (`basic.counterpartyName`, `basic.marketers[0].marketerId`,
   `basic.udf[0].key`), the product ID as `productId`, the dat file's classpath path as `seed.dat`. The setup body is
   not used: a field the case's file does not give stays as the page has it.
2. The maker signs in and opens New Trade. `page new trade fills in the stored trade basic` has one line per field of
   the page, in its order, each `... if it is set`: nothing happens when the case has no value. A combobox is typed
   into and its option of the same text clicked; a date or date-time is set as the file has it; a switch is turned on
   or off by `true` / `false`; Premium Pay / Receive clicks the radio of the value; each marketer is a row (add,
   marketer, type, share); the Advanced UDF tags go on their tab, each into the input of its key. Counterparty FM ID,
   CI, Marketer, XVA Suppression and the notional currency are the page's own: never filled in.
3. The dat file is uploaded, then Book (the properties file's risk engine mode) and the confirmation; the answer of
   the create call is kept.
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
`elements/pages/new_trade_page.json`; an element still `TODO` fails its step before anything is booked). Fill them in,
check the open points below on one case, then remove `@wip`; from then on a run with no filter books the trade cases
twice, so name a tag.

## Dat files from Cortex

Each seed case books a dat file exported from Cortex from the case's Sample Trade (the Excel): TDS Browser, Trade ID,
Load (F9), double-click the trade's INSTRUMENT ("Trade <trade ID>_1"), Export > View ("Viewer - {value}"),
double-click its `{Object ITradeable}` ("View"), Export > Save As..., "Cortex object file (*.dat)".
`scripts/cortex_dat_export.py` does those clicks for the trade IDs it is given.

1. `seed-dats` lists every seed case (commented-out rows too), its kind (`trade`, or `event` for an event or a
   step-in; the new trades first, then the events and step-ins together), the dat path it books and its state: `placeholder` or
   `missing` (to export), `ok` (real), `shared` (an earlier case, `sameAs`,
   books the same file).

   ```
   mvn -Ptest-data process-test-classes -DskipTests "-Dexec.args=seed-dats"
   ```

2. On the Windows machine where Cortex runs, with the TDS Browser open (`pip install pywinauto`), export by trade ID:

   ```
   python scripts/cortex_dat_export.py --inspect
   python scripts/cortex_dat_export.py <trade ID>
   python scripts/cortex_dat_export.py <trade ID> <trade ID> ...
   python scripts/cortex_dat_export.py --file <trade ID list>
   ```

   A list file has one trade ID per line (or comma-separated, `#` starts a comment; the case ID of a line
   `<case ID>,<trade ID>`, for the old system's values below, is skipped); the IDs are real: keep it beside the
   scripts (`scripts/trades.txt`), which `.gitignore` keeps out of a commit wherever it is. Each trade becomes
   `<trade ID>.dat` in `--out` (`~/Downloads/seed-dats` by default, outside the project, with `export-log.csv`). An exported file is reused unless `--force`. One trade's failure does not stop the others.

   The Cortex controls in `LOCATORS` (top of the script) were read from a screen recording: run `--inspect` once (it writes each window's control tree to `<out>/inspect-<n>.txt`),
   with a trade's View window open, and adjust them to the names it prints. A cell without a name is clicked at an
   offset: `--where` prints the mouse position in the window under it for the `*_offset` locators. A failure names its step and locator.

3. Copy each `<trade ID>.dat` to its case's dat path (`datFile` in `seed-dats.csv`) and run `seed-dats` again: what
   is left is still `placeholder`. A real dat file is company data: it stays on the company copy and is never
   committed (`.dat` files in the repo are placeholders).

## Values from the old system

MO compares each seed booking with its Sample Trade, the trade of the Excel booked in the old system. The dat file is
the same (exported from Cortex, above); the case's other values (portfolio, premium, flags, ...) come from that trade
too, from the old system's trade query (the one its blotter calls).

1. On the company machine, fetch the Sample Trades, with a list of trade IDs beside the scripts: the
   `trades.txt` of the dat export (one per line or several separated by commas, `#` starts a comment). A case ID
   first on a line (`<case ID>,<trade ID>`) names the seed case of the line's first trade, which step 2 needs; several
   cases may share a Sample Trade, a line each:

   ```
   python legacy_trade_fetch.py --template <tradesQuery.json> --file <trades.txt>
   python legacy_trade_fetch.py --template <tradesQuery.json> <trade ID> SEED-TRADE-001=<trade ID>
   ```

   First fill `LEGACY_QUERY_URL`, `LEGACY_ACCESS_TOKEN` and `LEGACY_CSRF_TOKEN` in `legacy-fetch.local.properties`
   beside the script (`--config` names another file), a `<key>=<value>` line each: the URL of one query of the old
   system's blotter, its `accesstoken` and `x-csrf-token` headers. The first run writes the file with them empty.
   They are credentials and an environment address: the file is git-ignored (`*.local.properties`) and the script
   holds no value, so a new token is an edit of that file only and a pull never meets it. A key left empty is read
   from the environment variable of its name (in PowerShell, `$env:LEGACY_ACCESS_TOKEN = "..."`); `--url` wins over
   the URL of both. The template is the JSON of the `tradesQuery`
   form field of one query of the blotter (DevTools, Network, Payload), beside the scripts too
   (`scripts/tradesQuery.json`, git-ignored): its `userContext` names the user.
   The script sets its `tradeId`, and its `userContext.authToken.jwt` to the access token; the headers `user` and
   `authtype` are its `authToken`'s `userId` and `authenticationType`. A trade with a `packageId` (a back-to-back
   leg's, or its own trade ID when it is the package's own trade) is queried again by `packageId` (set in the
   template in the place of `tradeId`): the case takes the values of the package's own trade, the portfolios of its
   legs. A file of an earlier run that lacks its package's response is fetched again.
   `<out>/<case ID>_<trade ID>.json` (`seed-response/` beside the script by default; `<trade ID>.json` for a trade
   with no case; a file per case of a trade several cases share), sorting by case, keeps the trade's response and
   its package's as returned, with the case and an `error` when a response has not the trade asked for (a dead
   trade's is empty). A file follows its case: a case given to another trade leaves
   its earlier trade's file (whose response stays in the file of another of its cases, else in `<trade ID>.json`),
   and a run renames a file of an earlier run (named by the trade only) without fetching it again. A file of a case
   no longer given stays: delete it by hand. The template's `includeTradeHistory` and `includeAutobooked` are
   `false`, as the blotter queries by default: with `true`, an amended trade or one with auto-booked trades comes
   back as several elements of its trade ID. Several elements of one trade ID must agree on the `packageId`, and the
   file's `note` names the fields that tell them apart. `fetch-log.csv` has a line per trade and case; `--show`
   prints each request and response (the tokens shortened) and writes them to `api-log.txt`. A trade is fetched
   once, whatever the number of its cases; one already fetched is reused unless `--force` or one of its files has an
   error (then every file of the trade is written again), a case given later gets its file without fetching the
   trade again, and one trade's failure does not stop the others. After the run, each back-to-back trade's package
   ID is written into the trades file after its trade ID (`SEED-TRADE-001,<trade ID>,<package ID>`, the comments
   aligned again): the dat export exports the package's dat too. The next fetch skips it: its response is in its
   trade's file already (a package ID given a case of its own is fetched as any trade).
   `.gitignore` keeps every `seed-response/` and `seed-payloads/` folder, `trades.txt` and `tradesQuery.json` out of a
   commit wherever they are in the project.

2. Turn the responses into the cases' request values, offline (Python, nothing to install):

   ```
   python legacy_trade_payload.py --portfolios <the seed Excel> --file <trades.txt>
   python legacy_trade_payload.py --portfolios <the seed Excel> <trade ID> SEED-TRADE-001=<trade ID>
   ```

   Keep it beside `legacy_trade_fetch.py`, the project's or a copy: it reads the trades file with it, and `<dir>`
   (`--dir`) is that script's `seed-response/` by default, where the fetch wrote. It reads a trade's file there by
   either name, the case's own first, and writes into `<out>` (`--out`, `seed-payloads/` beside the script by
   default) for each case, so each case of a shared Sample Trade gets its payload, rows and case file; a trade
   given with no case is each case's its fetched files name:
   - `<case ID>_<trade ID>.json`, named as its response, `{"basic": {...}}`: the fields the trade's case sets over
     the setup body, in the booking page's order, then `basic.udf`. It replaces the trade's payload of no case and
     the case's of another trade, never another case's;
   - `report.csv`, a row per trade, case and field: the value sent, the old system's value as read, where from, a
     status and a note. It goes to MO with the seed report;
   - for each trade with a case, its case file `seed/cases/<case ID>.json` (`--cases` names another folder):
     the payload merged over the file's own `request` (objects merge, anything else replaces; the fields in the
     payload's order, so a new one sits beside its neighbours; a field set by hand and not in the payload stays,
     after them), with the trade's ID as `sampleTrade`. Book with it as it is: nothing to copy
     into the catalog. A step-in case's payload goes in without its `udf`, which would replace its variant's. A copy
     of the script outside the project writes none: copy each payload's `basic` into its case's file by hand.

   A trade given as the package of another trade given (the package ID the fetch wrote into the trades file) is
   skipped: its payload is that trade's. The script does not check a trade's `productId` and `tradeType` against
   its case's product ID and Itradeable Type: the report's `productId` row shows both, compare them with the trades
   file's comments.

   New Sample Trades against the rules, before their payloads: `--check` puts the trades given (none: every trade
   fetched in `<dir>`) through the rules, writes only `<out>/check.csv` and prints the gaps by field with their
   number of trades: a rule's field `missing`, `invalid` or a `warning`, and a user-defined tag no rule or label
   reads (`tag:<name>`). A field missing from every trade is flagged: the rule's source may be wrong. The gaps the
   team expects are in `scripts/legacy_known_gaps.json` (`--known` names another file), each a `gap` and its `why`,
   narrowed by `status`, `case`, `tradeType` (the old trade's), `package` (true or false) or `legacy` (a marker such
   as `"0"`); the others are new, printed first with a few trades and an entry to copy, and the exit code is 1. The
   file is committed: field and tag names, statuses, case IDs and trade types, never a trade's ID or values. An entry
   is added for a gap the user or MO calls expected, never to silence one.

   ```
   python legacy_trade_payload.py --check
   python legacy_trade_payload.py --check --file <trades.txt>
   ```

   The rules are `RULES` in the script, a row each, in the booking page's order; `--rules` prints them as a table.
   The decided ones:
   - A back-to-back trade is in a package of 3 legs. The package's own trade (its trade ID is the `packageId`) is
     the client's leg. Every value is that trade's, but the portfolios.
   - `btbPortfolio` (BTB Portfolio) is the package trade's `portfolioId`, whatever its name (the user).
     `riskPortfolio`: the trade's `portfolioId` when it is in no package; for a package, the `portfolioId` of the
     other two legs that is not the package trade's (when they have two, the Sample Trade's, to confirm, and for
     the package's own trade as Sample Trade the one of the leg whose tag `ta_legType` is `riskLeg` (the user), open
     when no leg or legs of both portfolios have it; when they have none, missing). `portfolioId` is the same, one
     portfolio for both as the Excel's rows give one (to confirm for a package). `btbType` is the package trade's
     `packageType`, `BTB3` as `BTB-3`.
   - The payload and the report keep the old system's portfolios, which MO compares with the trade; the case's file
     gets OREO's, mapped when it is written. `--portfolios` (required to write a case file) is the seed Excel: its
     sheet with an `Oreo port` column, OREO's portfolio, the old system's in the column before (an `.xlsx`, or that
     sheet saved as CSV when its label encrypts the file). The rules above pick the old system's portfolio by the
     package trade; the map gives OREO's, matched without case or surrounding spaces. A portfolio the map does not
     give, or gives two of, is `null` in the case's file (printed `invalid`), whose booking is refused until the map
     or the file gives it. A portfolio already OREO's (in the map's column) stays.
   - `direction`: the sign of the package trade's `quantity`, above 0 `Buy`, below 0 `Sell`.
   - `ci` (CI) is `vmc` + `hardMargin` (AR + NR) as they are sent; with either not sent, it is not sent. The old
     trade's own `ci` is a check: when it is not the sum, the row is to confirm. A trade booked on the old page with
     typed values had tags `CI` = `VMC` + `HARD_MARGIN`, all positive; `hardMargin` is a tag only.
   - `marketer` is the first of the `marketers`' IDs: a booking sends both. A marketer's `revenueShare` is its share
     in the `MARKETERS` tag, a JSON list of `[<ID>, <share>]` (as a trade booked on the old page has it); a value in
     another form is reported and the marketer's `percent` sent. The old system's IDs are `ae_<digits>`, OREO's
     digits: they are sent as they are, to confirm.
   - `cva` and `fva` are the trade's `cva` and `fva`. OREO takes no Contract or Accounting Typology (the user): the
     trade's `strategy` and `typology` and their tags are not read, and a case file loses an earlier run's
     `contractTypology` and `accountingTypology`.
   - `effectiveTimestamp` is the old trade's `dealDate` as it is, which is UTC (the user): a time with no zone gets
     its `Z`, epoch milliseconds become ISO. A trade with no deal date, or a date with no time of day, gets the
     booking's time.
   - A case file books no trade dealt after 2026-09-01 (`LATEST_DEAL_DATE`, the user): its `dealDate` becomes
     2026-08-30 (`MOVED_DEAL_DATE`, a Sunday), and so does the date of `effectiveTimestamp` and of `mifidExeTime`,
     their time of day and form kept. A `premiumDate` that was the deal date becomes 2026-08-30, one 2 days after it
     (calendar days or weekdays) the second weekday after that, 2026-09-01; another is kept and printed as a warning, to give by hand, as is a time with no
     date the script can read. Each move is printed (`moved`). The payload and the report keep the old trade's
     dates.
   - `productId` is the old trade's `productId` in the payload (the user). A case file takes none: the seed books the
     product ID of its case (the Outline's), whatever a file gives.
   - `shellId` is never sent: a booking sends none. `logicalPackageId` (Logical Package ID) is the old trade's
     `STRUCT_ID` tag (the user, as the Excel); its `"0"` is no ID, not sent. OREO has no `structureId`.
   - `counterpartyName` is `customerCode`; `counterpartyFmId` is `customerAccount`, to confirm.
   - `comment`: the old trade's `comments` in the payload and the report; its case file sends the case ID and the
     Sample Trade's ID instead, `<case ID> (Sample Trade <trade ID>)` (the user), so the booked trade's Comment names
     its seed case and the old trade it copies.
   - `breakClause` and `manualConfo` are booleans; `settlementMethod` and `manualConfo` are fields of `basic`, not
     UDFs. `xvaSuppression` is `false` and `notionalCurrency` `""`, whatever the trade has; a field or tag of the
     trade named like `XVA` or `SUPPRESS` makes the `xvaSuppression` row a warning, to match by hand.
   - SCB Entity is not read, and the seed sends none: a case file loses its `scbEntity` (and an earlier run's
     `structureId`) when the script writes it.
   - `premiumAmount`: the package trade's tag `ta_premiumAmount` (the user, not its field `premiumAmount`), as an
     absolute value. Its sign is `premiumDirection`: below 0 `REC`, above 0 `PAY`; a premium of 0 has no side, and
     none is sent. `premiumCurrency` and `premiumDate` are the trade's own fields.
   - Advanced UDF: a tag whose name is a UDF label of the booking page, compared by letters and digits only
     (`TRANCHE_ID` is `TRANCHE ID`), goes into `basic.udf` as `{"key": <the tag's name>, "value", "type": "Date" |
     "Text"}`. Its key and type are to confirm. A user-defined tag with no such label is reported as open. A trade
     booked on the old page's User Defined Tags tab showed two labels written otherwise in its tags (`UDF_TAGS`):
     `WM_DECISION_ID` is the tag `DECISION_MAKER` (by elimination), INDEP AMTCCY is `IND_AMTCCY` (it and INDEP AMT
     are `iaCcy` and `ia`, not UDFs). An empty field makes no tag.

   Statuses:
   - `rule`: decided, sent.
   - `to confirm`: sent, read from a label or a field name; to confirm with MO.
   - `warning`: the default sent, but the old trade has a value like it (printed too): match it to the field?
   - `missing`: the trade has no value; not written, so the case's file keeps its own, else the setup body's is
     sent (a portfolio missing from the file refuses the booking).
   - `invalid`: the value cannot be converted; not sent, and the note says why.
   - `open`: there is no request field or no source yet; not sent, the old value is shown for MO.
   - `booking`: the booking's own value.
   - `error`: the whole trade (not fetched, or a back-to-back package's own trade whose package's response has no
     other leg).

The responses, the list of trade IDs, the template, the payloads and the seed Excel hold real trades, portfolios and
the user's context: they stay on the company machine, never in a commit (`.gitignore` keeps out every `.xlsx` and
the CSV files beside the scripts).

A booking from the page with DevTools open shows, in its request, the field of each page control. That settles the
rows whose field is to confirm or not known.

## Maintenance

- **Data goes stale.** Trades are dated `T+N` and other people change them in SIT. Rebook on a schedule (each sprint,
  after an SIT refresh), for example from a manual pipeline job with `OREO_SEED_ENV` and a `--tags` filter as
  parameters. Keep each run's CSV with the release it supported.
- **Never commit** manifests, reports, real trade IDs, entities or portfolios. Real values for SIT go into
  `seed/cases/<case ID>.json` (git-ignored; or a setup's `byProduct`) on the company copy only.
- **A failing seed is a signal.** A product that no longer books in SIT is worth raising, like a failing case.

## Open

- The mapping to the old system (`RULES` of `legacy_trade_payload.py`) is read from the field names of one response, the
  Excel and the labels of both booking pages: its rows to confirm are to confirm with MO. Open: the source of
  `counterpartyFmId`; the UDF keys and types (`DECISION_MAKER`, `INDEP_AMT` and `Initial_Spot_Price` are Numeric tags);
  the marketers' IDs (`ae_` or not); the source of `settlementMethod` (a booking sends `GROSS`; the tag `ta_physical`?)
  and of `manualConfo`; which of AR and NR is `vmc` (the trade booked on the old page proves only their sum). Most of
  its fields were typed `123`: matched by name only, a booking with a different value in each would prove them.
- The old system returns a trade's current version, an amended trade's latest, as Cortex exports its dat file: MO
  compares with that version.
- The Excel's events and the catalog: Withdrawal is `withdrawal` (Cancellation), Amendment is `amendment` (`via:
  update`), StepInFull / StepInPartial are the variants `stepin-full`, `stepin-partial`. OptionEvent_knockout is left
  out for now: it needs market data that triggers the knock-out.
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
- The public copy has only some events' case data (allocation, early termination). The other events, amendment and
  cancellation among them, resolve on the company copy.
- Booking from the booking page, to check on the page with one case: each element's test ID (35 `TODO`s); which
  fields are comboboxes, plain inputs or switches; whether a combobox's option shows the value as the case gives it
  (a counterparty's or marketer's option may read `<code> - <name>`); the format the date and date-time fields take
  (the file's `yyyy-MM-dd` and ISO instants are set as they are); whether the page starts with an empty marketer row
  (the steps add one per marketer); the Advanced UDF inputs' test IDs by key; whether a risk portfolio filled in
  overrides the one the page derives from the portfolio; whether a value filled in before the dat upload survives it
  (the case's fields go in first, as in the E2E flow); and the risk engine mode `sit.properties` gives Book (a mock
  mode would book with a mocked risk call).
