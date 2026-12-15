"""The seed cases' request values from the old system's trades (README.md, "Values from the old system").

legacy_trade_fetch.py writes a file per case, <dir>/<case ID>_<trade ID>.json (<trade ID>.json with no case;
seed-response/ beside the scripts): the old system's response for the trade and, for a back-to-back trade, for its
package. This script turns each trade given into the fields a case's request sets over the setup body, offline, into
<out> (seed-payloads/ beside the scripts) and into each case's own file:

  <out>/<case ID>_<trade ID>.json  (named as its response) {"basic": {...}}: the request fields read from the
                         trade, in the booking page's order, then basic.udf (the Advanced UDF tags matched by
                         their label)
  <out>/report.csv       a row per trade and field: the value sent, the old system's value as read, where it is read
                         from and a status (below); a row with no field is a trade left out
  <cases>/<case ID>.json  {"sampleTrade": <trade ID>, "request": {...}}: the case's real SIT values (seed-cases/
                         beside the scripts, git-ignored; --cases), which oreo-e2e's seed merges over its catalog
                         entry once copied into its src/test/resources/seed/cases/ (git-ignored there):
                         the payload merged over the file's own request (objects merge, anything else replaces), a
                         step-in case's without udf (it would replace its variant's), its portfolios OREO's
                         (below), its productId the old trade's (the seed sends its case's own over it), its
                         traderComments the case ID and the Sample Trade's ID (comment(): the booking's Comment
                         names its seed case and Sample Trade), with --book-hold basic.bookHold true (a hold case;
                         without it none), an earlier run's field under its old name under its new one (RENAMED) and
                         a deal after 2026-09-01 moved (below)
  <products>/trade-creation/<composition>.json  {"request": {...}}: for an E2E product (E2E-<composition> in the
                         place of a case ID: E2E-FX_TRF), the file oreo-e2e's trade-create extends for it
                         (e2e-products/ beside the scripts, git-ignored; --products), to copy into its
                         src/test/resources/data/setup/trade-creation/: the payload merged over the file's own
                         request (first, the oreo-e2e checkout's, its _comment kept), its portfolios OREO's, with
                         no productId (the step sets it), its traderComments "Sample Trade <trade ID>", its dates
                         the old trade's as they are (the user)

--from-cases <file> instead writes the case files from the "cases" of a catalog, cases.local.json or an earlier
cases.json, once: each case's request and eventRequest that no committed catalog had (its placeholders; the
catalog of the oreo-e2e checkout this folder is in, or of --e2e, and its git history).

A back-to-back trade is in a package of 3 legs; the package's own trade (its trade ID is the packageId) is the
client's leg. Every value is that trade's, except the portfolios: btbPortfolio (BTB Portfolio) is the package trade's
portfolioId, riskPortfolio and portfolio_BookingEntityTradePortfolioName the other legs' portfolioId that is not the
package trade's. A single trade's file (legacy_trade_fetch.py --single) is of a trade in no package, whatever its
packageId. Two fields are not read but derived: entity_Person_BookingMarketerPSID, the first marketer's ID, and
ci, vmc + hardMargin as they are sent. Two are defaults: xvaSuppression false (a warning when the old trade has a
field or tag named like it) and notionalAmountCurrency "".

The payload and the report keep the old system's portfolios, as MO compares them with the trade. A case's file gets
OREO's (PORTFOLIO_FIELDS): --portfolios <the seed Excel> maps each of the old system's to it when the file is
written, by the sheet with an "Oreo port" column (the old system's portfolio is the column before it; an .xlsx, or
that sheet saved as CSV). A portfolio the map does not give, or gives several of, is null in the case's
file (printed), whose booking is then refused until the map or the file gives it; one already OREO's (in the map's
column) stays. --from-cases maps its portfolios the same way.

A case's file (not an E2E product's) books no trade dealt after LATEST_DEAL_DATE (2026-09-01): its tradeDate becomes
MOVED_DEAL_DATE (2026-08-30, a Sunday), and so does the date of effectiveDateTime and of executionDateTime (their
time of day kept); a productCommon_PremiumPaymentDate that was the deal date becomes that day, one 2 days after it
(calendar days or weekdays) the second weekday after MOVED_DEAL_DATE (2026-09-01). Each move is printed (moved); a
premium date otherwise is kept and printed as a warning. The payload and the report keep the old trade's dates. OREO
takes no Contract or Accounting Typology: strategy, typology and their tags are not read, and a case's file loses an
earlier run's.

Statuses: rule (decided, sent), to confirm (sent, read from a label or a field name: to confirm with MO), warning
(the default sent, but the old trade has a value like it: match it?), missing (the trade has no value: not sent),
invalid (not convertible: not sent, the note says why), open (no request field or no source yet: not sent, the old
value shown for MO), booking (the booking's own value: not read). --rules prints the rules as a Markdown table.

--check puts the trades given (none: every trade fetched in <dir>) through the rules, writes only <out>/check.csv and
prints the gaps by field with their number of trades: a rule's field missing, invalid or a warning, and a
user-defined tag no rule or label reads (tag:<name>). legacy_known_gaps.json beside this script (committed; --known)
lists the gaps expected, each with its why; the others are new, printed first with a few trades and an entry to
copy, and make the exit code 1. When the Sample Trades change, fetch them and look only at the new gaps.

    python legacy_trade_payload.py --portfolios <the seed Excel> --file <trades.txt>
    python legacy_trade_payload.py --portfolios <the seed Excel> <trade ID> ...
    python legacy_trade_payload.py --check

The trades file is legacy_trade_fetch.py's: a trade given as the package of another trade given (the package ID the
fetch writes after a trade ID) is skipped, its payload is that trade's. Cases sharing a Sample Trade get a payload,
report rows and a case file each, and a trade given with no case is each case's its fetched files name. Python 3.9
or later, nothing to install.
Keep it beside legacy_trade_fetch.py: it reads the trades file with it, and <dir> is that script's seed-response/ by
default. The files hold real trades: .gitignore keeps every seed-response/ and seed-payloads/ folder out of a commit,
and every .xlsx and the CSV files beside the scripts (the seed Excel names real portfolios).
"""
from __future__ import annotations

import argparse
import csv
import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal, InvalidOperation
from pathlib import Path

from legacy_trade_fetch import CASE, OUT as RESPONSES, file_name, read_trades, trade_files

PAYLOADS = Path(__file__).resolve().parent / "seed-payloads"   # beside this script; git-ignored
CASES = Path(__file__).resolve().parent / "seed-cases"         # beside this script; git-ignored
PRODUCTS = Path(__file__).resolve().parent / "e2e-products"    # beside this script; git-ignored
# An E2E product in the place of a case ID: E2E-<composition>. Its file is the one oreo-e2e's trade-create extends for
# the composition, E2E_PRODUCTS/<composition>.json (lower case, _ as -: fx-trf.json) in an oreo-e2e checkout
E2E = "E2E-"
E2E_PRODUCTS = Path("src") / "test" / "resources" / "data" / "setup" / "trade-creation"
# The basic fields a booked file never sends: the seed's entity (scbEntity before), structureId (OREO has none),
# Contract and Accounting Typology (OREO takes none): an earlier run's go
NOT_SENT = ("entity_GeneralLedgerBusinessUnitName", "scbEntity", "structureId", "contractTypology",
            "accountingTypology")
# An E2E product's file sends no productId either (the E2E step sets its composition's); a case file sends the old
# trade's, which the seed replaces with its case's own (the user)
NOT_SENT_BY_PRODUCT = NOT_SENT + ("productId",)
# --book-hold: every case file the run writes is a hold case's, basic.bookHold true; without it, none gives one (an
# earlier run's goes; the user)
BOOK_HOLD = "bookHold"
# The seed's folder in an oreo-e2e checkout (--e2e): catalog.json, and cases/<case ID>.json, each case's real SIT
# values (git-ignored there; copied from <cases>), which oreo-e2e's SeedData merges over the catalog
E2E_SEED = Path("src") / "test" / "resources" / "seed"
ENCLOSING = Path(__file__).resolve().parent.parent      # the oreo-e2e checkout this folder is in, when it is one
COLUMNS = ["tradeId", "case", "packageId", "field", "label", "value", "legacy", "from", "status", "note"]
SENT = ("rule", "to confirm", "warning")
# --check: the gaps the team expects, committed beside this script (field and tag names, never a trade's values)
KNOWN = Path(__file__).resolve().parent / "legacy_known_gaps.json"
GAPS = ("missing", "invalid", "warning")    # a rule's statuses --check reports; open and booking rules are decided
KNOWN_KEYS = {"gap", "why", "status", "case", "tradeType", "package", "legacy", "_comment"}
CHECK_COLUMNS = ["tradeId", "case", "packageId", "tradeType", "gap", "status", "label", "legacy", "from", "note",
                 "known"]
