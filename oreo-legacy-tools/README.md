# oreo-legacy-tools

Tools for the SIT seed of oreo-e2e (its `docs/sit-seed.md`): they take each seed case's dat file and request values
from the case's Sample Trade, the trade of the seed Excel booked in the old system, and look up the trades Stella
booked for OREO trades. The same values make an E2E product's file, the one the E2E cases' `trade-create` extends
for a composition (step 2 below). They sit in the oreo-e2e
repository in this folder of their own, apart from the E2E suite and its documents: the suite books what they write
and knows nothing of them, and the folder works as well copied anywhere else. Python 3, standard library only (the
Cortex export also needs `pywinauto`).

| What | Where |
|---|---|
| Export dat files from Cortex by trade ID, or a folder's dat files as their instruments (Windows, pywinauto) | `cortex_dat_export.py` |
| Fetch the Sample Trades by trade ID from the old system's trade query, a back-to-back trade's package too (not a single trade's, `--single`) | `legacy_trade_fetch.py` → `seed-response/` |
| The fetched trades as the cases' request values, a payload per case, a report for MO and each case's own file or E2E product's file; its `RULES` map each request field to the old system's (offline) | `legacy_trade_payload.py` → `seed-payloads/` |
| The gaps its `--check` expects in the old system's trades, each with its why (committed) | `legacy_known_gaps.json` |
| The settings to fill in, with `<placeholders>` (committed; the first run copies each to its `.local.properties`) | `*.local.properties.example` |
| The E2E products' single Sample Trades to fill in, a line per composition with its `<trade ID>` (committed; copy it to `single.txt`) | `single.txt.example` |
| Print the trades Stella booked for OREO trades: Stella trade IDs, legs, package, a Kibana query | `stella_trades.py` → `stella-trades.csv` |

Everything they read or write but the scripts holds real trades, portfolios or the user's context: the trades file,
the query template, the credentials, the responses, the payloads, the report and the seed Excel. They stay on the
company machine and never go into a commit (`.gitignore` keeps them out wherever they are in this folder).

## Dat files from Cortex

Each seed case books a dat file exported from Cortex from the case's Sample Trade: TDS Browser, Trade ID, Load (F9),
double-click the trade's INSTRUMENT ("Trade <trade ID>_1"), Export > View ("Viewer - {value}"), double-click its
`{Object ITradeable}` ("View"), Export > Save As..., "Cortex object file (*.dat)". `cortex_dat_export.py` does those
clicks for the trade IDs it is given. oreo-e2e's `seed-dats` lists the cases whose dat file is still to export.

On the Windows machine where Cortex runs, with the TDS Browser open (`pip install pywinauto`), export by trade ID:

```
python cortex_dat_export.py --inspect
python cortex_dat_export.py <trade ID>
python cortex_dat_export.py <trade ID> <trade ID> ...
python cortex_dat_export.py --file <trade ID list>
```

A list file has one trade ID per line (or comma-separated, `#` starts a comment; the case ID of a line
`<case ID>,<trade ID>`, for the old system's values below, is skipped); the IDs are real: keep it beside the scripts
(`trades.txt`), which `.gitignore` keeps out of a commit. Each trade becomes `<trade ID>.dat` in `--out`
(`~/Downloads/seed-dats` by default, with `export-log.csv`). An exported file is reused unless `--force`. One
trade's failure does not stop the others.

The Cortex controls in `LOCATORS` (top of the script) were read from a screen recording: run `--inspect` once (it
writes each window's control tree to `<out>/inspect-<n>.txt`), with a trade's View window open, and adjust them to
the names it prints. A cell without a name is clicked at an offset: `--where` prints the mouse position in the
window under it for the `*_offset` locators. A failure names its step and locator.

A folder of whole trades' dat files (each opened in Cortex shows the trade's Viewer, "Viewer - <name>.dat") becomes
their instruments' dat files with `--dir`: for each `<name>.dat` of the folder, the script opens it as a double-click
does, double-clicks its `{Object ITradeable}` ("View", the same steps and `LOCATORS` as above from the Viewer on) and
saves it, Export > Save As..., as `<out>/<name>.dat`, the same name in another folder (`--out`; `<folder>/instrument`
by default, never the folder itself, whose files it would overwrite). No TDS Browser is needed:

```
python cortex_dat_export.py --dir <folder> --out <another folder>
```

Only the folder's own `.dat` files are opened, by name, not its subfolders'; a file already in `--out` is kept
unless `--force`, and the log is `<out>/export-log.csv` as above. The Viewer of a file is found by its title
(`file_viewer_window`), within 60 s (`WAIT["open"]`: the first file starts Cortex). Its column list is its own and
shorter than the TDS Viewer's (ACTION ... ID, INSTRUMENT, LAST_DATE, OUR_ACCOUNT), so its INSTRUMENT has its own
locator, `file_column_instrument`: point at its checkbox with `--where` while that list is open and put the offset
there (without one it is clicked by its text).

Copy each `<trade ID>.dat` to its case's dat path in oreo-e2e (`datFile` of its `seed-dats.csv`). A real dat file is
company data: it stays on the company copy and is never committed.

## Values from the old system

MO compares each seed booking with its Sample Trade. The dat file is the same (exported from Cortex, above); the
case's other values (portfolio, premium, flags, ...) come from that trade too, from the old system's trade query (the
one its blotter calls).

1. On the company machine, fetch the Sample Trades, with a list of trade IDs beside the scripts: the `trades.txt` of
   the dat export (one per line or several separated by commas, `#` starts a comment). A case ID first on a line
   (`<case ID>,<trade ID>`) names the seed case of the line's first trade, or the E2E product, `E2E-<composition>`
   (`E2E-FX_TRF,<trade ID>`: a composition alone would read as a trade ID), which step 2 needs; several cases may
   share a Sample Trade, a line each:

   ```
   python legacy_trade_fetch.py --template <tradesQuery.json> --file <trades.txt>
   python legacy_trade_fetch.py --template <tradesQuery.json> <trade ID> SEED-TRADE-001=<trade ID>
   python legacy_trade_fetch.py --template <tradesQuery.json> --single --file <single trades.txt>
   ```

   First fill `LEGACY_QUERY_URL`, `LEGACY_ACCESS_TOKEN` and `LEGACY_CSRF_TOKEN` in `legacy-fetch.local.properties`
   beside the script (`--config` names another file), a `<key>=<value>` line each: the URL of one query of the old
   system's blotter, its `accesstoken` and `x-csrf-token` headers. The first run copies the file from
   `legacy-fetch.local.properties.example` (committed), whose values are `<placeholders>` to replace. They are
   credentials and an environment address: the file is git-ignored and the script holds no value, so a new token is
   an edit of that file only and a pull never meets it. A key left empty, or still a placeholder, is read from the
   environment variable of its name (in PowerShell, `$env:LEGACY_ACCESS_TOKEN = "..."`); `--url` wins over the URL
   of both. The template is the JSON of the `tradesQuery` form field of one query of the blotter (DevTools, Network,
   Payload), beside the scripts too (`tradesQuery.json`, git-ignored): its `userContext` names the user.
   The script sets its `tradeId`, and its `userContext.authToken.jwt` to the access token; the headers `user` and
   `authtype` are its `authToken`'s `userId` and `authenticationType`. A trade with a `packageId` (a back-to-back
   leg's, or its own trade ID when it is the package's own trade) is queried again by `packageId` (set in the
   template in the place of `tradeId`): the case takes the values of the package's own trade, the portfolios of its
   legs. A file of an earlier run that lacks its package's response is fetched again.
   `<out>/<case ID>_<trade ID>.json` (`seed-response/` beside the script by default; `<trade ID>.json` for a trade
   with no case; a file per case of a trade several cases share), sorting by case, keeps the trade's response and
   its package's as returned, with the case and an `error` when a response has not the trade asked for (a dead
   trade's is empty). A file follows its case: a case given to another trade leaves its earlier trade's file (whose
   response stays in the file of another of its cases, else in `<trade ID>.json`), and a run renames a file of an
   earlier run (named by the trade only) without fetching it again. A file of a case no longer given stays: delete
   it by hand. The template's `includeTradeHistory` and `includeAutobooked` are `false`, as the blotter queries by
   default: with `true`, an amended trade or one with auto-booked trades comes back as several elements of its
   trade ID. Several elements of one trade ID must agree on the `packageId`, and the file's `note` names the fields
   that tell them apart. `fetch-log.csv` has a line per trade and case; `--show` prints each request and response
   (the tokens shortened) and writes them to `api-log.txt`. A trade is fetched once, whatever the number of its
   cases; one already fetched is reused unless `--force` or one of its files has an error (then every file of the
   trade is written again), a case given later gets its file without fetching the trade again, and one trade's
   failure does not stop the others. After the run, each back-to-back trade's package ID is written into the trades
   file after its trade ID (`SEED-TRADE-001,<trade ID>,<package ID>`, the comments aligned again): the dat export
   exports the package's dat too. The next fetch skips it: its response is in its trade's file already (a package
   ID given a case of its own is fetched as any trade).

   Single trades, in no back-to-back package, go in a trades file of their own, fetched with `--single`: no package
   is queried, whatever their `packageId`, and their files say `"single": true`, which step 2 reads as a trade in no
   package (its report notes a `packageId` other than the trade's own: a leg given as single by mistake). A trade's
   files are of one kind: given with the other kind, it is fetched again. `single.txt.example` (committed) lists the
   E2E products, `E2E-<composition>,<trade ID>` with OREO's product ID as comment: copy it to `single.txt` (every
   `.txt` here is git-ignored), give each its trade ID, and move a back-to-back one into `btb.txt`; a line still
   holding `<trade ID>` stops the run.

2. Turn the responses into the cases' request values, offline:

   ```
   python legacy_trade_payload.py --portfolios <the seed Excel> --file <trades.txt>
   python legacy_trade_payload.py --portfolios <the seed Excel> <trade ID> SEED-TRADE-001=<trade ID>
   python legacy_trade_payload.py --portfolios <the seed Excel> --file <hold.txt> --book-hold
   ```

   Keep it beside `legacy_trade_fetch.py`: it reads the trades file with it, and `<dir>` (`--dir`) is that script's
   `seed-response/` by default, where the fetch wrote. It reads a trade's file there by either name, the case's own
   first, and writes into `<out>` (`--out`, `seed-payloads/` beside the script by default) for each case, so each
   case of a shared Sample Trade gets its payload, rows and case file; a trade given with no case is each case's its
   fetched files name:
   - `<case ID>_<trade ID>.json`, named as its response, `{"basic": {...}}`: the fields the trade's case sets over
     the setup body, in the booking page's order, then `basic.udf`. It replaces the trade's payload of no case and
     the case's of another trade, never another case's;
   - `report.csv`, a row per trade, case and field: the value sent, the old system's value as read, where from, a
     status and a note. It goes to MO with the seed report;
   - for each trade with a case, its case file `<case ID>.json` in `seed-cases/` beside the scripts (git-ignored;
     `--cases` names another folder): the payload merged over the file's own `request` (objects merge, anything
     else replaces; the fields in the payload's order, so a new one sits beside its neighbours; a field set by hand
     and not in the payload stays, after them), with the trade's ID as `sampleTrade`, the old trade's `productId`
     and the `traderComments` the seed requires (below). With `--book-hold` every case file the run writes is a hold
     case's, `basic.bookHold` `true` (the user); without it none gives one, and an earlier run's goes (printed as a
     `note`): keep the hold cases in a trades file of their own (`hold.txt`) and run it with the flag. A field an
     earlier run wrote under its old name (`portfolioId`, `dealDate`, ...: `RENAMED`, before the API renamed them)
     goes under its new one, unless the new one is given. A step-in case's payload goes in without its `udf`, which
     would replace its variant's.
   - for each E2E product (`E2E-<composition>`), the file oreo-e2e's `trade-create` extends for the composition,
     `trade-creation/<composition>.json` (lower case, `_` as `-`: `fx-trf.json`) in `e2e-products/` beside the
     scripts (git-ignored; `--products` names another folder): the payload merged over the file's own `request`
     (before its first run, the oreo-e2e checkout's file, its `_comment` kept), its portfolios OREO's, with no
     `productId` (the E2E step sets it), its `traderComments` `Sample Trade <trade ID>` (below), its dates the old
     trade's as they are (the user).
     Copy them into the oreo-e2e checkout's `src/test/resources/data/setup/trade-creation/`, where they are
     committed: on the company's copy only, never with a real value on the public one.
     To book them, copy the case files into the oreo-e2e checkout's `src/test/resources/seed/cases/` (git-ignored
     there; the run's last line names it): oreo-e2e books with them as they are. A value set by hand goes into the
     file here, which the next run keeps, and is copied with it.

   `--from-cases <file>` writes the case files once from the `cases` of a catalog holding real values, a
   `cases.local.json` or an earlier `cases.json`, leaving out any value a committed catalog of the oreo-e2e
   checkout this folder is in (or of `--e2e <checkout>`) had (a placeholder; its git history), with OREO's portfolios
   (`--portfolios`), into `seed-cases/` too. A case the script writes no file for (not
   in the trades file) gets it by hand.

   A trade given as the package of another trade given (the package ID the fetch wrote into the trades file) is
   skipped: its payload is that trade's. The script does not check a trade's `productId` and `tradeType` against
   its case's product ID and Itradeable Type: the report's `productId` row shows both, compare them with the trades
   file's comments.

   New Sample Trades against the rules, before their payloads: `--check` puts the trades given (none: every trade
   fetched in `<dir>`) through the rules, writes only `<out>/check.csv` and prints the gaps by field with their
   number of trades: a rule's field `missing`, `invalid` or a `warning`, and a user-defined tag no rule or label
   reads (`tag:<name>`). A field missing from every trade is flagged: the rule's source may be wrong. The gaps the
   team expects are in `legacy_known_gaps.json` (`--known` names another file), each a `gap` and its `why`,
   narrowed by `status`, `case`, `tradeType` (the old trade's), `package` (true or false) or `legacy` (a marker such
   as `"0"`); the others are new, printed first with a few trades and an entry to copy, and the exit code is 1. The
   file is committed: field and tag names, statuses, case IDs and trade types, never a trade's ID or values. An entry
   is added for a gap the user or MO calls expected, never to silence one.

   ```
   python legacy_trade_payload.py --check
   python legacy_trade_payload.py --check --file <trades.txt>
   ```

### Rules

The rules are `RULES` in `legacy_trade_payload.py`, a row each, in the booking page's order; `--rules` prints them
as a table. The decided ones:

- A back-to-back trade is in a package of 3 legs. The package's own trade (its trade ID is the `packageId`) is the
  client's leg. Every value is that trade's, but the portfolios.
- `btbPortfolio` (BTB Portfolio) is the package trade's `portfolioId`, whatever its name (the user).
  `riskPortfolio`: the trade's `portfolioId` when it is in no package; for a package, the `portfolioId` of the other
  two legs that is not the package trade's (when they have two, the Sample Trade's, to confirm, and for the
  package's own trade as Sample Trade the one of the leg whose tag `ta_legType` is `riskLeg` (the user), open when
  no leg or legs of both portfolios have it; when they have none, missing). `portfolio_BookingEntityTradePortfolioName`
  (Portfolio) is the same, one portfolio for both as the Excel's rows give one (to confirm for a package). `btbType`
  is the package trade's `packageType`, `BTB3` as `BTB-3`.
