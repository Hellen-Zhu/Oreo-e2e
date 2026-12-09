"""Print the trades Stella booked for OREO trades: their Stella trade IDs, legs and back-to-back package.

For each OREO trade ID, GET <rest.base.url>/stella/request-messages?tradeId=<trade ID> as the maker: the read the SIT
seed makes once a trade is live (TradeApiClient.stellaTrades, docs/sit-seed.md), with the same headers (X-User-Id,
a new X-Request-Id) and the same reading of the answer. Each identifier of Stella's acknowledgements
(data[].ack_history[].payload.identifiers[]) with a trade_id is a trade Stella booked, once, in the answer's order;
one whose success is false is not, and goes to stderr. For trades the seed did not book (by hand, in the UI) or
booked before it read Stella:

    python stella_trades.py TRD-0001 TRD-0002
    python stella_trades.py --file stella-trades.txt
    python stella_trades.py

A trades file holds OREO trade IDs, one per line or several separated by commas or spaces; # starts a comment. With
no trade ID and no --file, stella-trades.txt beside this script is read. It is not trades.txt, the Sample Trades of
the old system (README.md); .gitignore keeps both out of a commit. Prints a line per trade, then Stella's trade IDs
joined by commas and as a query of Kibana's Discover, as the seed report does.

Writes a row per trade to stella-trades.csv beside this script (--csv <file> for another; git-ignored, rewritten by
each run, a row as soon as its trade is read), with the Stella columns of the seed report's CSV: tradeId, then
stellaTradeIds, stellaLegs and stellaPackageIds, joined by commas (a package once), and stellaError when the read
failed; then kibanaQuery, its Stella trade IDs as the query of Kibana's Discover. A trade Stella has not acknowledged
has none of them.

rest.base.url and oreo.user.maker.email are read as the suite reads them, from the oreo-e2e checkout this folder is
in (--e2e <checkout> for another): its src/test/resources/genie.properties, then the environment's file over it,
sit.properties (--env <env> for <env>.properties, --properties <file> for another); --url and --user win over all.
A 429 is retried after its Retry-After (else 1, 2, 4 seconds), three times.
Python 3.9 or later, nothing to install. Exits 1 when a trade's read failed, 2 on a usage or settings error.
"""
from __future__ import annotations

import argparse
import csv
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path
from typing import NamedTuple

HERE = Path(__file__).resolve().parent
ENCLOSING = HERE.parent                                   # the oreo-e2e checkout this folder is in, when it is one
E2E_RESOURCES = Path("src") / "test" / "resources"        # an oreo-e2e checkout's genie.properties and <env>.properties
TRADES = HERE / "stella-trades.txt"                       # the OREO trade IDs to look up, by default; git-ignored
CSV = HERE / "stella-trades.csv"                          # what was found, a row per trade, by default; git-ignored
# The CSV's columns: the trade ID, the Stella columns of oreo-e2e's seed report (SeedReport.STELLA_COLUMNS), and the
# trade's query of Kibana's Discover
CSV_COLUMNS = ["tradeId", "stellaTradeIds", "stellaLegs", "stellaPackageIds", "stellaError", "kibanaQuery"]
STELLA_MESSAGES_PATH = "/stella/request-messages"
USER_HEADER = "X-User-Id"
REQUEST_ID_HEADER = "X-Request-Id"
RETRIES = 3


class StellaTrade(NamedTuple):
    """A trade Stella booked for an OREO trade, as its acknowledgement names it (TradeApiClient.StellaTrade)."""
    trade_id: str
    leg: str
    package_id: str


def read_properties(path: Path) -> dict[str, str]:
    """The keys and values of a Java properties file: comments (# or !), continued lines (\\) and escapes read."""
    values: dict[str, str] = {}
    pending = ""
    for raw in path.read_text(encoding="utf-8", errors="replace").splitlines():
        line = pending + raw.lstrip()
        if not pending and (not line or line[0] in "#!"):
            continue
        if (len(line) - len(line.rstrip("\\"))) % 2 == 1:
            pending = line[:-1]
            continue
        pending = ""
        match = re.match(r"((?:\\.|[^\\=:\s])+)\s*(?:[=:]\s*|\s+|$)(.*)", line)
        if match:
            values[unescape(match.group(1))] = unescape(match.group(2)).strip()
    return values


def unescape(text: str) -> str:
    text = re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m.group(1), 16)), text)
    return re.sub(r"\\(.)", lambda m: {"t": "\t", "n": "\n", "r": "\r", "f": "\f"}.get(m.group(1), m.group(1)), text)