UNLABELLED = "a user-defined tag of no label of the booking page"
STEP_IN = "SEED-STEPIN-"    # booked with a variant's body, whose udf a case's would replace (arrays replace)
PORTFOLIO_FIELDS = ("portfolio_BookingEntityTradePortfolioName", "riskPortfolio", "btbPortfolio")
OREO_PORT = "OREOPORT"      # key() of the header of OREO's portfolios in the seed Excel
# The portfolio map (--portfolios): by the old system's portfolio in upper case, OREO's as the sheet gives them
PORTFOLIOS: dict[str, list[str]] = {}
# A case's file books no trade dealt after LATEST_DEAL_DATE (the user): it is dealt on MOVED_DEAL_DATE, the dates that
# go with the deal date moved with it (with_moved_dates). The payload and the report keep the old trade's.
LATEST_DEAL_DATE = "2026-09-01"
MOVED_DEAL_DATE = "2026-08-30"
PREMIUM_DATE = "productCommon_PremiumPaymentDate"
# The request fields under basic the API renamed (old -> new): an earlier run's case file gives them under the old name
RENAMED = {
    "counterpartyFmId": "entity_CounterpartySCIFMID", "counterpartyName": "entity_CounterpartyLongName",
    "portfolioId": "portfolio_BookingEntityTradePortfolioName", "trader": "entity_Person_TraderPSID",
    "effectiveTimestamp": "effectiveDateTime", "direction": "buySellIndicator", "dealDate": "tradeDate",
    "premiumDirection": "productCommon_PremiumPayerPartyReference", "premiumAmount": "productCommon_Premium",
    "premiumCurrency": "productCommon_PremiumCurrency", "premiumDate": PREMIUM_DATE,
    "marketer": "entity_Person_BookingMarketerPSID", "cva": "creditValuationAdjustment",
    "fva": "fundingValuationAdjustment", "bcFrequency": "breakClauseFrequency",
    "structuringInvolved": "isStructurerInvolved", "comment": "traderComments", "mifidExeTime": "executionDateTime",
    "excludeFromCsa": "isTradeExcludedFromCSA", "notionalCurrency": "notionalAmountCurrency",
    "actorId": "actionById", "manualConfo": "confirmationMethod",
}


class Unconvertible(ValueError):
    """A value a rule cannot convert: the row is invalid."""


# ── Conversions: the old system's value -> the value sent ───────────────────────────────────────────────────────────

def number(raw):
    try:
        n = Decimal(str(raw).strip().replace(",", ""))
    except InvalidOperation:
        raise Unconvertible(f"not a number: {raw}") from None
    return int(n) if n == n.to_integral_value() else float(n)


def boolean(raw):
    if isinstance(raw, bool):
        return raw
    text = str(raw).strip().lower()
    if text in ("true", "y", "yes"):
        return True
    if text in ("false", "n", "no"):
        return False
    raise Unconvertible(f"not a boolean: {raw}")


def day(raw):
    """A date or an instant of the old system as yyyy-MM-dd: epoch milliseconds, ISO, dd-MM-yyyy or dd/MM/yyyy."""
    if isinstance(raw, (int, float)) or re.fullmatch(r"\d{11,13}", str(raw).strip()):
        return datetime.fromtimestamp(int(raw) / 1000, tz=timezone.utc).strftime("%Y-%m-%d")
    text = str(raw).strip()
    if re.match(r"\d{4}-\d{2}-\d{2}", text):
        return text[:10]
    m = re.match(r"(\d{2})[-/](\d{2})[-/](\d{4})", text)
    if m:
        return f"{m[3]}-{m[2]}-{m[1]}"
    raise Unconvertible(f"not a date: {raw}")


def instant(raw):
    """An instant of the old system as it is: it is UTC (the user), and a time with no zone gets its Z, so that the
    seed reads it as an instant. Epoch milliseconds become ISO; a date with no time of day is not an instant."""
    if isinstance(raw, (int, float)) or re.fullmatch(r"\d{11,13}", str(raw).strip()):
        return datetime.fromtimestamp(int(raw) / 1000, tz=timezone.utc).isoformat(timespec="milliseconds")[:-6] + "Z"
    text = str(raw).strip()
    if not re.match(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}", text):
        raise Unconvertible(f"no time of day: {raw}")
    return text if re.search(r"(Z|[+-]\d{2}:?\d{2})$", text) else text + "Z"


def btb_type(raw):
    m = re.fullmatch(r"BTB-?(\d+)", str(raw).strip().upper())
    if not m:
        raise Unconvertible(f"not BTB<n>: {raw}")
    return f"BTB-{m[1]}"


def direction(raw):
    n = number(raw)
    if n == 0:
        raise Unconvertible("quantity 0")
    return "Buy" if n > 0 else "Sell"


def premium_direction(raw):
    """The premium's side by its sign (the user): below 0 REC, above 0 PAY; 0 has none."""
    n = number(raw)
    if n == 0:
        raise Unconvertible("0 has no side (the user: below 0 REC, above 0 PAY)")
    return "REC" if n < 0 else "PAY"


def absolute(raw):
    return abs(number(raw))


def shares(raw) -> dict:
    """The MARKETERS tag's value, a JSON list of [<marketer ID>, <share>] ([["ae_1234567",100.0]] in a trade booked
    on the old system's page), as each marketer's share by ID."""
    try:
        pairs = json.loads(raw) if isinstance(raw, str) else raw
    except ValueError:
        raise Unconvertible("not JSON") from None
    if not isinstance(pairs, list) or not all(isinstance(p, list) and len(p) == 2 for p in pairs):
        raise Unconvertible("not a list of [ID, share]")
    return {str(p[0]): number(p[1]) for p in pairs}


def marketers(raw):
    """marketers[] ({marketer, percent}) as the booking's ({marketerId, revenueShare, marketerType})."""
    if not isinstance(raw, list) or not raw:
        raise Unconvertible(f"not a list of marketers: {raw}")
    out = []
    for m in raw:
        if not isinstance(m, dict) or not m.get("marketer"):
            raise Unconvertible(f"a marketer with no marketer: {m}")
        entry = {"marketerId": str(m["marketer"])}
        if not empty(m.get("percent")):
            entry["revenueShare"] = number(m["percent"])
        out.append({**entry, "marketerType": "COVERAGE"})
    return out


def text(raw):
    return str(raw).strip() if not isinstance(raw, (dict, list, bool, int, float)) else raw


def oreo_portfolio(raw):
    """The old system's portfolio as OREO's, by the portfolio map; an OREO portfolio of the map as it is."""
    old = str(raw).strip()
    if old.upper() not in PORTFOLIOS:
        if any(old in found for found in PORTFOLIOS.values()):
            return old
        raise Unconvertible(f"{old} is not in the portfolio map (--portfolios): add it")
    found = list(dict.fromkeys(p for p in PORTFOLIOS[old.upper()] if p))
    if len(found) != 1:
        raise Unconvertible(f"the portfolio map gives {old} " + (" and ".join(found) if found else "no OREO portfolio"))
    return found[0]


# ── The trade, its package and where a value is ─────────────────────────────────────────────────────────────────────

def key(name: str) -> str:
    """A tag name or label as matched: upper case, letters and digits only (INDEP AMT, INDEP_AMT, IndepAmt)."""
    return re.sub(r"[^A-Z0-9]", "", str(name).upper())


def elements(response) -> list[dict]:
    trades = response if isinstance(response, list) else [response]
    return [t for t in trades if isinstance(t, dict)]


def one(response, trade_id: str) -> dict:
    found = [t for t in elements(response) if str(t.get("tradeId", "")) == trade_id]
    if not found:
        raise LookupError(f"no trade {trade_id} in the response")
    return found[0]


def empty(value) -> bool:
    return value is None or (isinstance(value, str) and not value.strip()) or value == [] or value == {}


def tags(trade: dict) -> dict[str, list[dict]]:
    out: dict[str, list[dict]] = {}
    for tag in trade.get("tags") or []:
        if isinstance(tag, dict) and tag.get("name"):
            out.setdefault(key(tag["name"]), []).append(tag)
    return out


def read(trade: dict, source: str):
    """The value of source in trade, None for none: tag:<name> a tag's value (its name matched by key()), else a
    field, dots between names."""
    if source.startswith("tag:"):
        found = [t.get("value") for t in tags(trade).get(key(source[4:]), []) if not empty(t.get("value"))]
        if len({json.dumps(v, sort_keys=True) for v in found}) > 1:
            raise Unconvertible(f"{len(found)} tags {source[4:]} with different values")
        return found[0] if found else None
    node = trade
    for part in source.split("."):
        node = node.get(part) if isinstance(node, dict) else None
    return None if empty(node) else node