- The payload and the report keep the old system's portfolios, which MO compares with the trade; the case's file gets
  OREO's, mapped when it is written. `--portfolios` (required, but by `--check` and `--rules`) is the seed Excel: its
  sheet with an `Oreo port` column, OREO's portfolio, the old system's in the column before (an `.xlsx`, or that sheet
  saved as CSV when its label encrypts the file). The rules above pick the old system's portfolio by the package trade;
  the map gives OREO's, matched without case or surrounding spaces. A portfolio the map does not give, or gives two of,
  is `null` in the case's file (printed `invalid`), whose booking oreo-e2e refuses until the map or the file gives it. A
  portfolio already OREO's (in the map's column) stays.
- `buySellIndicator` (Direction): the sign of the package trade's `quantity`, above 0 `Buy`, below 0 `Sell`.
- `ci` (CI) is `vmc` + `hardMargin` (AR + NR) as they are sent; with either not sent, it is not sent. The old trade's
  own `ci` is a check: when it is not the sum, the row is to confirm. A trade booked on the old page with typed
  values had tags `CI` = `VMC` + `HARD_MARGIN`, all positive; `hardMargin` is a tag only.
- `entity_Person_BookingMarketerPSID` is the first of the `marketers`' IDs: a booking sends both. A marketer's
  `revenueShare` is its share in the `MARKETERS` tag, a JSON list of `[<ID>, <share>]` (as a trade booked on the old
  page has it); a value in another form is reported and the marketer's `percent` sent. The old system's IDs are
  `ae_<digits>`, OREO's digits: they are sent as they are, to confirm.
