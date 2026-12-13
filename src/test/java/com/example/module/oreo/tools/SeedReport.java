package com.example.module.oreo.tools;

import com.example.module.oreo.testdata.Json;
import com.example.module.oreo.testdata.ProjectPaths;
import com.example.module.oreo.testdata.SeedData;
import com.example.module.oreo.utils.DateUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * {@code seed-report [<run ID>|<run ID>,<run ID>...|<run ID>..|all]}: the summary of the SIT seed for UAT
 * (docs/sit-seed.md). Reads the manifest of the latest run in {@code target/seed} (or of the given runs merged, the
 * runs from one on, or every run, {@link #runs}), keeps the latest line of each booking
 * (environment, case, composition, product ID, taxonomy, variant, event) and writes
 * {@code target/seed/seed-report-<run ID or all>.csv}, one row per booking with its Itradeable Type (from the catalog's
 * {@code itradeableTypes} when the line has none), portfolio, risk portfolio and the trades Stella booked for it
 * ({@link #STELLA_COLUMNS}); prints the counts, by kind and by Itradeable Type, and the bookings that failed, a booking
 * whose latest line is {@code submitted} among them. Checks the catalog first. Never fails on a failed booking: the
 * report lists it.
 */
final class SeedReport {

    static final List<String> COLUMNS = List.of("run", "tradeId", "env", "kind", "channel", "case", "itradeableType",
            "composition", "productId", "taxonomy", "portfolioId", "riskPortfolio", "variant", "event",
            "setup", "dat", "childTradeIds", "stellaTradeIds", "stellaLegs", "stellaPackageIds", "status", "at",
            "error", "stellaError");

    /**
     * The CSV's columns of the trades Stella booked for a booking, from its line's {@code stellaTrades}, and the field
     * of each trade they give, joined by commas: its Stella trade ID and leg, one per trade in the same order; its
     * package, each once.
     */
    static final Map<String, String> STELLA_COLUMNS = Map.of("stellaTradeIds", "tradeId", "stellaLegs", "leg",
            "stellaPackageIds", "packageId");

    /** The error of a booking whose latest line is {@code submitted}: {@link #unfinishedAsFailed}. */
    static final String UNFINISHED = "submitted, then no result: the run stopped before this booking ended;"
            + " look the trade up, it may still be pending";

    /** The page's template: the report's data goes in place of {@link #DATA_MARK}. */
    static final String TEMPLATE = "src/test/resources/tools/seed-report.html";
    static final String DATA_MARK = "@@SEED_DATA@@";

    private SeedReport() {}

    /** All runs, the latest line of each booking: {@code seed-report all}. */
    static final String ALL = "all";

    /**
     * The report of run {@code which}: {@code null} for the latest run, a run ID ({@code 20261120-153000}), or
     * {@link #ALL}. Writes {@code target/seed/seed-report-<run ID or all>.csv} and the same as a page,
     * {@code seed-report-<run ID or all>.html}.
     */
    static int run(String which) throws IOException {
        SeedData catalog = SeedData.catalog();
        System.out.println("Catalog " + SeedData.CATALOG + ": " + catalog.itradeableTypes().size()
                + " Itradeable Types, " + catalog.variants().size() + " variants, "
                + catalog.events().size() + " events");
        Path dir = SeedData.manifestDir();
        List<Path> manifests = SeedData.manifests(dir);
        if (manifests.isEmpty()) {
            System.out.println("No manifests in " + ProjectPaths.projectRoot().relativize(dir)
                    + ": run SeedTest first (docs/sit-seed.md)");
            return 0;
        }
        List<String> all = manifests.stream()
                .map(p -> p.getFileName().toString().replaceAll("^manifest-|\\.jsonl$", "")).toList();
        List<String> runs = runs(which, all);
        String name = ALL.equals(which) ? ALL : which != null && which.endsWith("..") ? which.replace("..", "-on")
                : String.join("+", runs);
        List<JsonNode> entries = new ArrayList<>();
        for (String run : runs) {
            entries.addAll(SeedData.readManifest(dir.resolve("manifest-" + run + ".jsonl")));
        }
        System.out.println("Run(s) " + String.join(", ", runs) + " (" + manifests.size() + " run(s) in "
                + ProjectPaths.projectRoot().relativize(dir) + ")");
        List<JsonNode> latest = withItradeableTypes(unfinishedAsFailed(latest(asEvents(entries))),
                catalog.itradeableTypes());
        Path csv = dir.resolve("seed-report-" + name + ".csv");
        Files.writeString(csv, csv(latest), StandardCharsets.UTF_8);
        Path templateFile = ProjectPaths.projectRoot().resolve(TEMPLATE);
        if (!Files.isRegularFile(templateFile)) {
            throw new IllegalStateException("[Seed] no page template " + TEMPLATE);
        }
        Path html = dir.resolve("seed-report-" + name + ".html");
        Files.writeString(html, page(Files.readString(templateFile, StandardCharsets.UTF_8),
                model(name, manifests.size(), latest)), StandardCharsets.UTF_8);

        Map<String, int[]> counts = new TreeMap<>();
        Map<String, int[]> byType = new TreeMap<>();
        List<JsonNode> failed = new ArrayList<>();
        for (JsonNode entry : latest) {
            boolean booked = "booked".equals(entry.path("status").asText());
            counts.computeIfAbsent(entry.path("kind").asText(), k -> new int[2])[booked ? 0 : 1]++;
            byType.computeIfAbsent(entry.path("itradeableType").asText("?"), k -> new int[2])[booked ? 0 : 1]++;
            if (!booked) failed.add(entry);
        }
        counts.forEach((kind, n) -> System.out.println(kind + ": " + n[0] + " booked, " + n[1] + " failed"));
        System.out.println("By Itradeable Type:");
        byType.forEach((type, n) -> System.out.println("  " + type + ": " + n[0] + " booked, " + n[1] + " failed"));
        for (JsonNode entry : failed) {
            System.out.println("  failed " + entry.path("itradeableType").asText("?") + " " + key(entry) + ": "
                    + entry.path("error").asText());
        }
        System.out.println("Wrote " + ProjectPaths.projectRoot().relativize(csv) + " and "
                + ProjectPaths.projectRoot().relativize(html));
        return 0;
    }

    /**
     * The runs {@code which} names, oldest first, of {@code all} (every run ID, oldest first): {@code null} the latest;
     * {@link #ALL} every one; {@code <run>..} that run and every later one; {@code <run>,<run>,...} those runs. Merged,
     * the latest line of each booking wins: a rerun of the failed cases over its first run.
     *
     * @throws IllegalArgumentException when a run ID is not one of {@code all}
     */
    static List<String> runs(String which, List<String> all) {
        if (which == null) return List.of(all.get(all.size() - 1));
        if (ALL.equals(which)) return all;
        if (which.endsWith("..")) {
            String from = which.substring(0, which.length() - 2);
            int i = all.indexOf(from);
            if (i < 0) throw new IllegalArgumentException("[Seed] no run " + from + ": " + all);
            return all.subList(i, all.size());
        }
        List<String> named = new ArrayList<>();
        for (String run : which.split(",")) {
            String id = run.trim();
            if (!all.contains(id)) throw new IllegalArgumentException("[Seed] no run " + id + ": " + all);
            if (!named.contains(id)) named.add(id);
        }
        return all.stream().filter(named::contains).toList();
    }

    /** The data of the page: the run, how many runs there are, when, and the bookings. */
    static String model(String run, int runs, List<JsonNode> entries) {
        ObjectNode model = Json.MAPPER.createObjectNode();
        model.put("run", run).put("runs", runs).put("generated", DateUtil.format(DateUtil.now()));
        ArrayNode rows = model.putArray("bookings");
        entries.forEach(rows::add);
        return Json.compact(model);
    }

    /**
     * The page: {@code template} with {@code json} in place of {@link #DATA_MARK}. Every {@code <} of the JSON is
     * escaped, so no value can end the script element that holds it.
     */
    static String page(String template, String json) {
        if (!template.contains(DATA_MARK)) {
            throw new IllegalStateException("[Seed] " + TEMPLATE + " has no " + DATA_MARK);
        }
        return template.replace(DATA_MARK, json.replace("<", "\\u003c"));
    }

    /**
     * {@code entries} with each step-in booking (a line with a {@code variant}) of kind {@code event}: the report lists
     * step-ins among the lifecycle events, also those of runs that wrote them as {@code trade}.
     */
    static List<JsonNode> asEvents(List<JsonNode> entries) {
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode entry : entries) {
            boolean stepIn = entry.isObject() && !entry.path("variant").asText("").isEmpty()
                    && !"event".equals(entry.path("kind").asText());
            out.add(stepIn ? ((ObjectNode) entry.deepCopy()).put("kind", "event") : entry);
        }
        return out;
    }

    /**
     * {@code entries} with each booking whose latest line is {@code submitted} reported {@code failed}: its trade was
     * submitted and the run wrote no result after it (killed, timed out), so the trade may still be pending. Its trade
     * ID stays.
     */
    static List<JsonNode> unfinishedAsFailed(List<JsonNode> entries) {
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode entry : entries) {
            boolean unfinished = entry.isObject() && "submitted".equals(entry.path("status").asText());
            out.add(unfinished ? ((ObjectNode) entry.deepCopy()).put("status", "failed").put("error", UNFINISHED)
                    : entry);
        }
        return out;
    }

    /** The latest entry of each booking, in the order of first appearance. */
    static List<JsonNode> latest(List<JsonNode> entries) {
        Map<String, JsonNode> byKey = new LinkedHashMap<>();
        for (JsonNode entry : entries) {
            byKey.put(key(entry), entry);
        }
        return List.copyOf(byKey.values());
    }

    /**
     * {@code entries} with the Itradeable Type of each one's composition, from {@code types} (composition ->
     * Itradeable Type), where a line has none: lines written before the manifest carried it.
     */
    static List<JsonNode> withItradeableTypes(List<JsonNode> entries, Map<String, String> types) {
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode entry : entries) {
            String type = types.get(entry.path("composition").asText());
            if (entry.hasNonNull("itradeableType") || type == null || !entry.isObject()) {
                out.add(entry);
            } else {
                out.add(((ObjectNode) entry.deepCopy()).put("itradeableType", type));
            }
        }
        return out;
    }

    private static String key(JsonNode entry) {
        return entry.path("env").asText("") + "|" + entry.path("kind").asText() + "|"
                + entry.path("case").asText("") + "|" + entry.path("composition").asText() + "|" + entry.path("productId").asText() + "|"
                + entry.path("taxonomy").asText("") + "|" + entry.path("variant").asText("") + "|" + entry.path("event").asText("");
    }

    static String csv(List<JsonNode> entries) {
        StringBuilder out = new StringBuilder(String.join(",", COLUMNS)).append('\n');
        for (JsonNode entry : entries) {
            List<String> cells = new ArrayList<>();
            for (String column : COLUMNS) {
                cells.add(cell(text(entry, column)));
            }
            out.append(String.join(",", cells)).append('\n');
        }
        return out.toString();
    }

    /**
     * The text of {@code column} of {@code entry}: an array's items joined by a space; a {@link #STELLA_COLUMNS}
     * column's field of each of its {@code stellaTrades}, joined by commas (a package once).
     */
    static String text(JsonNode entry, String column) {
        String field = STELLA_COLUMNS.get(column);
        JsonNode value = entry.path(field != null ? "stellaTrades" : column);
        if (!value.isArray()) return value.asText("");
        Collection<String> parts = "packageId".equals(field) ? new LinkedHashSet<>() : new ArrayList<>();
        for (JsonNode item : value) {
            String part = field != null ? item.path(field).asText("") : item.asText();
            if (!(part.isEmpty() && "packageId".equals(field))) parts.add(part);
        }
        return String.join(field != null ? "," : " ", parts);
    }

    // ── seed-dats: where each seed case's dat file goes ─────────────────────────────────────────────────────────

    /** Where the seed features are, under the project. */
    static final String SEED_FEATURES = "src/test/resources/seed/features";
    static final String RESOURCES = "src/test/resources/";
    /** The first line of a dat file that is still a placeholder. */
    static final String PLACEHOLDER = "# Placeholder";

    /** The state of a case's dat file. */
    enum DatState {
        /** The file is real. */
        ok,
        /** The file is a one-line placeholder: to export. */
        placeholder,
        /** No file yet: to export. */
        missing,
        /** An earlier case of the list books the same file: exported once, for that case. */
        shared
    }

    /** A seed case's dat file: the case's IDs, its path under the project and its state. */
    record CaseDat(String caseId, String kind, String composition, String productId, String taxonomy, String path,
                   DatState state, String sameAs) {}

    /** {@code kind}: {@code trade} for a new trade, {@code event} for a lifecycle event or a step-in, as the report. */
    static final List<String> DAT_COLUMNS = List.of("case", "kind", "composition", "productId", "taxonomy", "datFile",
            "fileName", "state", "sameAs");

    /**
     * {@code seed-dats}: every seed case of the features (commented-out rows too), the dat file it books and whether
     * that file is still to be exported from Cortex; writes {@code target/seed/seed-dats.csv}
     * ({@code docs/sit-seed.md}).
     */
    static int dats() throws IOException {
        Path root = ProjectPaths.projectRoot();
        List<CaseDat> dats = caseDats(root, SeedData.catalog());
        StringBuilder out = new StringBuilder(String.join(",", DAT_COLUMNS)).append('\n');
        Map<DatState, Integer> counts = new TreeMap<>();
        for (CaseDat d : dats) {
            String file = d.path().substring(d.path().lastIndexOf('/') + 1);
            out.append(String.join(",", List.of(d.caseId(), d.kind(), d.composition(), d.productId(),
                    d.taxonomy() == null ? "" : d.taxonomy(), d.path(), file, d.state().name(),
                    d.sameAs() == null ? "" : d.sameAs()).stream().map(SeedReport::cell).toList())).append('\n');
            counts.merge(d.state(), 1, Integer::sum);
        }
        Path csv = SeedData.manifestDir().resolve("seed-dats.csv");
        Files.createDirectories(csv.getParent());
        Files.writeString(csv, out.toString(), StandardCharsets.UTF_8);
        System.out.println(dats.size() + " seed cases: " + counts);
        for (CaseDat d : dats) {
            if (d.state() == DatState.placeholder || d.state() == DatState.missing) {
                System.out.println("  to export " + d.caseId() + " -> " + d.path());
            }
        }
        System.out.println("Wrote " + root.relativize(csv));
        return 0;
    }

    /**
     * {@code seed-payload <case ID>|all}: what the booking of a seed case sends, the trade part as the seed sends it
     * ({@link SeedData#bookingRequest}) beside its dat file, written to {@code target/seed/payload/<case ID>.json}
     * and, for one case, printed. A case its own file does not let book ({@link SeedData#requireOwnValues}) is written
     * too, with why it would not be booked. An event case's event is sent after its trade, with the trade's IDs: not
     * written.
     *
     * @return the number of cases whose data does not resolve (printed)
     */
    static int payloads(String which) throws IOException {
        Path root = ProjectPaths.projectRoot();
        SeedData catalog = SeedData.catalog();
        Map<String, List<String>> rows = seedRows(root);
        boolean all = ALL.equals(which);
        if (!all && !rows.containsKey(which)) {
            throw new IllegalArgumentException("[seed-payload] no seed case " + which + " in " + SEED_FEATURES
                    + ": give a case ID of a row (SEED-TRADE-001) or all");
        }
        Path dir = SeedData.manifestDir().resolve("payload");
        Files.createDirectories(dir);
        int problems = 0;
        for (String caseId : all ? List.copyOf(rows.keySet()) : List.of(which)) {
            SeedData.Trade trade;
            String body;
            try {
                trade = trade(catalog, caseId, rows.get(caseId));
                body = SeedData.bookingRequest(trade);
            } catch (IllegalStateException e) {
                System.out.println(caseId + ": " + e.getMessage());
                problems++;
                continue;
            }
            String refused = null;
            try {
                catalog.requireOwnValues(trade);
            } catch (IllegalStateException e) {
                refused = e.getMessage();
            }
            Path file = dir.resolve(caseId + ".json");
            String pretty = Json.pretty(Json.parse(body));
            Files.writeString(file, pretty + "\n", StandardCharsets.UTF_8);
            if (!all) System.out.println(pretty);
            System.out.println(caseId + " -> " + root.relativize(file) + ", dat file " + RESOURCES + trade.dat()
                    + (rows.get(caseId).get(3).isEmpty() ? "" : "; its event is sent after the trade, not written")
                    + (refused == null ? "" : "\n  NOT BOOKED as it is: " + refused));
        }
        return problems;
    }

    /**
     * The cells of each seed case's row in the features under {@code root}, commented-out rows too, by case ID:
     * composition, product ID, taxonomy, event ({@link SeedData#AMENDMENT} for a row of the amendment's step, no
     * event's name), variant ({@code ""} for none).
     */
    static Map<String, List<String>> seedRows(Path root) throws IOException {
        java.util.regex.Pattern row = java.util.regex.Pattern.compile("^\\s*(?:#\\s*)?\\|(.*)\\|\\s*$");
        Map<String, List<String>> cases = new TreeMap<>();
        try (var files = Files.list(root.resolve(SEED_FEATURES))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".feature")).sorted().toList()) {
                List<String> header = null;
                boolean amendment = false;
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    var m = row.matcher(line);
                    if (!m.matches()) {
                        if (line.trim().startsWith("Scenario")) {
                            header = null;
                            amendment = false;
                        }
                        if (line.trim().startsWith("Examples")) header = null;     // each block has its own header
                        if (line.contains(SeedData.AMENDMENT_STEP)) amendment = true;
                        continue;
                    }
                    List<String> cells = java.util.Arrays.stream(m.group(1).split("\\|")).map(String::trim).toList();
                    if (header == null) {
                        header = cells;
                    } else if (header.contains("case")) {
                        List<String> h = header;
                        cases.put(cells.get(h.indexOf("case")), List.of(cells.get(h.indexOf("composition")),
                                cells.get(h.indexOf("product_id")),
                                h.contains("taxonomy") ? cells.get(h.indexOf("taxonomy")) : "",
                                amendment ? SeedData.AMENDMENT
                                        : h.contains("event") ? cells.get(h.indexOf("event")) : "",
                                h.contains("variant") ? cells.get(h.indexOf("variant")) : ""));
                    }
                }
            }
        }
        return cases;
    }

    /** The trade seed case {@code caseId} of the row {@code cells} ({@link #seedRows}) books. */
    static SeedData.Trade trade(SeedData catalog, String caseId, List<String> cells) {
        String taxonomy = cells.get(2).isEmpty() ? null : cells.get(2);
        return SeedData.AMENDMENT.equals(cells.get(3)) ? catalog.forAmendment(caseId, cells.get(0), cells.get(1))
                : !cells.get(3).isEmpty() ? catalog.forEvent(caseId, cells.get(3), cells.get(0), cells.get(1))
                : !cells.get(4).isEmpty() ? catalog.forVariant(caseId, cells.get(4), cells.get(0), cells.get(1))
                : catalog.forCase(caseId, cells.get(0), cells.get(1), taxonomy);
    }

    /** The dat file of every seed case of the features under {@code root}, in case order. */
    static List<CaseDat> caseDats(Path root, SeedData catalog) throws IOException {
        Map<String, List<String>> cases = seedRows(root);
        List<CaseDat> out = new ArrayList<>();
        Map<String, String> firstCase = new LinkedHashMap<>();
        for (var e : cases.entrySet()) {
            List<String> c = e.getValue();
            String taxonomy = c.get(2).isEmpty() ? null : c.get(2);
            SeedData.Trade trade = trade(catalog, e.getKey(), c);
            String path = RESOURCES + trade.dat();
            String sameAs = firstCase.putIfAbsent(path, e.getKey());
            DatState state;
            if (sameAs != null) {
                state = DatState.shared;
            } else {
                Path file = root.resolve(path);
                state = !Files.isRegularFile(file) ? DatState.missing
                        : Files.readString(file, StandardCharsets.UTF_8).startsWith(PLACEHOLDER) ? DatState.placeholder
                        : DatState.ok;
            }
            String kind = c.get(3).isEmpty() && c.get(4).isEmpty() ? "trade" : "event";
            out.add(new CaseDat(e.getKey(), kind, c.get(0), c.get(1), taxonomy, path, state, sameAs));
        }
        // new trades first, then the events and step-ins together, each by case ID
        out.sort(java.util.Comparator.comparing((CaseDat d) -> !"trade".equals(d.kind())).thenComparing(CaseDat::caseId));
        return out;
    }

    private static String cell(String value) {
        if (value.isEmpty() || value.chars().noneMatch(c -> c == ',' || c == '"' || c == '\n' || c == '\r')) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}