class Legacy:
    """A fetched trade: its own element, the package's own trade (the client's leg, the trade itself when it is in
    no package) and the package's legs."""

    def __init__(self, trade_id: str, fetched: dict, packages: dict[str, list[dict]]) -> None:
        if fetched.get("error"):
            raise LookupError(f"the fetch failed: {fetched['error']}")
        self.trade_id, self.case = trade_id, fetched.get("case", "")
        self.own = one(fetched.get("trade"), trade_id)
        self.package_id = "" if fetched.get("single") else str(fetched.get("packageId") or self.own.get("packageId")
                                                               or "")
        self.notes = [fetched["note"]] if fetched.get("note") else []
        if fetched.get("single") and str(self.own.get("packageId") or trade_id) != trade_id:
            self.notes.append(f"fetched as single (--single), though in package {self.own['packageId']}")
        if self.package_id and self.package_id != trade_id:
            if "package" not in fetched:
                raise LookupError(f"in package {self.package_id}, not fetched: fetch {trade_id} again")
            self.legs = elements(fetched["package"])
        elif self.package_id == trade_id:       # the package's own trade, given itself: its package's legs
            legs = elements(fetched["package"]) if "package" in fetched else packages.get(trade_id, [])
            if any(str(leg.get("tradeId", "")) != trade_id for leg in legs):
                self.legs = legs
            elif re.match(r"BTB", str(self.own.get("packageType") or ""), re.I):
                raise LookupError(f"the own trade of package {trade_id}, " + (
                    "whose package's response has no other leg" if "package" in fetched
                    else f"whose other legs are not fetched: fetch {trade_id} again (its package is queried too)"))
            else:                               # a package of itself alone: in no package
                self.package_id, self.legs = "", [self.own]
        else:
            self.package_id, self.legs = "", [self.own]
        self.main = one(self.legs, self.package_id) if self.package_id else self.own


def first(trade: dict, sources: list[str]):
    """(the source, its value) of the first of sources with a value in trade, (all of them, None) for none."""
    for source in sources:
        value = read(trade, source)
        if value is not None:
            return source, value
    return " | ".join(sources), None


# A rule's function gets the trade and the fields sent so far (the rules above it), and returns where the value is,
# the old system's value, the status and a note.

def btb(t: Legacy, sent: dict):
    """`packageType` | `tag:ta_packageType`"""
    source, value = first(t.main, ["packageType", "tag:ta_packageType"])
    if not t.package_id:
        return source, value, "missing", "in no package"
    return source, value, "rule", "BTB3 is BTB-3"


def is_risk_leg(leg: dict) -> bool:
    """Whether a package's leg is its risk leg: its tag ta_legType is riskLeg (the user)."""
    try:
        return key(str(read(leg, "tag:ta_legType") or "")) == key("riskLeg")
    except Unconvertible:                                   # several ta_legType tags that disagree
        return False


def risk_portfolio(t: Legacy, sent: dict):
    """`portfolioId`; a package's: its other legs' not the package trade's; two, for its own: the riskLeg's"""
    if not t.package_id:
        return "portfolioId", t.own.get("portfolioId"), "rule", ""
    btb = str(t.main.get("portfolioId") or "")
    legs = [leg for leg in t.legs if str(leg.get("tradeId", "")) != t.package_id]
    others = list(dict.fromkeys(str(leg["portfolioId"]) for leg in legs
                                if leg.get("portfolioId") and str(leg["portfolioId"]) != btb))
    source = f"portfolioId of the {len(legs)} other legs of package {t.package_id}, not the package trade's"
    if len(others) == 1:
        return source, others[0], "rule", ""
    if not others:
        return source, None, "missing", f"no other leg has a portfolio but the package trade's ({btb or 'none'})"
    if t.trade_id == t.package_id:                          # the Sample Trade is the package's own trade
        risk = list(dict.fromkeys(str(leg["portfolioId"]) for leg in legs
                                  if leg.get("portfolioId") and is_risk_leg(leg)))
        source = f"portfolioId of the leg of package {t.package_id} whose tag:ta_legType is riskLeg"
        if len(risk) == 1:
            return source, risk[0], "rule", "several: " + ", ".join(others) + "; the risk leg's"
        return source, None, "open", "several: " + ", ".join(others) + (
            "; no leg's ta_legType is riskLeg" if not risk else "; risk legs of several: " + ", ".join(risk))
    own = str(t.own.get("portfolioId") or "")
    if own in others:
        return source, own, "to confirm", "several: " + ", ".join(others) + f"; the Sample Trade's ({t.trade_id})"
    return source, None, "open", "several: " + ", ".join(others)


def btb_portfolio(t: Legacy, sent: dict):
    """a package's: the package trade's `portfolioId` (its trade ID is the `packageId`)"""
    if not t.package_id:
        return "portfolioId of the package trade", None, "missing", "in no package"
    return f"portfolioId of the package trade {t.package_id}", t.main.get("portfolioId"), "rule", ""


def portfolio(t: Legacy, sent: dict):
    """as `riskPortfolio`"""
    source, value, status, note = risk_portfolio(t, sent)
    if t.package_id and status == "rule":
        status, note = "to confirm", "as riskPortfolio: one portfolio for both, as the Excel's rows give one"
    return source, value, status, note


def coverage(t: Legacy, sent: dict):
    """`marketers` (`marketer`); its `revenueShare` the `tag:MARKETERS` value's, else `percent`"""
    found = read(t.main, "marketers")
    note = "the IDs and the Booking Marketer's type to confirm"
    if not isinstance(found, list):
        return "marketers", found, "to confirm", note
    ids = [str(m.get("marketer")) for m in found if isinstance(m, dict)]
    raw = None
    try:
        raw = read(t.main, "tag:MARKETERS")
        by_id = shares(raw) if raw is not None else {}
    except Unconvertible as e:
        by_id, note = {}, f"MARKETERS {raw if raw is not None else ''} not read ({e}): percent sent; {note}"
    if by_id:
        note = f"revenueShare from MARKETERS {raw}; {note}"
        others = sorted(set(by_id) - set(ids))
        if others:
            note += f"; MARKETERS has IDs not in marketers: {', '.join(others)}"
    legacy = [{**m, "percent": by_id[str(m.get("marketer"))]}
              if isinstance(m, dict) and str(m.get("marketer")) in by_id else m for m in found]
    return "marketers" + (" + tag:MARKETERS" if raw is not None else ""), legacy, "to confirm", note


def marketer(t: Legacy, sent: dict):
    """the first of `marketers`' `marketerId`, as sent"""
    found = sent.get("marketers") or []
    if not found:
        return "marketers[0].marketerId", None, "missing", "no marketers sent"
    return ("marketers[0].marketerId", found[0]["marketerId"], "to confirm",
            "as the marketers' IDs" + (f"; the first of {len(found)}" if len(found) > 1 else ""))


def total_ci(t: Legacy, sent: dict):
    """`vmc` + `hardMargin`, as sent"""
    absent = [f for f in ("vmc", "hardMargin") if f not in sent]
    if absent:
        return "vmc + hardMargin", None, "missing", f"no {' or '.join(absent)} sent"
    vmc, margin = sent["vmc"], sent["hardMargin"]
    total = Decimal(str(vmc)) + Decimal(str(margin))
    note = f"AR + NR: {vmc} + {margin}; to confirm as vmc and hardMargin are"
    _, old = first(t.main, ["ci", "tag:CI"])   # the old trade's own CI, a check
    if old is not None and str(old).replace(".", "", 1).lstrip("-").isdigit() and number(old) != number(total):
        return "vmc + hardMargin", total, "to confirm", f"{note}; the old trade's ci is {old}, not the sum"
    return "vmc + hardMargin", total, "rule", note + ("; as the old trade's ci" if old is not None else "")


def named(trade: dict, words: list[str]) -> list[str]:
    """<name>=<value> of the fields and tags of trade with a value whose name (by key()) has one of words in it."""
    found = [f"{name}={v}" for name, v in trade.items()
             if name != "tags" and any(w in key(name) for w in words) and not empty(v)]
    return found + [f"tag:{t['name']}={t.get('value')}" for t in trade.get("tags") or [] if isinstance(t, dict)
                    and any(w in key(t.get("name", "")) for w in words) and not empty(t.get("value"))]


class Default:
    """A value sent whatever the trade has; with `similar`, a field or tag of the trade named like one of them makes
    the row a warning: match it to the request field?"""

    def __init__(self, value, similar: tuple = ()) -> None:
        self.value, self.similar = value, [key(s) for s in similar]
        self.__doc__ = f"default `{json.dumps(value)}`" + (
            f"; a field or tag named like {' or '.join(similar)}: warning" if similar else "")

    def __call__(self, t: Legacy, sent: dict):
        found = named(t.main, self.similar)
        if found:
            return ("default; " + ", ".join(f.split("=")[0] for f in found), "; ".join(found), "warning",
                    "the default sent; the old trade has a value like it: match it to this field?", self.value)
        return "default", None, "rule", "the default", self.value