- `creditValuationAdjustment` and `fundingValuationAdjustment` (CVA, FVA) are the trade's `cva` and `fva`. OREO
  takes no Contract or Accounting Typology (the user): the trade's `strategy` and `typology` and their tags are not
  read, and a case file loses an earlier run's `contractTypology` and `accountingTypology`.
- `effectiveDateTime` is the old trade's `dealDate` as it is, which is UTC (the user): a time with no zone gets its
  `Z`, epoch milliseconds become ISO. A trade with no deal date, or a date with no time of day, gets the booking's
  time.
- A case file books no trade dealt after 2026-09-01 (`LATEST_DEAL_DATE`, the user): its `tradeDate` becomes
  2026-08-30 (`MOVED_DEAL_DATE`, a Sunday), and so does the date of `effectiveDateTime` and of `executionDateTime`,
  their time of day and form kept. A `productCommon_PremiumPaymentDate` that was the deal date becomes 2026-08-30, one
  2 days after it (calendar days or weekdays) the second weekday after that, 2026-09-01; another is kept and printed
  as a warning, to give by hand, as is a time with no date the script can read. Each move is printed (`moved`). The
  payload and the report keep the old trade's dates, and so does an E2E product's file (the user).
- `productId` is the old trade's `productId` in the payload and in a case file (the user); the seed books the
  product ID of its case (the Outline's) over the file's. An E2E product's file takes none: its step sets it.
- `shellId` is never sent: a booking sends none. `logicalPackageId` (Logical Package ID) is the old trade's
  `STRUCT_ID` tag (the user, as the Excel); its `"0"` is no ID, not sent. OREO has no `structureId`.
- `entity_CounterpartyLongName` is `customerCode`; `entity_CounterpartySCIFMID` is `customerAccount`, to confirm.
- `traderComments` (Comment): the old trade's `comments` in the payload and the report; its case file sends the case
  ID and the Sample Trade's ID instead, `<case ID> (Sample Trade <trade ID>)` (the user), so the booked trade's
  Comment names its seed case and the old trade it copies. oreo-e2e sends a case file's `traderComments` as it is,
  never checked, and the same one (its `SeedData.comment`) when the file gives none. An E2E product's file sends
  `Sample Trade <trade ID>` alone (the user): every trade the E2E cases book names the Sample Trade its values come
  from.
- `breakClause` and `confirmationMethod` (Manual Confo) are booleans; `settlementMethod` and `confirmationMethod` are
  fields of `basic`, not UDFs. `xvaSuppression` is `false` and `notionalAmountCurrency` `""`, whatever the trade has;
  a field or tag of the trade named like `XVA` or `SUPPRESS` makes the `xvaSuppression` row a warning, to match by
  hand.
- SCB Entity is not read, and the seed sends none: a case file loses its `entity_GeneralLedgerBusinessUnitName`
  (`scbEntity` before; and an earlier run's `structureId`) when the script writes it.
- `productCommon_Premium` (Premium: Amount): the package trade's tag `ta_premiumAmount` (the user, not its field
  `premiumAmount`), as an absolute value. Its sign is `productCommon_PremiumPayerPartyReference`: below 0 `REC`,
  above 0 `PAY`; a premium of 0 has no side, and none is sent. `productCommon_PremiumCurrency` and
  `productCommon_PremiumPaymentDate` are the trade's own `premiumCurrency` and `premiumDate`.
- Advanced UDF: a tag whose name is a UDF label of the booking page, compared by letters and digits only
  (`TRANCHE_ID` is `TRANCHE ID`), goes into `basic.udf` as `{"key": <the tag's name>, "value", "type": "Date" |
  "Text"}`. Its key and type are to confirm. A user-defined tag with no such label is reported as open. A trade
  booked on the old page's User Defined Tags tab showed two labels written otherwise in its tags (`UDF_TAGS`):
  `WM_DECISION_ID` is the tag `DECISION_MAKER` (by elimination), INDEP AMTCCY is `IND_AMTCCY` (it and INDEP AMT are
  `iaCcy` and `ia`, not UDFs). An empty field makes no tag.

### Statuses

- `rule`: decided, sent.
- `to confirm`: sent, read from a label or a field name; to confirm with MO.
- `warning`: the default sent, but the old trade has a value like it (printed too): match it to the field?
- `missing`: the trade has no value; not written, so the case's file keeps its own, else the setup body's is sent (a
  portfolio missing from the file refuses the booking).
- `invalid`: the value cannot be converted; not sent, and the note says why.
- `open`: there is no request field or no source yet; not sent, the old value is shown for MO.
- `booking`: the booking's own value.
- `error`: the whole trade (not fetched, or a back-to-back package's own trade whose package's response has no other
  leg).

A booking from the page with DevTools open shows, in its request, the field of each page control. That settles the
rows whose field is to confirm or not known.

## Stella trades of OREO trades

The seed reads, once a trade is live, the trades Stella booked for it (oreo-e2e's `TradeApiClient.stellaTrades`) and
its report shows them. `stella_trades.py` makes the same read for any OREO trade IDs, the ones the seed did not book
(by hand, in the UI) or booked before it read Stella, and prints a line per trade, then Stella's trade IDs joined by
commas and as a query of Kibana's Discover (`Trade_Id : <ID> or Trade_Id : <ID>`):

```
python stella_trades.py TRD-0001 TRD-0002
python stella_trades.py --file stella-trades.txt
python stella_trades.py
```

```
TRD-0001  S1 (ReferenceLeg), S2 (BtbToRisk), S3 (RiskToBtb), package P1
TRD-0002  S4
TRD-0003  not acknowledged by Stella yet

Stella trade IDs (4): S1,S2,S3,S4
Kibana: Trade_Id : S1 or Trade_Id : S2 or Trade_Id : S3 or Trade_Id : S4
Wrote .../oreo-legacy-tools/stella-trades.csv
```

The same goes to `stella-trades.csv` beside the script (`--csv <file>` for another; git-ignored, rewritten by each
run, a row as soon as its trade is read), with the Stella columns of the seed report's CSV: `tradeId`, then
`stellaTradeIds`, `stellaLegs` and `stellaPackageIds`, joined by commas (a package once), and `stellaError` when the
read failed; then `kibanaQuery`, the trade's Stella trade IDs as the Kibana query. A trade Stella has not acknowledged
has none of them. An ID cell starting with a digit (`tradeId`, `stellaTradeIds`, `stellaPackageIds`) is written
`="<IDs>"`: Excel shows and copies it as it is, where it would read a bare one as a number in scientific notation
(`9.08E+09`, the digits past the 15th lost). Another program reading the CSV sees the `="..."`:

```
tradeId,stellaTradeIds,stellaLegs,stellaPackageIds,stellaError,kibanaQuery
TRD-0001,"S1,S2,S3","ReferenceLeg,BtbToRisk,RiskToBtb",P1,,Trade_Id : S1 or Trade_Id : S2 or Trade_Id : S3
TRD-0002,S4,,,,Trade_Id : S4
TRD-0003,,,,,
"=""2000001""","=""100001""",ReferenceLeg,,,Trade_Id : 100001
```

With no trade ID, it reads `stella-trades.txt` beside the script (OREO trade IDs, one per line or several separated
by commas or spaces, `#` starts a comment; git-ignored, apart from the old system's `trades.txt`).

First fill `STELLA_MESSAGES_URL` and `STELLA_USER_ID` in `stella-trades.local.properties` beside the script
(`--config` names another file), a `<key>=<value>` line each: the URL of OREO's `GET .../stella/request-messages`,
without `?tradeId=` (as Bruno calls it), and the PSID the requests are made as, their `X-User-Id` (the seed's is the
maker's). The first run copies the file from `stella-trades.local.properties.example` (committed), whose values are
`<placeholders>` to replace. It holds an environment address: the file is git-ignored and the script holds no value.
A key left empty, or still a placeholder, is read from the environment variable of its name (in PowerShell,
`$env:STELLA_USER_ID = "..."`); `--url` and `--user` win over both.

It sends `GET <STELLA_MESSAGES_URL>?tradeId=<trade ID>` with the headers the seed sends (`X-User-Id`, a new
`X-Request-Id`) and reads the answer as the seed does (oreo-e2e's `TradeApiClient.stellaTrades`): each identifier of
Stella's acknowledgements with a `trade_id`, once; one whose `success` is `false` is not a booking and goes to stderr.
A change of that reading in oreo-e2e is one here. A 429 is retried three times, after its `Retry-After` or 1, 2 and 4
seconds; it exits 1 when a trade's read failed.

## Open

- The mapping (`RULES`) is read from the field names of one response, the Excel and the labels of both booking
  pages: its rows to confirm are to confirm with MO. Open: the source of `entity_CounterpartySCIFMID`; the UDF keys
  and types (`DECISION_MAKER`, `INDEP_AMT` and `Initial_Spot_Price` are Numeric tags); the marketers' IDs (`ae_` or
  not); the source of `settlementMethod` (a booking sends `GROSS`; the tag `ta_physical`?) and of
  `confirmationMethod`; which of AR and NR is `vmc` (the trade booked on the old page proves only their sum). Most of
  its fields were typed `123`: matched by name only, a booking with a different value in each would prove them.
- The old system returns a trade's current version, an amended trade's latest, as Cortex exports its dat file: MO
  compares with that version.
- A leg given as the Sample Trade whose two other legs have two portfolios takes its own, to confirm; the
  `riskLeg` tag decides only for the package's own trade.

## Rules of this folder

- Never commit a server address, IP, account, token, company name, real trade ID, portfolio or any file the tools
  read or write but `legacy_known_gaps.json` and the `*.example` templates (`<placeholders>` only);
  tests and examples use made-up IDs.
- The procedure for an agent is the skill `generating-seed-legacy-payloads` (`.claude/skills/`); the rules live here
  and in `RULES`, never in the skill.
- `HANDOVER.md`, in Chinese for the team (the user's decision), walks a Sample Trade to a seed case or an E2E
  product's cases, from these tools to oreo-e2e's run: steps only, linking here for the rules. `HANDOVER.html` is the
  same as a page to send (a change to one changes the other). A command changed here changes there too.
- The E2E suite's documents (`docs/`, `CLAUDE.md`) do not describe these tools: their documents are this folder's.