def settings(args: argparse.Namespace) -> tuple[str, str]:
    """The API's base URL and the maker's e-mail: --url and --user, else the properties files.

    :raises ValueError: when a file or a value is missing, or a value is still the placeholder (<host>)
    """
    files = [args.e2e / E2E_RESOURCES / "genie.properties"] if args.e2e else []
    if args.properties:
        files.append(Path(args.properties))
    elif args.e2e:
        files.append(args.e2e / E2E_RESOURCES / f"{args.env}.properties")
    values: dict[str, str] = {}
    if not args.url or not args.user:
        if not files:
            raise ValueError("this folder is in no oreo-e2e checkout: pass --e2e <checkout>, --properties <file>,"
                             " or --url and --user")
        for path in files:
            if not path.is_file():
                raise ValueError(f"no {path}: pass --env, --e2e, --properties, or --url and --user")
            values.update(read_properties(path))
    url = args.url or values.get("rest.base.url", "")
    user = args.user or values.get("oreo.user.maker.email", "")
    where = files[-1] if files else "a properties file"
    for name, value, option in (("rest.base.url", url, "--url"), ("oreo.user.maker.email", user, "--user")):
        if not value or "<" in value:
            raise ValueError(f"no {name} (found '{value}'): set it in {where} or pass {option}")
    return url.rstrip("/"), user


def trade_ids(args: argparse.Namespace) -> list[str]:
    """The trade IDs of the arguments, then of --file (TRADES when neither is given), each once, in order."""
    found = list(args.trade_ids)
    file = Path(args.file) if args.file else TRADES if not found and TRADES.is_file() else None
    if file:
        for line in file.read_text(encoding="utf-8-sig").splitlines():
            found.extend(re.split(r"[\s,]+", line.split("#", 1)[0]))
    return list(dict.fromkeys(t.strip() for t in found if t.strip()))


def stella_trades(answer: dict) -> list[StellaTrade]:
    """The trades the acknowledgements of an answer name, as TradeApiClient.stellaTrades(JsonNode) reads them."""
    out: list[StellaTrade] = []
    seen: set[str] = set()
    for message in answer.get("data") or []:
        for ack in message.get("ack_history") or []:
            for identifier in (ack.get("payload") or {}).get("identifiers") or []:
                stella_id = text(identifier.get("trade_id"))
                if not stella_id.strip():
                    continue
                if not booked(identifier.get("success")):
                    print(f"Stella did not book {stella_id} ({text(identifier.get('leg_classification'))}): "
                          f"{json.dumps(identifier)}", file=sys.stderr)
                elif stella_id not in seen:
                    seen.add(stella_id)
                    out.append(StellaTrade(stella_id, text(identifier.get("leg_classification")),
                                           text(identifier.get("btb_package_id"))))
    return out


def text(value: object) -> str:
    """A JSON value as Jackson's asText("") gives it: "" for null, a string as it is, a number or flag as written."""
    if value is None:
        return ""
    if isinstance(value, bool):
        return "true" if value else "false"
    return value if isinstance(value, str) else str(value)


def booked(success: object) -> bool:
    """Jackson's asBoolean(true): false only for false, 0 or the text "false"."""
    if isinstance(success, str):
        return success.strip() != "false"
    if isinstance(success, (bool, int, float)):
        return bool(success)
    return True


def read(base_url: str, user: str, trade_id: str, timeout: float) -> list[StellaTrade]:
    """The trades Stella booked for OREO trade {trade_id}, read as {user}; a 429 is retried RETRIES times."""
    url = f"{base_url}{STELLA_MESSAGES_PATH}?tradeId={urllib.parse.quote(trade_id, safe='')}"
    for attempt in range(RETRIES + 1):
        request = urllib.request.Request(url, headers={
            USER_HEADER: user, REQUEST_ID_HEADER: str(uuid.uuid4()),
            "Content-Type": "application/json", "Accept": "application/json"})
        try:
            with urllib.request.urlopen(request, timeout=timeout) as response:
                return stella_trades(json.loads(response.read().decode("utf-8") or "{}"))
        except urllib.error.HTTPError as e:
            if e.code == 429 and attempt < RETRIES:
                time.sleep(retry_after(e.headers.get("Retry-After"), 2 ** attempt))
                continue
            body = e.read().decode("utf-8", errors="replace").strip()
            raise RuntimeError(f"HTTP {e.code} {e.reason}" + (f": {body[:300]}" if body else "")) from None
        except urllib.error.URLError as e:
            raise RuntimeError(f"{url}: {e.reason}") from None
    raise AssertionError("unreachable")


