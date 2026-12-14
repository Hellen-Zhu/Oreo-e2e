"""Fetch trades of the old system by trade ID, the seed's Sample Trades (README.md, "Values from the old system").

The seed books each case with the dat file of its Sample Trade (the Excel), a trade of the old system. For MO to
compare the two systems, the case also sends that trade's other values (portfolio, premium, ...). This script asks
the old system's trade query for each trade ID, as its blotter does, and keeps the responses:

  1. POST <url>, form field tradesQuery = the template with its tradeId set to the trade ID.
  2. When the trade is in a package (its packageId is set: a back-to-back trade's, or its own trade ID when it is
     the package's own trade), the same query by that packageId (set in the template in place of its tradeId): the
     package's own trade is the one a case takes its values from, and its legs give the portfolios. The response
     may hold several elements of one trade ID (its versions, its sub-trades, ...): they must agree on the
     packageId, and the note names the fields that tell them apart. A file of an earlier run that lacks its
     package's response is fetched again. With --single the trades given are single trades, never back-to-back:
     no package is queried, whatever their packageId, and their files say "single": true (a file of the other
     kind is fetched again).
  3. <out>/<case ID>_<trade ID>.json (<trade ID>.json for a trade with no case; a file of an earlier run is renamed
     so), a file per case of a trade several cases share: {"case" (when given), "tradeId", "packageId" (when
     queried), "single" (--single), "error" (when a response is not as expected), "note" (several elements of one
     trade), "fetchedAt",
     "trade": <response>, "package": <response> (when queried)}; fetch-log.csv beside it, a line per trade and
     case. --show prints each request and response, and writes them to <out>/api-log.txt.

legacy_trade_payload.py then turns the responses into the cases' request fields, offline, into seed-payloads/. The
responses go to seed-response/ beside this script (--out to change it): they hold real trades, and .gitignore keeps
every seed-response/ folder out of a commit. Keep legacy_trade_payload.py beside this script: it reads that folder.

Fill LEGACY_QUERY_URL, LEGACY_ACCESS_TOKEN and LEGACY_CSRF_TOKEN in legacy-fetch.local.properties beside this script
(the URL of one query of the old system's blotter, its accesstoken and x-csrf-token headers; the first run copies the
file from legacy-fetch.local.properties.example, committed, whose values are <placeholders>), then:

    python legacy_trade_fetch.py --template <tradesQuery.json> --file <trades.txt>
    python legacy_trade_fetch.py --template <tradesQuery.json> <trade ID> ...
    python legacy_trade_fetch.py --template <tradesQuery.json> --single --file <single trades.txt>

The file is git-ignored (*.local.properties) and the script holds no value: a new token is an edit of that file only,
and a pull never meets it. --config names another file. A key left empty, or still a placeholder, is read from the
environment variable of its name (PowerShell: $env:LEGACY_ACCESS_TOKEN = "..."); --url wins over the URL of both.
The template is the JSON of the tradesQuery form field of one query of the blotter (DevTools, Network, Payload), kept
beside this script (git-ignored): its userContext names the user. The script sets its tradeId (or packageId, where
the template has either), and its userContext.authToken.jwt to the access token; the headers user and authtype are
its authToken's userId and authenticationType.

The trades file is the one of cortex_dat_export.py: trade IDs, one per line or several separated by commas or spaces;
# starts a comment. A case ID first on a line (an argument <case ID>=<trade ID>) names the seed case of the line's
first trade, or the E2E product (E2E-<composition>: E2E-FX_TRF), which legacy_trade_payload.py needs; several cases
may name one trade, a line each. Each trade is fetched once, whatever the number of its cases, and each case gets a
file of the response; one already fetched is reused unless --force, one of its files has an error or is of the other
kind (single or not, --single) (then every file of the trade is written again), a case given later gets its file
without a fetch, and a case given to another trade leaves its earlier trade (whose response stays in its other cases'
files, else in <trade ID>.json); a file of another case of the trade stays. After the run, each back-to-back trade's
package ID is written into the trades file after the trade ID (SEED-TRADE-001,<trade ID>,<package ID>): the dat
export takes it as one more trade, and the next fetch skips it (a package ID given without a case, whose response is
in the file of a trade given). Python 3.9 or later, nothing to install.
"""
from __future__ import annotations

