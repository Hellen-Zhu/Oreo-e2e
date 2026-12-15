---
name: generating-seed-legacy-payloads
description: Use when a SIT seed case's request values, or an E2E product's trade-creation file, have to come from its Sample Trade in the old system - "generate the payload of trade X", "the E2E products' payloads from their sample trades", "turn the legacy responses into payloads", "what does the old trade give for riskPortfolio", "map the old system's fields to the booking", "the report for MO" - or when a mapping rule between the old system's trade and the OREO booking changes.
---

# Seed payloads from the old system

The procedure only. The rules, statuses and file formats live in `README.md`, "Values from the old system", and in
`RULES` of `legacy_trade_payload.py` (`--rules` prints them). Change a rule there, never here.

The responses, the trades file, the payloads and the seed Excel hold real trades and portfolios: they stay on the
company machine, in the `seed-response/` and `seed-payloads/` folders beside the scripts and the Excel, which
`.gitignore` keeps out of a commit. Never copy one into a test, a document or a commit; the fetch's URL and tokens go
in `legacy-fetch.local.properties` beside it (git-ignored), never into the script.

## 1. Inputs

- The trade IDs, or the trades file (`trades.txt`, `<case ID>,<trade ID>` per line; `E2E-<composition>,<trade ID>`
  for an E2E product), and the folder the fetch wrote (`seed-response/` beside the scripts by default; both scripts
  must be in one folder). Single trades the user names go in a trades file of their own, fetched with
  `--single` (the E2E products': `single.txt`, copied from `single.txt.example`).
- A trade with no `<case ID>_<trade ID>.json` (or `<trade ID>.json`) there is not fetched: give the user the fetch
  command (`README.md`, step 1) to run on the company machine, and stop for it.
- The seed Excel (`--portfolios`), whose sheet with an `Oreo port` column maps the old system's portfolios to
  OREO's when it writes a case file (the payload and the report keep the old system's); it stops without it.
  Never type its rows into a file from a photo: ask for the file.

## 2. Generate

New or changed Sample Trades first go through `--check` (`README.md`, "Values from the old system"): report its new
gaps by field, with their number of trades; a field missing from every trade points at the rule's source. Add an
entry to `legacy_known_gaps.json` only when the user or MO says the gap is expected, with their why.

```
python legacy_trade_payload.py --check --file <trades.txt>
python legacy_trade_payload.py --portfolios <the seed Excel> --file <trades.txt>
python legacy_trade_payload.py --portfolios <the seed Excel> <trade ID> SEED-TRADE-001=<trade ID>
python legacy_trade_payload.py --portfolios <the seed Excel> --file <hold.txt> --book-hold
```

`--book-hold` only for the hold cases the user names, in a trades file of their own: every case file the run writes
gets `basic.bookHold` `true`; a run without it removes an earlier one (`note`).

`--dir <folder>` only when the fetch wrote somewhere else (its `--out`); `--out <folder>` only for payloads
elsewhere than `seed-payloads/`.

Where the folder is not on this machine, give the command instead of running it.

## 3. Review `seed-payloads/report.csv`

Report in the user's language, per trade (per case, for a Sample Trade several cases share):

1. `error` rows: the trade is left out; say why and what to do (fetch again; for a package's own trade whose
   package's response has no other leg, ask the user which leg is the Sample Trade).
2. `invalid` rows and `missing` rows of a `rule` field: the case's file keeps its own value, else the setup body's
   is sent; a portfolio it lacks refuses the booking. A portfolio printed `invalid <case>` (not in the map, or two
   of them) is `null` in the case's file: the user adds its row to the Excel, or OREO's to the file, and reruns.
3. The `productId` row: the trade's `productId` and `tradeType` against the case's product ID and composition (the
   trades file's comment); a mismatch means the Excel's Sample Trade or the case is wrong. Stop and ask.
4. `warning` rows (printed too): a default was sent, but the old trade has a field or tag like it; show both and
   let the user match it.
5. `to confirm` rows, grouped by field, for MO; `open` rows with a value: the old value has no request field yet.

Never turn a `to confirm` or `open` row into a rule on a guess: a request field comes from a booking on the page
with DevTools open, a mapping from the user or MO.

## 4. A rule changes

1. Edit its row of `RULES` (one row per booking field, in the page's order); a decided rule's summary in
   `README.md` follows.
2. Test against fake responses in the scratchpad (made-up IDs, portfolios and names), a single trade and a
   back-to-back package of 3 legs at least, then compare the payload and `report.csv` with the rule.

## 5. Output

The payload files written, the counts by status, the rows that need MO and the case files written,
`seed-cases/<case ID>.json` beside the scripts (with `<case ID> (Sample Trade <trade ID>)` as `traderComments`):
copied into the oreo-e2e checkout's `src/test/resources/seed/cases/` (the run's last line names it; never into a
commit), the seed books with them as they are. For E2E products, the files `e2e-products/trade-creation/<c>.json`
beside the scripts (with `Sample Trade <trade ID>` as `traderComments`), to copy into the checkout's
`src/test/resources/data/setup/trade-creation/` (company copy only). Name the deals the script moved (`moved`,
`README.md`) and each date it kept (`warning`): the user gives it in the case's file in `seed-cases/`, which the
next run keeps.