# Each rule: the request field under basic ("" when none is known: report only), the booking page's label, where the
# value is (field names or tag:<name>, the first with a value; or a function, above), the conversion, the
# status when there is a value, a note. In the booking page's order, Trade Basic then Advanced UDF.
RULES = [
    ("entity_CounterpartySCIFMID", "Counterparty", ["customerAccount"], text, "to confirm", "as it looks (the user)"),
    ("entity_CounterpartyLongName", "Counterparty", ["customerCode"], text, "rule", "customerCode (the user)"),
    ("portfolio_BookingEntityTradePortfolioName", "Portfolio", portfolio, text, None,
     "a package's: to confirm, one for both"),
    ("btbType", "BTB Type", btb, btb_type, None, "BTB3 is BTB-3; a trade in no package: none"),
    ("riskPortfolio", "Risk Portfolio", risk_portfolio, text, None,
     "the other legs have several besides the package trade's: the Sample Trade's, to confirm; the package trade's"
     " own: the leg's whose ta_legType is riskLeg (the user)"),
    ("btbPortfolio", "BTB Portfolio", btb_portfolio, text, None, "a trade in no package: none"),
    ("entity_Person_TraderPSID", "Trader PSID", ["foId", "tag:FO"], text, "rule", ""),
    ("effectiveDateTime", "Effective Timestamp", ["dealDate"], instant, "rule",
     "the old trade's dealDate as it is, UTC (the user); none, or no time of day: the booking's time"),
    ("productId", "Product ID", ["productId"], text, "rule",
     "the old trade's (the user), in a case file too, which the seed replaces with its case's own; an E2E product's"
     " file takes none"),
    ("buySellIndicator", "Direction", ["quantity"], direction, "rule", "the sign of the package trade's quantity"),
    ("tradeDate", "Deal Date", ["dealDate"], day, "to confirm", "the old trade's (in the past) or the booking's"),
    ("productCommon_PremiumPayerPartyReference", "Premium: Pay / Receive", ["tag:ta_premiumAmount"],
     premium_direction, "rule",
     "the sign of the tag ta_premiumAmount, the premium amount (the user): below 0 REC, above 0 PAY"),
    ("productCommon_Premium", "Premium: Amount", ["tag:ta_premiumAmount"], absolute, "rule",
     "the tag ta_premiumAmount (the user), its absolute value: its sign is the Pay / Receive"),
    ("productCommon_PremiumCurrency", "Premium: CCY", ["premiumCurrency"], text, "rule",
     "the trade's own field (the user)"),
    ("productCommon_PremiumPaymentDate", "Premium Date", ["premiumDate"], day, "to confirm",
     "the trade's own field (the user); as the deal date"),
    ("marketers", "Coverage / Booking Marketer, %", coverage, marketers, "to confirm",
     "all COVERAGE; revenueShare: MARKETERS' value (the user); the IDs (the old system's ae_<digits>, OREO's"
     " digits) and the Booking Marketer's type to confirm"),
    ("entity_Person_BookingMarketerPSID", "", marketer, text, "to confirm",
     "a booking sends it beside marketers, the same ID"),
    ("", "Execution Marketer", None, None, "open", "no source (the Excel)"),
    ("hardMargin", "NR", ["tag:HARD_MARGIN", "hardMargin"], number, "to confirm",
     "the Excel: NR is HARD_MARGIN (marked ??); a trade booked on the old page: HARD_MARGIN + VMC = CI"),
    ("vmc", "AR", ["vmc", "tag:VMC"], number, "to confirm",
     "the Excel: AR is vmc; sent with its sign (the Excel: negative, a trade booked on the old page: positive)"),
    ("ci", "CI", total_ci, number, "rule", "the page's total: AR + NR"),
    ("ia", "IA", ["tag:INDEP AMT"], number, "to confirm", "the old page's INDEP AMT (tag INDEP_AMT)"),
    ("iaCcy", "IA CCY", ["tag:IND_AMTCCY", "tag:INDEP AMTCCY"], text, "to confirm",
     "the old page's INDEP AMTCCY, its tag IND_AMTCCY"),
    ("logicalPackageId", "Logical Package ID", ["tag:STRUCT_ID"], text, "rule",
     "the old trade's STRUCT_ID (the user, as the Excel); \"0\" is none"),
    ("creditValuationAdjustment", "CVA", ["cva", "tag:CVA"], number, "rule", "the old trade's cva (the user)"),
    ("fundingValuationAdjustment", "FVA", ["fva", "tag:FVA"], number, "rule", "the old trade's fva (the user)"),
    ("xvaSuppression", "", Default(False, ("XVA", "SUPPRESS")), None, "rule",
     "false (the user); a field or tag like it: a warning, to match"),
    ("breakClause", "Break Clause (BC)", ["tag:BREAK_CLSE"], boolean, "to confirm",
     "a boolean (the user); its source by the label (the Excel: no mapping)"),
    ("bcExerciseParty", "BC Exercise Party", ["tag:BC_EXR_PTY"], text, "to confirm", "by the label"),
    ("bcFirstDate", "BC First Date", ["tag:BC_FST_DTE"], day, "to confirm", "by the label"),
    ("breakClauseFrequency", "BC Frequency", ["tag:BC_FREQ"], text, "to confirm", "by the label"),
    ("isStructurerInvolved", "Structuring Involved", ["isStructuringInvolved", "tag:STRUCTURING_INVOLVED"], boolean,
     "rule", ""),
    ("pricingCapability", "Pricing Capability", ["tag:PRICING_CAPABILITY"], text, "to confirm", "by the label"),
    ("esgLinked", "ESG Linked", ["isEsgLinked", "tag:ESG_LINKED"], boolean, "rule", ""),
    ("traderComments", "Comment", ["comments"], text, "to confirm",
     "the latest amendment's; a case file sends its case ID and Sample Trade instead, an E2E product's file its"
     " Sample Trade (the user)"),
    ("executionDateTime", "Execution Date Time", ["tag:MIFID_EXE_TIME", "dealDateExecutionTime"], text, "to confirm",
     "the Excel: the deal date; sent as the old system has it"),
    ("isTradeExcludedFromCSA", "Exclude from CSA", ["csaExcluded", "tag:CSA_EXCLUD"], boolean, "rule", ""),
    ("notionalAmountCurrency", "", Default(""), None, "rule", "\"\", as a booking sends it (the user)"),
    ("", "Broker", ["broker", "tag:BROKER"], text, "open", "no mapping (the Excel)"),
    ("actionById", "", None, None, "booking", "the booking's user"),
    ("settlementMethod", "Settlement Method", ["tag:Settlement Method"], text, "to confirm",
     "a field of basic, not a UDF (the user); by the label"),
    ("confirmationMethod", "Manual Confo", ["tag:Manual Confo"], boolean, "to confirm",
     "a boolean of basic, not a UDF (the user); by the label"),
]

# The Advanced UDF tags of the booking page sent as basic.udf, by their label; a tag of the old system of the same
# label (by key()) gives the value. IA, IA CCY, Settlement Method and Manual Confo are rules above;
# StepIn is a variant's.
UDF_LABELS = ["WM_DECISION_ID", "TRANCHE ID", "CNTP SNAME", "ISIN", "LCH Clearing ID", "MW Beta Trade ID", "MIC",
              "Venue Type", "TVTIC", "Venue ExeTime", "UTI", "RTN", "Trading System", "Swapswire Type", "UPI", "USI",
              "Clearing Timestamp", "Clearing Status", "Clearing Org TradeId", "Clearing Org LEID",
              "Entity Clearing Org SCI FMID", "Swap Identifier Issuer ID", "CCP", "Initial Spot Price",
              "Purpose Code", "Product Category", "Payoff Type"]
# A label whose tag in the old system has another name, as a trade booked on the old page shows them
UDF_TAGS = {"WM_DECISION_ID": ["DECISION_MAKER"]}
# Tags OREO takes no field for (the user: no Contract or Accounting Typology is sent): neither read nor reported as a
# user-defined tag of no label
NOT_SENT_TAGS = ["STRATEGY", "TYPOLOGY"]
RULE_TAGS = {key(s[4:]) for r in RULES if isinstance(r[2], list) for s in r[2] if s.startswith("tag:")} | {
    key("MARKETERS")} | {key(name) for name in NOT_SENT_TAGS}   # MARKETERS: read by coverage()