import argparse
import copy
import csv
import json
import os
import re
import shutil
import ssl
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from contextlib import nullcontext
from pathlib import Path

OUT = Path(__file__).resolve().parent / "seed-response"   # the responses, beside this script; git-ignored
CONFIG = Path(__file__).resolve().parent / "legacy-fetch.local.properties"   # the URL and tokens; git-ignored
EXAMPLE = CONFIG.with_name(CONFIG.name + ".example")     # CONFIG with <placeholders>, committed; the first run's CONFIG
PLACEHOLDER = re.compile(r"<[^<>]*>")                     # a value of EXAMPLE still to fill in
CASE = re.compile(r"^(SEED-[A-Z]+-[0-9]{3}|E2E-[A-Za-z0-9_]+)$")   # a seed case, or an E2E product: E2E-FX_TRF
TRADE_ID = re.compile(r"^[A-Za-z0-9_-]+$")
SEPARATORS = re.compile(r"[\s,;]+")
HEADERS = {"case", "tradeid", "trade"}
QUERY_KEYS = ("tradeId", "packageId")
TOKEN_ENV = "LEGACY_ACCESS_TOKEN"
CSRF_ENV = "LEGACY_CSRF_TOKEN"
URL_ENV = "LEGACY_QUERY_URL"
SETTINGS = {URL_ENV: "the trade query's URL (the --url of the curl)",
            TOKEN_ENV: "the accesstoken header; the script also sends it as the body's jwt",
            CSRF_ENV: "the x-csrf-token header"}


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


def read_trades(file: Path | None, args: list[str]) -> list[tuple[str, str]]:
    """(trade ID, case ID or "") of the trades file and of the arguments, in the order given: a trade once for each
    case that names it (several cases may share a Sample Trade), once with "" when none does; a case names one
    trade."""
    lines = []
    if file:
        lines += [line.split("#", 1)[0] for line in file.read_text(encoding="utf-8-sig").splitlines()]
    lines += [arg.replace("=", ",", 1) for arg in args]
    pairs: dict[tuple[str, str], None] = {}
    cases: dict[str, str] = {}
    for line in lines:
        cells = [c for c in SEPARATORS.split(line.strip()) if c]
        if not cells or cells[0].lower() in HEADERS:
            continue
        case = cells.pop(0) if CASE.match(cells[0]) else ""     # the case of the line's first trade
        if not cells or not all(TRADE_ID.match(c) and not CASE.match(c) for c in cells):
            raise ValueError(f"not [<case ID>,]<trade ID>[,<trade ID>...]: {line.strip()!r}")
        for trade, case in [(cells[0], case)] + [(c, "") for c in cells[1:]]:
            if case and cases.setdefault(case, trade) != trade:
                raise ValueError(f"{case} is given two trades: {cases[case]} and {trade}")
            pairs[(trade, case)] = None
    named = {trade for trade, case in pairs if case}
    return [(trade, case) for trade, case in pairs if case or trade not in named]


def add_packages(file: Path, packages: dict[str, str]) -> int:
    """Writes each trade's package ID (packages: by trade ID) after the trade ID in the trades file, when its line
    does not hold it yet, and aligns the comments again; the number of package IDs written."""
    rows, added = [], 0
    for line in file.read_text(encoding="utf-8-sig").splitlines():
        code, _, comment = line.partition("#")
        cells = [c for c in SEPARATORS.split(code.strip()) if c]
        new = []
        for c in cells:
            new.append(c)
            if packages.get(c) and packages[c] not in cells + new:
                new.append(packages[c])
                added += 1
        if not cells:
            rows.append((line, ""))                             # a comment or blank line, as it is
        else:
            rows.append(((",".join(new) if new != cells else code.rstrip()), "#" + comment if "#" in line else ""))
    if added:
        width = max((len(c) for c, comment in rows if comment), default=0) + 3
        file.write_text("\n".join(c.ljust(width) + comment if comment else c for c, comment in rows) + "\n",
                        encoding="utf-8")
    return added