def retry_after(header: str | None, default: float) -> float:
    try:
        return min(max(float(header), 0.0), 60.0) if header else default
    except ValueError:
        return default


def described(trades: list[StellaTrade]) -> str:
    """Trades for a line, as the seed's log has them: S1 (ReferenceLeg), S2 (BtbToRisk), package P1."""
    legs = ", ".join(t.trade_id + (f" ({t.leg})" if t.leg else "") for t in trades)
    return f"{legs}, package {trades[0].package_id}" if trades[0].package_id else legs


def kibana_query(stella_ids: list[str]) -> str:
    """Stella trade IDs as a query of Kibana's Discover, as the seed report copies them: Trade_Id : S1 or ..."""
    return " or ".join(f"Trade_Id : {s}" for s in stella_ids)


def csv_row(trade_id: str, trades: list[StellaTrade], error: str) -> list[str]:
    """A row of CSV_COLUMNS: the trades' fields joined by commas, as the seed report's are (a package once)."""
    ids = [t.trade_id for t in trades]
    packages = dict.fromkeys(t.package_id for t in trades if t.package_id)
    return [trade_id, ",".join(ids), ",".join(t.leg for t in trades), ",".join(packages), error, kibana_query(ids)]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Print the trades Stella booked for OREO trades.")
    parser.add_argument("trade_ids", nargs="*", metavar="TRADE_ID", help="OREO trade IDs")
    parser.add_argument("--file", help="a file of trade IDs: one per line, or separated by commas or spaces"
                                       f" (default, with no trade ID: {TRADES.name} beside this script)")
    enclosing = ENCLOSING if (ENCLOSING / E2E_RESOURCES / "genie.properties").is_file() else None
    parser.add_argument("--e2e", type=Path, default=enclosing,
                        help="the oreo-e2e checkout whose properties to read (default: the one this folder is in)")
    parser.add_argument("--env", default="sit", help="read src/test/resources/<env>.properties (default: sit)")
    parser.add_argument("--properties", help="the environment's properties file, in place of --env's")
    parser.add_argument("--url", help="the API's base URL, rest.base.url (e.g. http://<host>:<port>/api/v1)")
    parser.add_argument("--user", help="the X-User-Id, oreo.user.maker.email")
    parser.add_argument("--csv", type=Path, default=CSV, help=f"where the rows go (default: {CSV.name} beside this"
                                                               " script)")
    parser.add_argument("--timeout", type=float, default=30.0, help="seconds per request (default: 30)")
    args = parser.parse_args(argv)

    try:
        ids = trade_ids(args)
        base_url, user = settings(args)
    except (OSError, ValueError) as e:
        parser.error(str(e))
    if not ids:
        parser.error(f"no trade ID: give them as arguments, with --file, or in {TRADES.name} beside this script")

    width = max(len(t) for t in ids)
    stella_ids: list[str] = []
    failed = 0
    try:
        args.csv.parent.mkdir(parents=True, exist_ok=True)
        out = args.csv.open("w", newline="", encoding="utf-8")
    except OSError as e:
        parser.error(f"--csv {args.csv}: {e}")
    with out:
        rows = csv.writer(out)
        rows.writerow(CSV_COLUMNS)
        for trade_id in ids:
            trades: list[StellaTrade] = []
            try:
                trades = read(base_url, user, trade_id, args.timeout)
            except Exception as e:  # noqa: BLE001 - a trade's read failing is a line, not the end of the run
                failed += 1
                error = str(e)
                line = f"could not be read: {error}"
            else:
                error = ""
                line = described(trades) if trades else "not acknowledged by Stella yet"
                for trade in trades:
                    if trade.trade_id not in stella_ids:
                        stella_ids.append(trade.trade_id)
            print(f"{trade_id.ljust(width)}  {line}", flush=True)
            rows.writerow(csv_row(trade_id, trades, error))
            out.flush()

    print()
    print(f"Stella trade IDs ({len(stella_ids)}): {','.join(stella_ids) or 'none'}")
    if stella_ids:
        print("Kibana: " + kibana_query(stella_ids))
    print(f"Wrote {args.csv}")
    if failed:
        print(f"{failed} of {len(ids)} trades could not be read", file=sys.stderr)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