def rows_of(t: Legacy) -> tuple[dict, list[list]]:
    """The payload's basic and the report's rows of one trade."""
    basic, rows = {}, []
    trade = t.main
    for field, label, source, convert, status, note in RULES:
        legacy, value, sources, given = None, None, "", ()
        try:
            if callable(source):   # a 5th item: the value sent, not converted (a default)
                sources, legacy, status, note, *given = source(t, basic)
            elif source:
                sources, legacy = first(trade, source)
            if given:
                value = given[0]
            elif status not in ("booking", "missing") and legacy is not None:
                value = convert(legacy)
            elif status not in ("booking", "open") and source and legacy is None:
                status = "missing"
        except Unconvertible as e:
            status, note, value = "invalid", str(e), None
        if field == "productId":
            note = f"{note}; the trade's tradeType {trade.get('tradeType') or '(none)'}"
        if field == "logicalPackageId" and str(legacy) == "0":   # the old system's "no ID"
            value, status = None, "missing"
        if status in SENT and field and value is not None:
            basic[field] = value
        rows.append([field, label, value, legacy, sources, status, note])
    udf = []
    for label in UDF_LABELS:
        found = [tag for name in [label, *UDF_TAGS.get(label, [])] for tag in tags(trade).get(key(name), [])
                 if not empty(tag.get("value"))]
        if found:
            tag = found[0]
            kind = "Date" if "DATE" in str(tag.get("dataType", "")).upper() else "Text"
            udf.append({"key": tag["name"], "value": tag["value"], "type": kind})
            others = {json.dumps(t["value"]) for t in found[1:]} - {json.dumps(tag["value"])}
            rows.append([f"udf.{tag['name']}", label, tag["value"], tag["value"], f"tag:{tag['name']}", "to confirm",
                         f"by the label; OREO's key and type ({kind}) to confirm"
                         + (f"; the old tag is {tag['dataType']}" if tag.get("dataType") not in (None, "String")
                            and kind == "Text" else "")
                         + (f"; other tags of the label: {', '.join(sorted(others))}" if others else "")])
    matched = {key(n) for label in UDF_LABELS for n in [label, *UDF_TAGS.get(label, [])]} | RULE_TAGS
    for name, found in tags(trade).items():
        for tag in found:
            if tag.get("isUserDefinedTag") and name not in matched and not empty(tag.get("value")):
                rows.append(["", tag["name"], None, tag["value"], f"tag:{tag['name']}", "open", UNLABELLED])
    if udf:
        basic["udf"] = udf
    return {"basic": basic}, rows


# ── Files ───────────────────────────────────────────────────────────────────────────────────────────────────────────