def elements(response, trade_id: str) -> list[dict]:
    """The elements of the response (a list of trades, or one) whose tradeId is trade_id: one, or several of the
    same trade (its versions, its sub-trades, ...)."""
    trades = response if isinstance(response, list) else [response]
    found = [t for t in trades if isinstance(t, dict) and str(t.get("tradeId", "")) == trade_id]
    if not found:
        raise ValueError(f"no trade {trade_id} in the response of {len(trades)} element(s)")
    return found


def several(found: list[dict], trade_id: str) -> str:
    """A note on several elements of one trade: how many, and the fields whose values tell them apart."""
    keys = dict.fromkeys(k for t in found for k in t)
    fields = [k for k in keys if len({json.dumps(t.get(k), sort_keys=True) for t in found}) > 1]
    shown = ", ".join(fields[:8]) + (", ..." if len(fields) > 8 else "")
    return f"{len(found)} elements of trade {trade_id}, differing in {shown or 'nothing'}"


def query_body(template: dict, key: str, value: str) -> dict:
    """The template with key (tradeId or packageId) set to value, in the place of the one of the two it has."""
    body, placed = {}, False
    for k, v in copy.deepcopy(template).items():
        if k in QUERY_KEYS:
            if not placed:
                body[key], placed = value, True
            continue
        body[k] = v
    if not placed:
        body[key] = value
    return body


def with_case(fetched: dict, case: str) -> dict:
    """fetched with its case set to case ("" for none), first."""
    rest = {k: v for k, v in fetched.items() if k != "case"}
    return {"case": case, **rest} if case else rest


