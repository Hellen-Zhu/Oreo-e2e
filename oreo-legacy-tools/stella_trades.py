"""Print the trades Stella booked for OREO trades: their Stella trade IDs, legs and back-to-back package.

For each OREO trade ID, GET <STELLA_MESSAGES_URL>?tradeId=<trade ID> as STELLA_USER_ID: the read oreo-e2e's SIT seed
makes once a trade is live (its TradeApiClient.stellaTrades), with the same headers (X-User-Id, a new X-Request-Id)
and the same reading of the answer. Each identifier of Stella's acknowledgements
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
has none of them. An ID cell starting with a digit is written ="<IDs>", so that Excel shows it as it is, not as a
number in scientific notation (9.08E+09).

Fill STELLA_MESSAGES_URL and STELLA_USER_ID in stella-trades.local.properties beside this script (--config names
another file), a <key>=<value> line each: the URL of OREO's GET .../stella/request-messages, without ?tradeId= (as
Bruno calls it), and the e-mail the requests are made as (the seed's is the maker's). The first run copies it from
stella-trades.local.properties.example (committed), whose values are <placeholders>. It holds an environment address:
the file is git-ignored (*.local.properties) and the script holds no value. A key left empty, or still a placeholder,
is read from the environment variable of its name; --url and --user win over both.
A 429 is retried after its Retry-After (else 1, 2, 4 seconds), three times.
Python 3.9 or later, nothing to install. Exits 1 when a trade's read failed, 2 on a usage or settings error.
"""
from __future__ import annotations

import argparse
import csv
import json
import os
import re
import shutil
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path
from typing import NamedTuple

HERE = Path(__file__).resolve().parent
CONFIG = HERE / "stella-trades.local.properties"          # the URL and the user; git-ignored
# CONFIG with <placeholders>, committed: the first run copies it to CONFIG
EXAMPLE = HERE / "stella-trades.local.properties.example"
PLACEHOLDER = re.compile(r"<[^<>]*>")                     # a value of EXAMPLE still to fill in
TRADES = HERE / "stella-trades.txt"                       # the OREO trade IDs to look up, by default; git-ignored
CSV = HERE / "stella-trades.csv"                          # what was found, a row per trade, by default; git-ignored
# The CSV's columns: the trade ID, the Stella columns of oreo-e2e's seed report (SeedReport.STELLA_COLUMNS), and the
# trade's query of Kibana's Discover
CSV_COLUMNS = ["tradeId", "stellaTradeIds", "stellaLegs", "stellaPackageIds", "stellaError", "kibanaQuery"]
URL_ENV = "STELLA_MESSAGES_URL"
USER_ENV = "STELLA_USER_ID"
SETTINGS = {URL_ENV: "the URL of OREO's GET .../stella/request-messages, without ?tradeId= (as Bruno calls it)",
            USER_ENV: "the X-User-Id header: the e-mail the requests are made as (the seed's is the maker's)"}
USER_HEADER = "X-User-Id"
REQUEST_ID_HEADER = "X-Request-Id"
RETRIES = 3


class StellaTrade(NamedTuple):
    """A trade Stella booked for an OREO trade, as its acknowledgement names it (TradeApiClient.StellaTrade)."""
    trade_id: str
    leg: str
    package_id: str


def read_config(file: Path) -> dict[str, str]:
    """The settings of file, a KEY=value line each (# starts a comment line, quotes around a value are dropped);
    none when it does not exist."""
    if not file.is_file():
        return {}
    settings = {}
    for n, line in enumerate(file.read_text(encoding="utf-8-sig").splitlines(), 1):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        name, sep, value = line.partition("=")
        if not sep or name.strip() not in SETTINGS:
            raise ValueError(f"{file}, line {n}: not <key>=<value> with a key of {', '.join(SETTINGS)}")
        value = value.strip()
        if len(value) > 1 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        settings[name.strip()] = value.strip()
    return settings


def write_config(file: Path) -> None:
    """file as EXAMPLE, its values placeholders to fill in (nothing when EXAMPLE is missing)."""
    if EXAMPLE.is_file():
        file.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(EXAMPLE, file)


def filled(value: str | None) -> str:
    """value, or "" while it is empty or still has a <placeholder> of EXAMPLE."""
    value = (value or "").strip()
    return "" if PLACEHOLDER.search(value) else value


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


def read(messages_url: str, user: str, trade_id: str, timeout: float) -> list[StellaTrade]:
    """The trades Stella booked for OREO trade {trade_id}, read as {user}; a 429 is retried RETRIES times."""
    url = f"{messages_url}{'&' if '?' in messages_url else '?'}tradeId={urllib.parse.quote(trade_id, safe='')}"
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
            raise RuntimeError(f"HTTP {e.code} {e.reason} from {url}" + (f": {body[:300]}" if body else "")) from None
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
    """A row of CSV_COLUMNS: the trades' fields joined by commas, as the seed report's are (a package once); the IDs
    as Excel keeps them (excel_text)."""
    ids = [t.trade_id for t in trades]
    packages = dict.fromkeys(t.package_id for t in trades if t.package_id)
    return [excel_text(trade_id), excel_text(",".join(ids)), ",".join(t.leg for t in trades),
            excel_text(",".join(packages)), error, kibana_query(ids)]


def excel_text(value: str) -> str:
    """An ID cell as Excel keeps it when it opens the CSV: one starting with a digit (or + - .) as ="<value>", which
    Excel shows, and copies, as the text itself; as it is, Excel would read it as a number (9.08E+09, the digits past
    the 15th lost) or a date."""
    return f'="{value}"' if value and value[0] in "0123456789+-." and '"' not in value else value


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Print the trades Stella booked for OREO trades.")
    parser.add_argument("trade_ids", nargs="*", metavar="TRADE_ID", help="OREO trade IDs")
    parser.add_argument("--file", help="a file of trade IDs: one per line, or separated by commas or spaces"
                                       f" (default, with no trade ID: {TRADES.name} beside this script)")
    parser.add_argument("--url", help=f"the URL of .../stella/request-messages (else {URL_ENV} of the settings or of"
                                      " the environment)")
    parser.add_argument("--user", help=f"the X-User-Id (else {USER_ENV} of the settings or of the environment)")
    parser.add_argument("--config", type=Path, default=CONFIG,
                        help=f"the URL and the user, {', '.join(SETTINGS)}=<value> lines (default: {CONFIG.name}"
                             f" beside this script, git-ignored; copied from {EXAMPLE.name} when missing)")
    parser.add_argument("--csv", type=Path, default=CSV, help=f"where the rows go (default: {CSV.name} beside this"
                                                               " script)")
    parser.add_argument("--timeout", type=float, default=30.0, help="seconds per request (default: 30)")
    args = parser.parse_args(argv)

    try:
        config = read_config(args.config)
        ids = trade_ids(args)
    except (OSError, ValueError) as e:
        parser.error(str(e))
    setting = lambda name: filled(config.get(name)) or filled(os.environ.get(name))
    url, user = (filled(args.url) or setting(URL_ENV)).rstrip("/"), filled(args.user) or setting(USER_ENV)
    empty = [name for name, value in ((URL_ENV, url), (USER_ENV, user)) if not value]
    if empty:
        if not args.config.exists():
            write_config(args.config)
        parser.error(f"fill in {', '.join(empty)} in {args.config} (the URL of .../stella/request-messages and the"
                     " X-User-Id e-mail), in place of its <placeholder>, or set them in the environment")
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
                trades = read(url, user, trade_id, args.timeout)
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