def read_json(file: Path):
    try:
        return json.loads(file.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None


XLSX = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
RELATIONSHIP = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"


def column(ref: str) -> int:
    """The column of a cell reference, A1 0, AB7 27."""
    n = 0
    for letter in re.match(r"[A-Z]*", ref.upper())[0]:
        n = n * 26 + ord(letter) - ord("A") + 1
    return n - 1


def sheets(file: Path) -> dict[str, list[list[str]]]:
    """The sheets of file by name, an .xlsx's (read as saved: nothing to install) or a CSV as one: each row's cells
    as text, stripped, each in its column ("" between)."""
    if file.suffix.lower() == ".csv":
        with open(file, newline="", encoding="utf-8-sig") as f:
            return {file.stem: [[cell.strip() for cell in row] for row in csv.reader(f)]}
    with zipfile.ZipFile(file) as book:
        def xml(path: str):
            return ET.fromstring(book.read(path))
        shared = [] if "xl/sharedStrings.xml" not in book.namelist() else [
            "".join(t.text or "" for t in si.findall(XLSX + "t") + si.findall(f"{XLSX}r/{XLSX}t"))
            for si in xml("xl/sharedStrings.xml").iter(XLSX + "si")]
        targets = {rel.get("Id"): rel.get("Target") for rel in xml("xl/_rels/workbook.xml.rels")}
        out = {}
        for sheet in xml("xl/workbook.xml").iter(XLSX + "sheet"):
            target = targets[sheet.get(RELATIONSHIP)].lstrip("/")
            rows = []
            for row in xml(target if target.startswith("xl/") else "xl/" + target).iter(XLSX + "row"):
                cells = {}
                for c in row.iter(XLSX + "c"):
                    v = c.find(XLSX + "v")
                    if c.get("t") == "inlineStr":
                        value = "".join(t.text or "" for t in c.iter(XLSX + "t"))
                    elif v is None or v.text is None:
                        value = ""
                    else:
                        value = shared[int(v.text)] if c.get("t") == "s" else v.text
                    cells[column(c.get("r")) if c.get("r") else len(cells)] = value.strip()
                rows.append([cells.get(i, "") for i in range(max(cells, default=-1) + 1)])
            out[sheet.get("name")] = rows
        return out


def portfolio_map(file: Path) -> tuple[str, dict[str, list[str]]]:
    """The portfolio map of the seed Excel file, its sheet whose header row has "Oreo port" (OREO's portfolios, the
    old system's the column before): the sheet's name, and by the old portfolio in upper case OREO's of its rows."""
    found = []
    for name, rows in sheets(file).items():
        for i, cells in enumerate(rows):
            at = [c for c, cell in enumerate(cells) if key(cell) == OREO_PORT]
            if at:
                found.append((name, at[0], rows[i + 1:]))
                break
    if len(found) != 1:
        raise ValueError(f"{len(found)} sheets with an \"Oreo port\" column, not one"
                         + (": " + ", ".join(f[0] for f in found) if found else ""))
    name, new, rows = found[0]
    if new == 0:
        raise ValueError(f"sheet {name}: no column before \"Oreo port\" (the old system's portfolios)")
    mapping: dict[str, list[str]] = {}
    for cells in rows:
        if len(cells) >= new and cells[new - 1]:
            mapping.setdefault(cells[new - 1].upper(), []).append(cells[new] if len(cells) > new else "")
    return name, mapping


def with_oreo_portfolios(request, case: str):
    """request with each portfolio of its basic OREO's (oreo_portfolio), null when the map gives none (printed)."""
    basic = request.get("basic") if isinstance(request, dict) else None
    if not isinstance(basic, dict):
        return request
    basic = dict(basic)
    for field in PORTFOLIO_FIELDS:
        if isinstance(basic.get(field), str):
            try:
                basic[field] = oreo_portfolio(basic[field])
            except Unconvertible as e:
                basic[field] = None
                print(f"invalid {case}: {field}: {e}; null in its file: give it in the map or the file")
    return {**request, "basic": basic}


def weekdays_after(day: date, n: int) -> date:
    """day and n weekdays: Saturdays and Sundays skipped, no holiday calendar."""
    while n:
        day += timedelta(days=1)
        n -= day.weekday() < 5
    return day


def with_day(value, new: date):
    """value, a date or an instant as the old system gives it, on day new: its time of day and its form kept (epoch
    milliseconds, ISO, yyyyMMdd, dd-MM-yyyy or dd/MM/yyyy, as day() reads them); None when it has no date in such a
    form."""
    text = str(value).strip()
    if isinstance(value, bool):
        return None
    if isinstance(value, (int, float)) or re.fullmatch(r"\d{11,13}", text):
        millis = int(value) if isinstance(value, (int, float)) else int(text)
        old = datetime.fromtimestamp(millis / 1000, tz=timezone.utc).date()
        millis += (new - old).days * 86_400_000
        return millis if isinstance(value, (int, float)) else str(millis)
    if re.match(r"\d{4}-\d{2}-\d{2}", text):
        return new.isoformat() + text[10:]
    m = re.match(r"\d{2}([-/])\d{2}\1\d{4}", text)
    if m:
        return new.strftime(f"%d{m[1]}%m{m[1]}%Y") + text[10:]
    if re.match(r"\d{8}(?!\d)", text):
        return new.strftime("%Y%m%d") + text[8:]
    return None


def with_moved_dates(basic: dict, case: str) -> dict:
    """basic of a case's file dealt after LATEST_DEAL_DATE as dealt on MOVED_DEAL_DATE (the user): tradeDate that
    day, and the date of effectiveDateTime and of executionDateTime, their time of day kept;
    productCommon_PremiumPaymentDate that day when it was the deal date, 2 weekdays later when it was 2 days after it
    (calendar days or weekdays). Each move is printed; a premium date otherwise, or a time with no date it can read,
    stays and is printed, to give by hand."""
    deal = basic.get("tradeDate")
    if not (isinstance(deal, str) and re.fullmatch(r"\d{4}-\d{2}-\d{2}", deal) and deal > LATEST_DEAL_DATE):
        return basic
    old, new = date.fromisoformat(deal), date.fromisoformat(MOVED_DEAL_DATE)
    basic, moved, kept = {**basic, "tradeDate": MOVED_DEAL_DATE}, [f"tradeDate {deal} -> {MOVED_DEAL_DATE}"], []
    for field in ("effectiveDateTime", "executionDateTime"):
        if basic.get(field) is not None:
            value = with_day(basic[field], new)
            if value is None:
                kept.append(f"{field} {basic[field]!r} has no date it can read")
            else:
                moved.append(f"{field} {basic[field]} -> {value}")
                basic[field] = value
    premium = basic.get(PREMIUM_DATE)
    if premium is not None:
        to = (new if premium == deal else weekdays_after(new, 2)
              if premium in (str(old + timedelta(days=2)), str(weekdays_after(old, 2))) else None)
        if to is None:
            kept.append(f"{PREMIUM_DATE} {premium} is neither the deal date {deal} nor 2 days after it")
        else:
            moved.append(f"{PREMIUM_DATE} {premium} -> {to}")
            basic[PREMIUM_DATE] = str(to)
    print(f"moved   {case}: dealt after {LATEST_DEAL_DATE}: " + ", ".join(moved))
    for why in kept:
        print(f"warning {case}: {why}: kept, give it by hand in its case file")
    return basic


def fetched_packages(folder: Path) -> tuple[dict[str, list[dict]], dict[str, str]]:
    """Of the fetched files: each package's legs by package ID, and the trade fetched with each package."""
    legs, of = {}, {}
    for file in sorted(folder.glob("*.json")):
        fetched = read_json(file)
        if isinstance(fetched, dict) and fetched.get("packageId") and "package" in fetched:
            legs.setdefault(str(fetched["packageId"]), elements(fetched["package"]))
            of.setdefault(str(fetched["packageId"]), str(fetched.get("tradeId", file.stem)))
    return legs, of


def merged(base, patch):
    """patch over base: objects merge deeply, anything else replaces (as JsonLayers.merge). An object's keys come in
    patch's order, then base's others: a field a rule adds sits beside its neighbours of the booking page."""
    if not isinstance(base, dict) or not isinstance(patch, dict):
        return patch
    out = {k: merged(base.get(k), v) for k, v in patch.items()}
    out.update((k, v) for k, v in base.items() if k not in patch)
    return out


def comment(case: str, trade_id: str | None) -> str:
    """A case file's comment, the booked trade's Comment: the case ID and the Sample Trade's ID,
    "SEED-TRADE-024 (Sample Trade <trade ID>)", or the case ID alone for a file with no Sample Trade. oreo-e2e's
    SeedData.comment makes the same for a file that gives none; the seed sends a file's comment as it is, never
    checked."""
    trade_id = str(trade_id).strip() if trade_id is not None else ""
    return f"{case} (Sample Trade {trade_id})" if trade_id else case


def write_case(folder: Path, case: str, trade_id: str | None, request: dict | None,
               event_request: dict | None = None, book_hold: bool = False) -> Path:
    """Case's own file, <folder>/<case ID>.json: request and event_request merged over the file's own (objects
    merge, anything else replaces), the Sample Trade's ID first; an earlier run's basic field under its old name goes
    under its new one (RENAMED), unless the new one is given; the seed sends no entity
    (entity_GeneralLedgerBusinessUnitName, scbEntity before), nor structureId (OREO has none: an earlier run's goes),
    nor contractTypology and accountingTypology (OREO takes none: an earlier run's go); its productId is the old
    trade's (the seed sends its case's own over it), its traderComments is comment()'s, its bookHold true for a hold
    case (book_hold: --book-hold) and else none, and a deal after LATEST_DEAL_DATE moves to MOVED_DEAL_DATE
    (with_moved_dates)."""
    file = folder / f"{case}.json"
    old = read_json(file) if file.is_file() else None
    old = old if isinstance(old, dict) else {}
    new = {k: v for k, v in old.items() if k == "_comment"}
    if trade_id or old.get("sampleTrade"):
        new["sampleTrade"] = trade_id or old["sampleTrade"]
    for key, patch in (("request", request), ("eventRequest", event_request)):
        mine = old.get(key) or {}
        if key == "request" and isinstance(mine, dict) and isinstance(mine.get("basic"), dict):
            basic = dict(mine["basic"])
            for was, now in RENAMED.items():
                if was in basic:
                    value = basic.pop(was)
                    basic.setdefault(now, value)
            mine = {**mine, "basic": basic}
        value = merged(mine, patch) if patch else (mine or None)
        if isinstance(value, dict) and isinstance(value.get("basic"), dict):
            for gone in NOT_SENT:
                value["basic"].pop(gone, None)
        if value:
            new[key] = value
    request = new.setdefault("request", {})
    if isinstance(request, dict) and isinstance(request.setdefault("basic", {}), dict):
        request["basic"]["traderComments"] = comment(case, new.get("sampleTrade"))   # names its case, Sample Trade
        if book_hold:
            request["basic"][BOOK_HOLD] = True
        elif request["basic"].pop(BOOK_HOLD, None) is not None:
            print(f"note    {case}: its {BOOK_HOLD} removed (a hold case's file is written with --book-hold)")
        request["basic"] = with_moved_dates(request["basic"], case)
    folder.mkdir(parents=True, exist_ok=True)
    file.write_text(json.dumps(new, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return file


def write_product(folder: Path, e2e: Path | None, product: str, request: dict, trade_id: str) -> Path:
    """An E2E product's file, <folder>/trade-creation/<composition>.json (product: E2E-<composition>), the one
    oreo-e2e's trade-create extends for it: request merged over the file's own (objects merge, anything else
    replaces), the file being, before its first run, the oreo-e2e checkout's (e2e), its _comment and values kept. It
    sends none of NOT_SENT_BY_PRODUCT (no productId: the step sets it), its traderComments is
    "Sample Trade <trade ID>" (the user: the booked trade's Comment names the old trade its values come from), and the
    old trade's dates as they are (the user)."""
    name = product[len(E2E):].lower().replace("_", "-") + ".json"
    file = folder / "trade-creation" / name
    base = file if file.is_file() else e2e / E2E_PRODUCTS / name if e2e else None
    old = read_json(base) if base and base.is_file() else None
    old = old if isinstance(old, dict) else {}
    value = merged(old.get("request") or {}, request)
    if isinstance(value.setdefault("basic", {}), dict):
        for gone in NOT_SENT_BY_PRODUCT:
            value["basic"].pop(gone, None)
        value["basic"]["traderComments"] = f"Sample Trade {trade_id}"   # names the old trade it copies
    new = {**{k: v for k, v in old.items() if k != "request"}, "request": value}
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(json.dumps(new, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return file


def committed_cases(source: Path, catalog: Path | None) -> list:
    """The "cases" of every committed version of catalog (oreo-e2e's), newest first (git: placeholders only, as a
    commit holds no SIT value; the latest holds none), else of catalog when it is not source; none when neither."""
    if catalog is None:
        return []
    folder = str(catalog.parent)
    run = lambda *args: subprocess.run(["git", "-C", folder, *args], capture_output=True, text=True,
                                       encoding="utf-8", timeout=30)
    try:
        log = run("log", "--format=%H", "--", catalog.name)
        if log.returncode == 0 and log.stdout.split():
            versions = []
            for rev in log.stdout.split():
                shown = run("show", f"{rev}:./{catalog.name}")
                try:
                    versions.append((json.loads(shown.stdout) or {}).get("cases") or {})
                except ValueError:
                    pass                                  # not there at that path, or not JSON then
            return versions
    except (OSError, subprocess.SubprocessError):
        pass
    if catalog.is_file() and catalog.resolve() != source.resolve():
        return [(read_json(catalog) or {}).get("cases") or {}]
    return []


def unknown_part(value, known: list):
    """value without what any of known has in the same place, objects compared key by key: a committed catalog's
    placeholder never becomes a SIT value; None when nothing is left."""
    if any(value == other for other in known):
        return None
    if isinstance(value, dict):
        kept = {}
        for key, part in value.items():
            part = unknown_part(part, [other[key] for other in known if isinstance(other, dict) and key in other])
            if part is not None or value[key] is None:
                kept[key] = part
        return kept or None
    return value


def import_cases(source: Path, folder: Path, catalog: Path | None, book_hold: bool = False) -> int:
    """Writes a case file per case of the "cases" of source (a catalog, cases.local.json, an earlier cases.json):
    its request and eventRequest unless a committed catalog had them (placeholders), their portfolios OREO's
    (with_oreo_portfolios), a hold case's with book_hold (write_case); the number written."""
    data = read_json(source)
    cases = data.get("cases") if isinstance(data, dict) else None
    if not isinstance(cases, dict):
        raise ValueError(f"{source}: no \"cases\" object")
    committed = committed_cases(source, catalog)
    written = 0
    for case, entry in cases.items():
        if case.startswith("_") or not isinstance(entry, dict):
            continue
        if not CASE.match(case):
            print(f"skipped {case}: not a seed case ID")
            continue
        known = [version.get(case) or {} for version in committed]
        latest = known[0] if known else {}
        for key in ("dat", "setup"):
            if entry.get(key) != latest.get(key):
                print(f"note    {case}: its {key} {entry.get(key)!r} stays in the catalog (a case file holds none)")
        request, event_request = (with_oreo_portfolios(unknown_part(entry[k], [placeholder[k] for placeholder in known
                                                                               if k in placeholder]), case)
                                  if k in entry else None for k in ("request", "eventRequest"))
        if request or event_request:
            print(f"wrote   {write_case(folder, case, None, request, event_request, book_hold).name}")
            written += 1
    return written


def cell(value):
    """A report cell: an object, a list or a boolean as JSON, none as empty."""
    return json.dumps(value, ensure_ascii=False) if isinstance(value, (dict, list, bool)) else (
        "" if value is None else value)


def legacy_of(folder: Path, trade_id: str, packages: dict[str, list[dict]], case: str = "") -> Legacy:
    """The fetched trade trade_id of folder, from case's file when there is one (cases sharing a Sample Trade have a
    file each, of the same trade), else from another of the trade's files."""
    files = sorted(trade_files(folder, trade_id), key=lambda f: f.name != file_name(trade_id, case))
    fetched = read_json(files[0]) if files else None
    if not isinstance(fetched, dict):
        raise LookupError(f"not fetched: no {trade_id}.json or <case ID>_{trade_id}.json in {folder}"
                          " (legacy_trade_fetch.py first)")
    return Legacy(trade_id, fetched, packages)


def with_fetched_cases(folder: Path, trades: list[tuple[str, str]]) -> list[tuple[str, str]]:
    """trades, a trade given with no case once for each case its files in folder name (a Sample Trade several cases
    share has a file each), else as it is."""
    out = []
    for trade_id, case in trades:
        named = [] if case else [f.stem[:-len(trade_id) - 1] for f in trade_files(folder, trade_id)
                                 if f.stem != trade_id]
        out += [(trade_id, c) for c in named] or [(trade_id, case)]
    return list(dict.fromkeys(out))


def replaced_payloads(out: Path, trade_id: str, case: str) -> list[Path]:
    """The payloads in out that the trade's payload for case replaces: with a case, the trade's of no case (the name
    of an earlier run) and the case's of another trade (its Sample Trade changed); with none, the trade's of any
    case. The payloads of the trade's other cases stay: cases may share a Sample Trade."""
    name = file_name(trade_id, case)
    if not case:
        return [f for f in trade_files(out, trade_id) if f.name != name]
    found = [out / file_name(trade_id, "")] + list(out.glob(f"{case}_*.json"))
    return [f for f in found if f.is_file() and f.name != name]


def fetched_trades(folder: Path) -> list[tuple[str, str]]:
    """(trade ID, case ID or "") of every trade fetched in folder, in the files' order."""
    out = []
    for file in sorted(folder.glob("*.json")):
        fetched = read_json(file)
        if isinstance(fetched, dict) and fetched.get("tradeId"):
            out.append((str(fetched["tradeId"]), str(fetched.get("case") or "")))
    return out


# ── Check: what the rules find nothing for ──────────────────────────────────────────────────────────────────────────

def gaps_of(rows: list[list]) -> list[dict]:
    """The rows of one trade the rules found nothing usable for: a rule's field missing, invalid or a warning (gap: the
    field, or the label of a rule with none), and a user-defined tag no rule or label reads (gap: tag:<name>). A rule
    decided open (no source) or the booking's is not a gap."""
    out = []
    for field, label, _, legacy, sources, status, note in rows:
        if status == "open" and note == UNLABELLED:
            gap = sources
        elif status in GAPS:
            gap = field or label
        else:
            continue
        out.append({"gap": gap, "status": status, "label": label, "legacy": legacy, "from": sources, "note": note})
    return out


def read_known(file: Path) -> list[dict]:
    """The "known" entries of file (none when there is no file)."""
    if not file.is_file():
        return []
    data = read_json(file)
    entries = data.get("known") if isinstance(data, dict) else None
    if not isinstance(entries, list):
        raise ValueError(f"{file}: not JSON with a \"known\" list")
    for i, entry in enumerate(entries):
        if not isinstance(entry, dict) or not entry.get("gap") or not str(entry.get("why") or "").strip():
            raise ValueError(f"{file}: known[{i}] needs a gap and its why")
        if set(entry) - KNOWN_KEYS:
            raise ValueError(f"{file}: known[{i}] has {', '.join(sorted(set(entry) - KNOWN_KEYS))}; its keys are"
                             f" {', '.join(sorted(KNOWN_KEYS))}")
    return entries


def is_known(entry: dict, gap: dict, t: Legacy, case: str) -> bool:
    """entry covers gap of trade t: the same gap, and each condition the entry gives holds (one value or a list)."""
    def among(value, wanted) -> bool:
        return wanted is None or str(value) in [str(w) for w in (wanted if isinstance(wanted, list) else [wanted])]
    return (entry["gap"] == gap["gap"] and among(gap["status"], entry.get("status")) and among(case, entry.get("case"))
            and among(t.main.get("tradeType") or "", entry.get("tradeType"))
            and (entry.get("package") is None or entry["package"] == bool(t.package_id))
            and ("legacy" not in entry or str(gap["legacy"]) == str(entry["legacy"])))


def check(folder: Path, out: Path, known_file: Path, trades: list[tuple[str, str]],
          packages: dict[str, list[dict]]) -> int:
    """Each trade through the rules, writing nothing but out/check.csv: prints the gaps by field, the new ones (no
    entry of known_file covers them) first. 1 when a gap is new or a trade failed."""
    known = read_known(known_file)
    used = [0] * len(known)
    groups: dict[tuple, list[tuple[str, str]]] = {}     # (new, status, gap, why) -> (the trade, what it shows)
    checked, failed = 0, 0
    out.mkdir(parents=True, exist_ok=True)
    with open(out / "check.csv", "w", newline="", encoding="utf-8-sig") as f:
        report = csv.writer(f)
        report.writerow(CHECK_COLUMNS)
        for trade_id, case in trades:
            try:
                legacy = legacy_of(folder, trade_id, packages, case)
                _, rows = rows_of(legacy)
            except LookupError as e:
                failed += 1
                report.writerow([trade_id, case, "", "", "", "error", "", "", "", str(e), ""])
                print(f"failed  {trade_id}: {e}")
                continue
            checked += 1
            case = case or legacy.case
            for gap in gaps_of(rows):
                hit = next((i for i, entry in enumerate(known) if is_known(entry, gap, legacy, case)), None)
                why = known[hit]["why"] if hit is not None else ""
                if hit is not None:
                    used[hit] += 1
                report.writerow([trade_id, case, legacy.package_id, legacy.main.get("tradeType") or "", gap["gap"],
                                 gap["status"], gap["label"], cell(gap["legacy"]), gap["from"], gap["note"], why])
                shows = f"not in {gap['from']}" if gap["status"] == "missing" else gap["note"]
                groups.setdefault((hit is None, gap["status"], gap["gap"], why), []).append(
                    (f"{trade_id} ({case})" if case else trade_id, shows))
    new = {k: v for k, v in groups.items() if k[0]}
    seen = {k: v for k, v in groups.items() if not k[0]}
    print(f"checked {checked} trade(s) of {folder}: {sum(len(v) for v in new.values())} new gap(s) in {len(new)}"
          f" field(s), {sum(len(v) for v in seen.values())} known; {out / 'check.csv'}"
          + (f"; {failed} failed" if failed else ""))
    if new:
        print(f"\nnew: no entry of {known_file.name} covers them")
    for (_, status, gap, _), found in sorted(new.items(), key=lambda kv: (kv[0][2], kv[0][1])):
        shows = list(dict.fromkeys(s for _, s in found))
        every = "; every trade: is the rule's source right?" if len(found) == checked > 1 else ""
        print(f"  {status:<8} {gap:<24} {len(found):>3} of {checked}  {shows[0]}"
              + (f" (+{len(shows) - 1} other)" if len(shows) > 1 else "") + every)
        print(f"           {', '.join(t for t, _ in found[:3])}{' ...' if len(found) > 3 else ''}")
    if seen:
        print("\nknown")
    for (_, status, gap, why), found in sorted(seen.items(), key=lambda kv: (kv[0][2], kv[0][1])):
        print(f"  {status:<8} {gap:<24} {len(found):>3} of {checked}  {why}")
    unused = [entry for entry, n in zip(known, used) if not n]
    if unused:
        print(f"\nnot met in these trades ({known_file.name}): "
              + "; ".join(f"{e['gap']} ({e['why']})" for e in unused))
    if new:
        print(f"\nAn expected one goes into {known_file.name} with its why, narrowed by status, case, tradeType,"
              " package or legacy:")
        for status, gap in sorted({(k[1], k[2]) for k in new}):
            print("  " + json.dumps({"gap": gap, "status": status, "why": "..."}))
    return 1 if new or failed else 0


def rules_table() -> str:
    lines = ["| `basic.` | Page | Old system (field, `tag:` name) | Status | Note |", "|---|---|---|---|---|"]
    for field, label, source, convert, status, note in RULES:
        where = (" \\| ".join(f"`{s}`" for s in source) if isinstance(source, list)
                 else (source.__doc__ or "").strip().replace("|", "\\|") if callable(source) else "")
        lines.append(f"| {f'`{field}`' if field else '(none)'} | {label} | {where} | {status or 'rule'} | {note} |")
    lines.append(f"| `udf[]` | Advanced UDF: {', '.join(UDF_LABELS)} | the tag of the same label | to confirm | "
                 "key: the tag's name, type Date or Text: OREO's to confirm |")
    return "\n".join(lines)


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    p.add_argument("trades", nargs="*", help="trade IDs (or <case ID>=<trade ID>)")
    p.add_argument("--file", type=Path, help="the trades file of legacy_trade_fetch.py")
    p.add_argument("--dir", type=Path, default=RESPONSES, help=f"where the fetch wrote (default {RESPONSES})")
    p.add_argument("--out", type=Path, default=PAYLOADS, help=f"where the payloads go (default {PAYLOADS})")
    enclosing = ENCLOSING if (ENCLOSING / E2E_SEED / "catalog.json").is_file() else None
    p.add_argument("--e2e", type=Path, default=enclosing,
                   help="an oreo-e2e checkout, whose committed catalog --from-cases reads (default: the checkout"
                        " this folder is in, if any)")
    p.add_argument("--cases", type=Path, default=CASES, help=f"where each case's <case ID>.json goes (default"
                                                             f" {CASES})")
    p.add_argument("--products", type=Path, default=PRODUCTS, help="where each E2E product's trade-creation/"
                                                                   f"<composition>.json goes (default {PRODUCTS})")
    p.add_argument("--from-cases", type=Path, help="write the case files from the \"cases\" of this file (a catalog,"
                                                   " cases.local.json, an earlier cases.json) and stop")
    p.add_argument("--book-hold", action="store_true", help="the case files written are hold cases': each gets"
                                                            f" basic.{BOOK_HOLD} true (without it, none: an earlier"
                                                            " run's goes); an E2E product's file never does")
    p.add_argument("--portfolios", type=Path, help="the seed Excel (.xlsx, or its sheet as CSV): its sheet with an"
                                                   " \"Oreo port\" column maps each old system's portfolio (the column"
                                                   " before) to OREO's")
    p.add_argument("--rules", action="store_true", help="print the rules as a Markdown table and stop")
    p.add_argument("--check", action="store_true", help="put the trades given (none: every trade fetched in --dir)"
                                                        " through the rules and list what they find nothing for, the"
                                                        " known gaps (--known) apart; writes only <out>/check.csv")
    p.add_argument("--known", type=Path, default=KNOWN, help=f"the known gaps of --check (default {KNOWN.name}"
                                                             " beside this script)")
    args = p.parse_args()
    sys.stdout.reconfigure(errors="replace")
    if args.rules:
        print(rules_table())
        return 0
    if args.check:
        try:
            trades = (with_fetched_cases(args.dir, read_trades(args.file, args.trades)) if args.file or args.trades
                      else fetched_trades(args.dir))
        except (OSError, ValueError) as e:
            p.error(str(e))
        if not trades:
            p.error(f"no trade: none given and none fetched in {args.dir}")
        packages, fetched_with = fetched_packages(args.dir)
        given = {trade for trade, _ in trades}
        trades = [(trade, case) for trade, case in trades     # a package fetched with a trade given: its payload
                  if not (fetched_with.get(trade) in given and fetched_with[trade] != trade)]
        try:
            return check(args.dir, args.out, args.known, trades, packages)
        except ValueError as e:
            p.error(str(e))
    catalog = None
    if args.e2e:
        catalog = args.e2e / E2E_SEED / "catalog.json"
        if not catalog.is_file():
            p.error(f"--e2e {args.e2e}: not an oreo-e2e checkout (no {E2E_SEED / 'catalog.json'})")
    to_book = (f"copy them into {args.e2e / E2E_SEED / 'cases'}" if args.e2e
               else f"copy them into an oreo-e2e checkout's {E2E_SEED / 'cases'}") + " to book them"
    if not args.portfolios:
        p.error("no portfolio map: give --portfolios <the seed Excel>; a case file gets OREO's portfolios only")
    if args.portfolios:
        try:
            sheet, mapping = portfolio_map(args.portfolios)
        except (OSError, KeyError, ValueError, zipfile.BadZipFile, ET.ParseError) as e:
            p.error(f"{args.portfolios}: {e}" + (" (an .xlsx its label encrypts cannot be read: save the sheet as"
                                                 " CSV)" if isinstance(e, zipfile.BadZipFile) else ""))
        PORTFOLIOS.update(mapping)
        print(f"read    {len(mapping)} portfolio(s) of sheet {sheet} of {args.portfolios.name}")
        for old, found in mapping.items():
            given = list(dict.fromkeys(port for port in found if port))
            if len(given) != 1:
                print(f"warning the portfolio map gives {old} {' and '.join(given) or 'no OREO portfolio'}: null in"
                      " a case file while it does")
    if args.from_cases:
        try:
            written = import_cases(args.from_cases, args.cases, catalog, args.book_hold)
            print(f"{args.cases}: {written} case file(s) written: {to_book}")
        except (OSError, ValueError) as e:
            p.error(str(e))
        return 0
    try:
        trades = with_fetched_cases(args.dir, read_trades(args.file, args.trades))
    except (OSError, ValueError) as e:
        p.error(str(e))
    if not trades:
        p.error("no trade ID: give some, or --file")
    out = args.out
    out.mkdir(parents=True, exist_ok=True)
    packages, fetched_with = fetched_packages(args.dir)
    given = {trade for trade, _ in trades}
    failed, counts, with_case, products = 0, {}, 0, 0
    with open(out / "report.csv", "w", newline="", encoding="utf-8-sig") as f:
        report = csv.writer(f)
        report.writerow(COLUMNS)
        for trade_id, case in trades:
            if fetched_with.get(trade_id) in given and fetched_with[trade_id] != trade_id:
                print(f"skipped {trade_id}: the package of {fetched_with[trade_id]}, whose payload it is")
                continue
            try:
                legacy = legacy_of(args.dir, trade_id, packages, case)
                payload, rows = rows_of(legacy)
            except LookupError as e:
                failed += 1
                report.writerow([trade_id, case, "", "", "", "", "", "", "error", str(e)])
                print(f"failed  {trade_id}: {e}")
                continue
            case = case or legacy.case
            for row in rows:
                report.writerow([trade_id, case, legacy.package_id, *map(cell, row)])
                counts[row[5]] = counts.get(row[5], 0) + 1
            if legacy.notes:
                report.writerow([trade_id, case, legacy.package_id, "", "", "", "", "", "note", "; ".join(legacy.notes)])
            name = file_name(trade_id, case)
            for other in replaced_payloads(out, trade_id, case):   # an earlier name, the case's former trade
                other.unlink()
            (out / name).write_text(json.dumps(payload, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
            if case.startswith(E2E):
                request = with_oreo_portfolios(payload, case)    # the payload keeps the old system's
                file = write_product(args.products, args.e2e, case, request, trade_id)
                print(f"wrote   {file.relative_to(args.products)}")
                products += 1
            elif case:
                request = payload
                if case.startswith(STEP_IN) and "udf" in payload["basic"]:
                    request = {"basic": {k: v for k, v in payload["basic"].items() if k != "udf"}}
                    print(f"note    {case}: a step-in case, its udf left out of its case file (it would replace"
                          " its variant's)")
                request = with_oreo_portfolios(request, case)    # the payload keeps the old system's
                print(f"wrote   {write_case(args.cases, case, trade_id, request, book_hold=args.book_hold).name}")
                with_case += 1
            sent = sum(1 for r in rows if r[5] in SENT and r[2] is not None)
            print(f"wrote   {name}  {sent} field(s) sent"
                  + (f", package {legacy.package_id} of {len(legacy.legs)} legs" if legacy.package_id else ""))
            for field, _, value, old, *_ in (r for r in rows if r[5] == "warning"):
                print(f"warning {trade_id}: {field} sent {json.dumps(value)}, the old trade has {old}: match it?")
    print(f"\n{out}: report.csv " + ", ".join(f"{n} {s}" for s, n in sorted(counts.items()))
          + (f"; {with_case} case file(s) in {args.cases}: {to_book}" if with_case else "")
          + (f"; {products} E2E product file(s) in {args.products / 'trade-creation'}: copy them into "
             + (str(args.e2e / E2E_PRODUCTS) if args.e2e else f"an oreo-e2e checkout's {E2E_PRODUCTS}")
             if products else "")
          + (f"; {failed} failed" if failed else ""))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