def read_fetched(file: Path) -> dict | None:
    try:
        fetched = json.loads(file.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    return fetched if isinstance(fetched, dict) else None


def without_package(fetched: dict, trade_id: str) -> bool:
    """Whether fetched is of a trade in a package and lacks the package's response: a package's own trade fetched
    before the fetch queried its package too. Such a file is fetched again; a single trade's (--single) never."""
    if fetched.get("single"):
        return False
    try:
        found = elements(fetched.get("trade"), trade_id)
    except ValueError:
        return False
    return "package" not in fetched and any(t.get("packageId") for t in found)


def file_name(trade_id: str, case: str) -> str:
    """A trade's file: <case ID>_<trade ID>.json, sorting by case; <trade ID>.json with no case."""
    return f"{case}_{trade_id}.json" if case else f"{trade_id}.json"


def trade_files(folder: Path, trade_id: str) -> list[Path]:
    """The files of trade_id in folder, under either name (file_name), the one with a case first."""
    found = [f for f in folder.glob(f"*{trade_id}.json") if f.stem == trade_id
             or (f.stem.endswith("_" + trade_id) and CASE.match(f.stem[:-len(trade_id) - 1]))]
    return sorted(found, key=lambda f: (f.stem == trade_id, f.name))


def save(out: Path, fetched: dict) -> Path:
    """Writes fetched to its file in out, named by its case and trade ID; with a case, the trade's file of no case
    (the name of an earlier run) goes. The files of the trade's other cases stay: cases may share a Sample Trade."""
    trade_id, case = str(fetched["tradeId"]), fetched.get("case", "")
    file = out / file_name(trade_id, case)
    file.write_text(json.dumps(fetched, indent=2, ensure_ascii=False), encoding="utf-8")
    bare = out / file_name(trade_id, "")
    if case and bare.is_file():
        bare.unlink()
    return file


def packages_of(out: Path, trades: list[tuple[str, str]]) -> dict[str, str]:
    """By package ID, the trade given whose file in out holds that package's response: the trades file lists the
    package ID too (for the dat export), and it needs no file of its own."""
    of: dict[str, str] = {}
    for trade_id, _ in trades:
        files = trade_files(out, trade_id)
        fetched = read_fetched(files[0]) if files else None
        package = str((fetched or {}).get("packageId") or "")
        if package and package != trade_id and "package" in fetched:
            of.setdefault(package, trade_id)
    return of


def move_cases(out: Path, trades: list[tuple[str, str]]) -> None:
    """Take from the files of out a case the trades given name for another trade: a case is in one file. The trade's
    response stays in the file of another of its cases, else in its file of no case."""
    given = {case: trade for trade, case in trades if case}
    for file in sorted(out.glob("*.json")):
        fetched = read_fetched(file)
        case = (fetched or {}).get("case")
        if case in given and fetched.get("tradeId") and str(fetched["tradeId"]) != given[case]:
            trade_id = str(fetched["tradeId"])
            if not [f for f in trade_files(out, trade_id) if f != file and f.stem != trade_id]:
                save(out, with_case(fetched, ""))               # its last case: the response stays, with no case
            file.unlink()
            print(f"moved   {case} from {trade_id} to {given[case]}")


def masked(secret: str) -> str:
    """A token as --show prints it: its first and last characters and its length."""
    return f"{secret[:6]}...{secret[-4:]} ({len(secret)} chars)" if len(secret) > 16 else f"*** ({len(secret)} chars)"


def pretty(text: str) -> str:
    """A response body as --show prints it: indented when it is JSON, else as it is."""
    try:
        return json.dumps(json.loads(text), indent=2, ensure_ascii=False)
    except ValueError:
        return text


class OldSystem:
    def __init__(self, url: str, template: dict, token: str, csrf: str, timeout: float, ca: Path | None) -> None:
        self.url, self.template, self.token, self.csrf, self.timeout = url, template, token, csrf, timeout
        self.context = ssl.create_default_context(cafile=str(ca) if ca else None)
        self.show = None                                    # with --show: prints a request or a response

    def query(self, key: str, value: str):
        """The response of the trade query by key (tradeId or packageId): the template, that key and its jwt set."""
        body = query_body(self.template, key, value)
        auth = (body.get("userContext") or {}).get("authToken")
        headers = {"accept": "application/json", "content-type": "application/x-www-form-urlencoded",
                   "accesstoken": self.token, "x-csrf-token": self.csrf}
        if isinstance(auth, dict):
            auth["jwt"] = self.token
            headers["user"] = str(auth.get("userId", ""))
            headers["authtype"] = str(auth.get("authenticationType", ""))
        data = urllib.parse.urlencode({"tradesQuery": json.dumps(body)}).encode("utf-8")
        request = urllib.request.Request(self.url, data=data, headers=headers, method="POST")
        if self.show:
            shown = copy.deepcopy(body)
            if isinstance(auth, dict):
                shown["userContext"]["authToken"]["jwt"] = masked(self.token)
            self.show(f"\n==== {key} {value}: POST {self.url}\n---- request headers\n"
                      + "\n".join(f"{k}: {masked(v) if k in ('accesstoken', 'x-csrf-token') else v}"
                                  for k, v in headers.items())
                      + "\n---- request body (form field tradesQuery)\n"
                      + json.dumps(shown, indent=2, ensure_ascii=False))
        try:
            with urllib.request.urlopen(request, timeout=self.timeout, context=self.context) as response:
                status, text = response.status, response.read().decode("utf-8", "replace")
        except urllib.error.HTTPError as e:
            status, text = e.code, e.read().decode("utf-8", "replace")
        except (urllib.error.URLError, TimeoutError) as e:
            if self.show:
                self.show(f"---- no response: {getattr(e, 'reason', e)}")
            raise RuntimeError(f"{key} {value}: no response: {getattr(e, 'reason', e)}") from None
        if self.show:
            self.show(f"---- response: HTTP {status}\n{pretty(text)}")
        if status >= 400:
            raise RuntimeError(f"{key} {value}: HTTP {status}: {text[:300]}")
        try:
            return json.loads(text)
        except json.JSONDecodeError:
            raise RuntimeError(f"{key} {value}: not JSON: {text[:300]}") from None

    def fetch(self, trade_id: str, single: bool = False) -> dict:
        """The trade's file, but its case (with_case): its response and, for a trade in a package (the package's own
        trade too), the package's; a single trade's (single) only its own, whatever its packageId. A failure after
        the trade's response is the file's error, with the responses so far; several elements of one trade are its
        note."""
        head = {"tradeId": trade_id, **({"single": True} if single else {})}
        fetched_at = time.strftime("%Y-%m-%dT%H:%M:%S%z")
        responses = {"trade": self.query("tradeId", trade_id)}
        notes = []
        try:
            found = elements(responses["trade"], trade_id)
            if len(found) > 1:
                notes.append(several(found, trade_id))
            packages = [""] if single else sorted({str(t.get("packageId") or "") for t in found})
            if len(packages) > 1:
                raise ValueError(f"the {len(found)} elements of trade {trade_id} have different packageIds: "
                                 + ", ".join(p or "none" for p in packages))
            if packages[0]:                                     # its own trade ID too: the package's own trade
                head["packageId"] = packages[0]
                responses["package"] = self.query("packageId", packages[0])
                found = elements(responses["package"], packages[0])
                if len(found) > 1:
                    notes.append(several(found, packages[0]))
        except (ValueError, RuntimeError) as e:
            head["error"] = str(e)
        if notes:
            head["note"] = "; ".join(notes)
        return {**head, "fetchedAt": fetched_at, **responses}


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    p.add_argument("trades", nargs="*", help="<trade ID>, or <case ID>=<trade ID>")
    p.add_argument("--file", type=Path, help="trade IDs, one per line or comma-separated, a case ID first for the"
                                             " line's first trade; # starts a comment. Package IDs are written in")
    p.add_argument("--url", help=f"the trade query's URL (else {URL_ENV} of the settings or of the environment)")
    p.add_argument("--config", type=Path, default=CONFIG,
                   help=f"the URL and tokens, {', '.join(SETTINGS)}=<value> lines (default {CONFIG}, git-ignored;"
                        f" copied from {EXAMPLE.name} when missing)")
    p.add_argument("--template", type=Path, required=True, help="the tradesQuery JSON of one query of the blotter")
    p.add_argument("--out", type=Path, default=OUT,
                   help=f"where the <case ID>_<trade ID>.json files are written (default {OUT}, git-ignored)")
    p.add_argument("--force", action="store_true", help="fetch again a trade already fetched")
    p.add_argument("--single", action="store_true", help="the trades given are single trades: query none's package")
    p.add_argument("--timeout", type=float, default=60, help="seconds to wait for a response")
    p.add_argument("--ca", type=Path, help="a PEM file of the CA certificates to trust, if not the system's")
    p.add_argument("--show", action="store_true", help="print each request and response (tokens shortened), also"
                                                       " to <out>/api-log.txt")
    args = p.parse_args()
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(errors="replace")                # a character the console cannot show is a ?

    try:
        config = read_config(args.config)
    except (OSError, ValueError) as e:
        p.error(str(e))
    setting = lambda name: filled(config.get(name)) or filled(os.environ.get(name))
    url, token, csrf = filled(args.url) or setting(URL_ENV), setting(TOKEN_ENV), setting(CSRF_ENV)
    empty = [name for name, value in ((URL_ENV, url), (TOKEN_ENV, token), (CSRF_ENV, csrf)) if not value]
    if empty:
        if not args.config.exists():
            write_config(args.config)
        p.error(f"fill in {', '.join(empty)} in {args.config} (the blotter's query URL and its accesstoken and"
                " x-csrf-token headers), in place of its <placeholder>, or set them in the environment")
    try:
        trades = read_trades(args.file, args.trades)
    except ValueError as e:
        p.error(str(e))
    if not trades:
        p.error("give at least one trade ID, or --file")
    template = json.loads(args.template.read_text(encoding="utf-8-sig"))
    old = OldSystem(url, template, token, csrf, args.timeout, args.ca)
    by_trade: dict[str, list[str]] = {}                         # each trade's cases given ("" for none), in order
    for trade_id, case in trades:
        by_trade.setdefault(trade_id, []).append(case)
    shared = sum(len(cases) > 1 for cases in by_trade.values())
    print(f"{len(by_trade)} trade(s) to fetch to {args.out}"
          + (f", {shared} of them the Sample Trade of several cases (fetched once, a file each)" if shared else ""))

    args.out.mkdir(parents=True, exist_ok=True)
    move_cases(args.out, trades)
    log_path = args.out / "fetch-log.csv"
    done = failed = skipped = 0
    packages: dict[str, str] = {}                               # by trade ID, for the trades file
    package_of = packages_of(args.out, trades)                  # by package ID, the trade whose file holds it
    with log_path.open("w", newline="", encoding="utf-8") as log_file, \
            (args.out / "api-log.txt").open("w", encoding="utf-8") if args.show else nullcontext() as api_log:
        if api_log:
            def show(text: str) -> None:
                print(text)
                api_log.write(text + "\n")
            old.show = show
        log = csv.writer(log_file)
        log.writerow(["tradeId", "case", "packageId", "status", "error", "note"])
        for trade_id, given in by_trade.items():
            if given == [""] and trade_id in package_of:
                skipped += 1
                old_file = args.out / file_name(trade_id, "")
                print(f"skipped {trade_id}: the package of {package_of[trade_id]}, its response in that trade's file"
                      + (f" ({old_file.name} of an earlier run can go)" if old_file.is_file() else ""))
                continue
            before = {f.name: read_fetched(f) for f in trade_files(args.out, trade_id)}
            # Its cases, a file each: those given, then those of its files of an earlier run (named by their case)
            cases = list(dict.fromkeys([c for c in given if c] + [n[:-len(trade_id) - 6] for n in before
                                                                  if n != file_name(trade_id, "")]))
            good = next((b for b in before.values() if b and "error" not in b
                         and str(b.get("tradeId")) == trade_id), None)
            again = args.force or good is None or any(not b or "error" in b or str(b.get("tradeId")) != trade_id
                                                     or bool(b.get("single")) != args.single
                                                     or without_package(b, trade_id) for b in before.values())
            try:
                fetched, status = (old.fetch(trade_id, args.single), "") if again else (good, "reused")
                for case in cases or [""]:                      # fetched again: every file; reused: a new case's
                    if again or file_name(trade_id, case) not in before:
                        save(args.out, with_case(fetched, case))
                bare = args.out / file_name(trade_id, "")
                if cases and bare.is_file():
                    bare.unlink()                               # the name of an earlier run, its case given now
                error = fetched.get("error", "")
                status = status or ("failed" if error else "fetched")
            except KeyboardInterrupt:
                print("stopped")
                break
            except Exception as e:                              # one trade's failure does not stop the others
                fetched, status, error = {}, "failed", str(e)
            done, failed = done + 1, failed + (status == "failed")
            package, note = fetched.get("packageId", ""), fetched.get("note", "")
            for case in cases or [""]:                          # a line per case: each has its own file
                print(f"{status:7} {trade_id}" + (f" {case}" if case else "")
                      + (f" (package {package})" if package else " (single)" if fetched.get("single") else "")
                      + (f": {error}" if error else "")
                      + (f"\n        note: {note}" if note else ""))
                log.writerow([trade_id, case, package, status, error[:300], note])
            if package:
                packages[trade_id] = package
                if "package" in fetched and package != trade_id:
                    package_of.setdefault(package, trade_id)
    print(f"{done - failed} fetched or reused, {failed} failed"
          + (f", {skipped} package(s) skipped" if skipped else "") + f" of {len(by_trade)} trade(s); log {log_path}")
    if args.file and packages:
        added = add_packages(args.file, packages)
        print(f"{args.file}: {added} package ID(s) written after their trade" if added
              else f"{args.file}: every package ID already on its trade's line")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
