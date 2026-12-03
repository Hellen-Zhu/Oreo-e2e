package com.example.module.oreo.testdata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The SIT seed: trades booked in bulk for UAT, not tests. A booking is named in the seed features by its seed case ID
 * ({@code SEED-TRADE-001}), its composition (the Excel's Itradeable Type, the E2E's composition), product ID and ISDA
 * taxonomy after the asset class ({@code ComplexExotic}, a label); its catalog, {@code seed/catalog.json} on the
 * classpath, maps each composition to its Itradeable Type, one to one, and holds what a pair needs beyond its IDs,
 * the variants and the lifecycle events. Its manifest, {@code target/seed/manifest-<date>.jsonl} under the project,
 * holds one line per booking, which {@code TestDataTool seed-report} turns into the summary for UAT. Details: {@code docs/sit-seed.md}.
 *
 * <ul>
 *   <li>{@code itradeableTypes}, {@code {"<composition>": "<Itradeable Type>"}}: the Excel's full Itradeable Type
 *       of each composition the seed books ({@code FX_TRF} is {@code Cortex.Finance.Tradeable.TRF}), one to one. A
 *       booking's composition must be in it; its Itradeable Type goes to the manifest and the report.</li>
 *   <li>A pair's dat file is always in {@code seed/dat/<C>/}, {@code <productId>.dat} by default, registered
 *       composition or not: the seed never books an E2E file of {@code data/dat}. {@code trades}, a list of
 *       {@code {"composition", "productId", "taxonomy"?, "dat"?, "setup"?}}, gives another file name or another body
 *       for a pair, or for a pair with one taxonomy; the body is a setup ({@link #setup}:
 *       {@code seed/setup/<name>.json}, else the E2E's {@code data/setup/<name>.json}), {@code trade-create} by
 *       default.</li>
 *   <li>{@code cases}, by seed case ID: {@code {"request"?, "eventRequest"?, "dat"?, "setup"?}} for that case
 *       alone, what every copy shares. {@code request} is merged over the setup body (objects deeply, {@code null}
 *       deletes); the seed sends no {@code basic.scbEntity}. An event case ({@code SEED-EVENT-001}) books its trade
 *       with it too, and its {@code eventRequest} is merged the same way over the event's request. Its {@code dat}
 *       ({@code seed/dat/<C>/<dat>}) and {@code setup} win over {@code trades}. The catalog holds no SIT value: a
 *       case's are its own file, {@code seed/cases/<case ID>.json} (git-ignored), {@code
 *       {"sampleTrade"?, "request"?, "eventRequest"?}}, whose {@code request} and {@code eventRequest} go over the
 *       entry's ({@link #catalog()} only; {@link #load} reads the catalog alone). A booking needs that file, with
 *       the case's portfolio and risk portfolio, and as {@code comment} its case ID and Sample Trade
 *       ({@link #comment}, {@link #requireOwnValues}); an event case needs none: its trade is its body's, with
 *       {@link #comment}, and its event the E2E case's request, each with what its file gives over it, when it
 *       has one (its event's backdated {@code effectiveFrom}, its trade's {@code effectiveTimestamp}).</li>
 *   <li>A variant ({@code variants}, by name: {@code {"setup": ...}}) books a pair with another body: StepIn Full,
 *       StepIn Partial.</li>
 *   <li>An event row is a seed case too ({@code SEED-EVENT-001}): its event is booked with the request of an E2E
 *       case ({@code "case"}, the Outline's ID with {@code <product_type>}) on a new trade of the pair: one body for
 *       the test and the seed. {@code "via"} is
 *       {@code trigger-event} (the default, the body's {@code tradeIds} replaced) or {@code update} (the amendment,
 *       posted to the trade's update path). The pair's composition must be registered: the case's product. Its
 *       {@code "setup"} is the body of the trade every case of the event books (over the pair's; a case's own
 *       {@code setup} wins), one place for all its compositions; the catalog's {@code eventSetup}, that of every
 *       event without one, one place for all the events. An event case books the dat file it names, else its
 *       event's ({@code "dat"}), else its body's for its composition (a seed setup's {@code dat}, its own or by
 *       product), else the pair's ({@code <productId>.dat}); a variant case the same, without the event's.</li>
 * </ul>
 */
public final class SeedData {

    public static final String CATALOG = "seed/catalog.json";
    /**
     * The case IDs of the lifecycle events ({@code SEED-EVENT-001}), which need no file of their own: one they have
     * goes over their trade's body ({@code request}) and their event's request ({@code eventRequest}).
     */
    static final String EVENT_CASE = "SEED-EVENT-";
    /** The time an event is effective from, top-level in every event's request; a seed case backdates it. */
    static final String EFFECTIVE_FROM = "effectiveFrom";
    public static final String DEFAULT_SETUP = "trade-create";
    /**
     * The seed's setups, {@code seed/setup/<name>.json}, which may extend the E2E's ({@code data/setup/}); a name
     * not there is the E2E's. The E2E cases never read them.
     */
    private static final TestDataRepository SETUPS = new TestDataRepository("seed/", TestData.repository());
    /** Where the seed's dat files are, {@code seed/dat/<C>/}, registered composition or not. */
    public static final String SEED_DAT_DIR = "seed/dat/";
    /** Where a case's real SIT values are, git-ignored: {@code seed/cases/<case ID>.json}. */
    public static final String LOCAL_CASES = "seed/cases/";
    public static final String LOCAL = ".json";
    private static final Set<String> LOCAL_KEYS = Set.of(JsonLayers.COMMENT, "sampleTrade", "request", "eventRequest");
    private static final String PRODUCT = "<product_type>";
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]*");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_]*");
    /** An Itradeable Type, the full name of the Excel's column: {@code Cortex.Finance.Tradeable.TRF}. */
    private static final Pattern ITRADEABLE_TYPE = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    /** The ISDA taxonomy after its asset class: {@code ComplexExotic}, {@code SimpleExotic:Digital}. */
    private static final Pattern TAXONOMY = Pattern.compile("[A-Za-z]+(:[A-Za-z]+)*");
    /** A seed case ID, the {@code case} column: {@code SEED-TRADE-001}. */
    private static final Pattern CASE = Pattern.compile("SEED-[A-Z]+-[0-9]{3}");

    /**
     * What one booking sends: its seed case ID ({@code null} for a variant or event row), a composition, its
     * Itradeable Type and a product ID, the ISDA taxonomy after its asset class (a label of the booking, {@code null}
     * for none), the variant ({@code null} for none), the classpath path of its dat file, its setup body, the case's
     * fields merged over the body (empty for none, {@link SeedData#request(Trade)}) and over an event's request
     * (empty for none, {@link SeedData#eventRequest(Event, Trade)}); {@code registered} when the composition is in
     * {@link ProductDatFiles}.
     */
    public record Trade(String caseId, String composition, String itradeableType, String productId, String taxonomy,
                        String variant, String dat, String setup, ObjectNode caseRequest,
                        ObjectNode caseEventRequest, boolean registered) {}

    /**
     * A lifecycle event of the catalog, booked with the request of the E2E case {@code caseId} through {@code via}
     * on a trade of body {@code setup}: its own, else the catalog's {@code eventSetup} ({@code null}: the pair's);
     * {@code dat}, the dat file each of its cases books that names none ({@code null}: its body's, else the pair's).
     */
    public record Event(String name, String caseId, String via, String setup, String dat) {}

    /** An event sent to {@code POST /trades/trigger-event}, its {@code tradeIds} replaced: the default. */
    public static final String TRIGGER_EVENT = "trigger-event";
    /** An event sent to {@code POST /trades/<id>/update}, the trade amendment. */
    public static final String UPDATE = "update";

    private record Override(String dat, String setup) {}

    /**
     * A case's own fields over the setup body and over its event's request, and its own dat file and body; and the
     * old system's trade its own file gives ({@code sampleTrade}), {@code null} for none.
     */
    private record CaseEntry(ObjectNode request, ObjectNode eventRequest, String dat, String setup,
                             String sampleTrade) {}

    private static final CaseEntry NO_LOCAL = new CaseEntry(Json.MAPPER.createObjectNode(),
            Json.MAPPER.createObjectNode(), null, null, null);

    /** Composition -> Itradeable Type, one to one. */
    private final Map<String, String> itradeableTypes;
    private final Map<String, Override> overrides;
    private final Map<String, CaseEntry> cases;
    private final Map<String, String> variants;
    private final Map<String, Event> events;
    /** A case's local file ({@link #LOCAL_CASES}), by case ID: its JSON, or {@code null} for none. */
    private final Function<String, JsonNode> localFiles;
    private final Map<String, CaseEntry> locals = new ConcurrentHashMap<>();

    private SeedData(Map<String, String> itradeableTypes, Map<String, Override> overrides,
                     Map<String, CaseEntry> cases, Map<String, String> variants, Map<String, Event> events,
                     Function<String, JsonNode> localFiles) {
        this.itradeableTypes = itradeableTypes;
        this.cases = cases;
        this.overrides = overrides;
        this.variants = variants;
        this.events = events;
        this.localFiles = localFiles;
    }

    private static volatile SeedData catalog;

    /** The catalog {@link #CATALOG} with each case's local file ({@link #LOCAL_CASES}) over its entry, read once. */
    public static SeedData catalog() {
        SeedData c = catalog;
        if (c == null) {
            synchronized (SeedData.class) {
                if (catalog == null) catalog = fromJson(CATALOG, read(CATALOG), SeedData::localFile);
                c = catalog;
            }
        }
        return c;
    }

    /**
     * The catalog at classpath {@code resource}, alone: no case's local file.
     *
     * @throws IllegalStateException naming the entry, when it is missing or an entry is not as described above
     */
    public static SeedData load(String resource) {
        return fromJson(resource, read(resource));
    }

    private static JsonNode read(String resource) {
        try (InputStream in = SeedData.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("[Seed] " + resource + " not found on the classpath");
            return Json.MAPPER.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException("[Seed] " + resource + " is not JSON: " + e.getMessage(), e);
        }
    }

    /** Case {@code caseId}'s local file on the classpath, {@code seed/cases/<case ID>.json}, or {@code null}. */
    private static JsonNode localFile(String caseId) {
        String resource = LOCAL_CASES + caseId + LOCAL;
        if (SeedData.class.getClassLoader().getResource(resource) == null) return null;
        return read(resource);
    }

    /** The catalog {@code root}, read from {@code resource} (named in the errors), alone. */
    static SeedData fromJson(String resource, JsonNode root) {
        return fromJson(resource, root, caseId -> null);
    }

    /** The catalog {@code root} with each case's local file, {@code localFiles} by case ID ({@code null}: none). */
    static SeedData fromJson(String resource, JsonNode root, Function<String, JsonNode> localFiles) {
        Map<String, String> itradeableTypes = new LinkedHashMap<>();
        Map<String, String> compositionOfType = new LinkedHashMap<>();
        JsonNode types = root.path("itradeableTypes");
        if (!types.isMissingNode() && !types.isObject()) {
            throw new IllegalStateException("[Seed] " + resource + " itradeableTypes: {\"<composition>\":"
                    + " \"<Itradeable Type>\"}");
        }
        types.properties().forEach(e -> {
            String at = "[Seed] " + resource + " itradeableTypes." + e.getKey();
            String composition = id(at, "composition", e.getKey());
            String type = e.getValue().isTextual() ? e.getValue().asText().trim() : "";
            if (!ITRADEABLE_TYPE.matcher(type).matches()) {
                throw new IllegalStateException(at + ": the Itradeable Type is its full dotted name"
                        + " (Cortex.Finance.Tradeable.TRF), not '" + e.getValue().asText() + "'");
            }
            String other = compositionOfType.put(type, composition);
            if (other != null) {
                throw new IllegalStateException(at + ": " + type + " is already the Itradeable Type of " + other
                        + " (one to one)");
            }
            itradeableTypes.put(composition, type);
        });
        Map<String, Override> overrides = new LinkedHashMap<>();
        JsonNode trades = root.path("trades");
        if (!trades.isMissingNode() && !trades.isArray()) {
            throw new IllegalStateException("[Seed] " + resource + " trades: a list of {composition, productId,"
                    + " taxonomy, dat, setup}");
        }
        for (int i = 0; i < trades.size(); i++) {
            JsonNode node = trades.get(i);
            String at = "[Seed] " + resource + " trades[" + i + "]";
            String composition = id(at, "composition", text(node, "composition"));
            String productId = id(at, "productId", text(node, "productId"));
            String taxonomy = text(node, "taxonomy");
            if (taxonomy != null) taxonomy(at, taxonomy);
            String dat = text(node, "dat");
            if (dat != null) checkDat(at, dat);
            String key = key(composition, productId, taxonomy);
            if (overrides.put(key, new Override(dat, text(node, "setup"))) != null) {
                throw new IllegalStateException(at + ": " + key + " is listed twice");
            }
        }
        JsonNode caseNodes = root.path("cases");
        if (!caseNodes.isMissingNode() && !caseNodes.isObject()) {
            throw new IllegalStateException("[Seed] " + resource + " cases: {\"<seed case ID>\": {request,"
                    + " eventRequest, dat, setup}}");
        }
        Map<String, CaseEntry> cases = new LinkedHashMap<>();
        caseNodes.properties().forEach(e -> {
            if (e.getKey().equals(JsonLayers.COMMENT)) return;
            String at = "[Seed] " + resource + " cases." + e.getKey();
            try {
                checkCase(e.getKey());
            } catch (IllegalStateException ex) {
                throw new IllegalStateException(at + ": " + ex.getMessage(), ex);
            }
            JsonNode node = e.getValue();
            JsonNode request = node.path("request");
            JsonNode eventRequest = node.path("eventRequest");
            if (!node.isObject() || (!request.isMissingNode() && !request.isObject())
                    || (!eventRequest.isMissingNode() && !eventRequest.isObject())) {
                throw new IllegalStateException(at + ": {\"request\": {fields over the setup body},"
                        + " \"eventRequest\": {fields over the event's request}, \"dat\", \"setup\"}");
            }
            String dat = text(node, "dat");
            if (dat != null) checkDat(at, dat);
            ObjectNode fields = fields(at, request, "request");
            ObjectNode eventFields = fields(at, eventRequest, "eventRequest");
            cases.put(e.getKey(), new CaseEntry(fields, eventFields, dat, text(node, "setup"), null));
        });
        Map<String, String> variants = new LinkedHashMap<>();
        root.path("variants").properties().forEach(e -> {
            String at = "[Seed] " + resource + " variants." + e.getKey();
            checkName(at, e.getKey());
            String setup = text(e.getValue(), "setup");
            if (setup == null) throw new IllegalStateException(at + ": \"setup\" is the variant's body");
            variants.put(e.getKey(), setup);
        });
        JsonNode defaultSetup = root.path("eventSetup");
        if (!defaultSetup.isMissingNode() && !defaultSetup.isNull() && !defaultSetup.isTextual()) {
            throw new IllegalStateException("[Seed] " + resource + " eventSetup: the name of the setup every event"
                    + " without its own books its trade with");
        }
        String eventSetup = text(root, "eventSetup");
        Map<String, Event> events = new LinkedHashMap<>();
        root.path("events").properties().forEach(e ->
                events.put(e.getKey(), event(resource, e.getKey(), e.getValue(), eventSetup)));
        return new SeedData(Collections.unmodifiableMap(itradeableTypes), Collections.unmodifiableMap(overrides),
                Collections.unmodifiableMap(cases), Collections.unmodifiableMap(variants),
                Collections.unmodifiableMap(events), localFiles);
    }

    /** Case {@code caseId}'s local file, read once: its request and event request ({@link #NO_LOCAL} for none). */
    private CaseEntry local(String caseId) {
        return locals.computeIfAbsent(caseId, id -> {
            JsonNode node = localFiles.apply(id);
            return node == null ? NO_LOCAL : localEntry(LOCAL_CASES + id + LOCAL, node);
        });
    }

    /**
     * The {@code comment} of seed case {@code caseId}'s own file, the booked trade's Comment: the case ID and the old
     * system's trade it copies, {@code SEED-TRADE-024 (Sample Trade <trade ID>)}, or the case ID alone when the file
     * gives no {@code sampleTrade}.
     */
    public static String comment(String caseId, String sampleTrade) {
        return sampleTrade == null || sampleTrade.isBlank() ? caseId
                : caseId + " (Sample Trade " + sampleTrade.trim() + ")";
    }

    /**
     * Refuses booking seed case {@code caseId} unless its own file ({@link #LOCAL_CASES}) gives its portfolio and risk
     * portfolio ({@code request.basic}): the catalog holds no SIT value, so without them the booking would send the
     * setup body's; and its {@code comment}, {@link #comment}'s, so that the booked trade's Comment names its seed
     * case and Sample Trade. An event case ({@code SEED-EVENT-...}) needs no file: its trade is booked with its
     * body's portfolios ({@code trade-create}'s by composition, the SIT ones on the company copy, as the E2E trades)
     * and {@link #comment}, its event with its E2E case's request, and a file it has goes over them as it is (its
     * {@code request} over the body, its {@code eventRequest} over the event's: a backdated
     * {@code effectiveFrom}). Called before a booking (the seed steps), never by {@link #forCase}: the offline
     * checks resolve every case where none has a file (the public copy).
     *
     * @throws IllegalStateException naming the file and what it lacks
     */
    public void requireOwnValues(String caseId) {
        if (caseId != null && caseId.startsWith(EVENT_CASE)) return;
        String file = LOCAL_CASES + caseId + LOCAL;
        CaseEntry own = local(caseId);
        if (own == NO_LOCAL) {
            throw new IllegalStateException("[Seed] " + caseId + ": no " + file + " on the classpath, so no SIT values"
                    + " (" + CATALOG + " holds none): write it, {\"request\": {\"basic\": {\"portfolioId\": ...,"
                    + " \"riskPortfolio\": ..., \"comment\": \"" + caseId + "\"}}} at least, before booking"
                    + " (docs/sit-seed.md)");
        }
        JsonNode basic = own.request().path("basic");
        for (String field : List.of("portfolioId", "riskPortfolio")) {
            if (!basic.hasNonNull(field) || basic.get(field).asText().isBlank()) {
                throw new IllegalStateException("[Seed] " + file + " gives no request.basic." + field
                        + ": the booking would send the setup body's; give it before booking");
            }
        }
        String comment = comment(caseId, own.sampleTrade());
        if (!comment.equals(basic.path("comment").asText(null))) {
            throw new IllegalStateException("[Seed] " + file + " gives request.basic.comment "
                    + (basic.hasNonNull("comment") ? "'" + basic.get("comment").asText() + "'" : "none")
                    + ", not its case ID" + (own.sampleTrade() == null ? "" : " and Sample Trade")
                    + ": give \"comment\": \"" + comment + "\", the booked trade's Comment");
        }
    }

    private static CaseEntry localEntry(String file, JsonNode node) {
        String at = "[Seed] " + file;
        String shape = ": {\"sampleTrade\": \"<the old system's trade ID>\", \"request\": {fields over the catalog"
                + " entry's}, \"eventRequest\": {...}}; its dat file and body stay in " + CATALOG;
        if (!node.isObject()) throw new IllegalStateException(at + shape);
        for (String key : (Iterable<String>) node::fieldNames) {
            if (!LOCAL_KEYS.contains(key)) throw new IllegalStateException(at + ": no key '" + key + "'" + shape);
        }
        JsonNode request = node.path("request");
        JsonNode eventRequest = node.path("eventRequest");
        if ((!request.isMissingNode() && !request.isObject())
                || (!eventRequest.isMissingNode() && !eventRequest.isObject())) {
            throw new IllegalStateException(at + shape);
        }
        return new CaseEntry(fields(at, request, "request"), fields(at, eventRequest, "eventRequest"), null, null,
                text(node, "sampleTrade"));
    }

    /** A case's fields ({@code node}, missing for none) without comments; refused while a value is TODO. */
    private static ObjectNode fields(String at, JsonNode node, String name) {
        ObjectNode fields = node.isObject() ? (ObjectNode) JsonLayers.withoutComments(node)
                : Json.MAPPER.createObjectNode();
        String todo = todo(fields, name);
        if (todo != null) {
            throw new IllegalStateException(at + ": " + todo + " is still TODO: fill it in before booking");
        }
        return fields;
    }

    /** The path under {@code at} of the first text value starting with TODO, or {@code null}. */
    private static String todo(JsonNode node, String at) {
        if (node.isTextual()) return node.textValue().startsWith("TODO") ? at : null;
        if (node.isObject()) {
            for (var field : node.properties()) {
                String found = todo(field.getValue(), at + "." + field.getKey());
                if (found != null) return found;
            }
        }
        for (int i = 0; node.isArray() && i < node.size(); i++) {
            String found = todo(node.get(i), at + "[" + i + "]");
            if (found != null) return found;
        }
        return null;
    }

    /** Event {@code name}, whose body is its own {@code setup}, else the catalog's {@code eventSetup} (or none). */
    private static Event event(String resource, String name, JsonNode node, String eventSetup) {
        String at = "[Seed] " + resource + " events." + name;
        checkName(at, name);
        String caseId = text(node, "case");
        if (caseId == null || !caseId.contains(PRODUCT)) {
            throw new IllegalStateException(at + ": \"case\" is the E2E Outline's case ID with " + PRODUCT);
        }
        CaseId.checkRowId(caseId);
        String via = text(node, "via");
        if (via == null) via = TRIGGER_EVENT;
        if (!via.equals(TRIGGER_EVENT) && !via.equals(UPDATE)) {
            throw new IllegalStateException(at + ": \"via\" is " + TRIGGER_EVENT + " (the default) or " + UPDATE);
        }
        String setup = text(node, "setup");
        String dat = text(node, "dat");
        if (dat != null) checkDat(at, dat);
        return new Event(name, caseId, via, setup != null ? setup : eventSetup, dat);
    }

    /** {@link #trade(String, String, String, String)} with no taxonomy. */
    public Trade trade(String composition, String productId, String variant) {
        return trade(composition, productId, null, variant);
    }

    /**
     * What seed case {@code caseId} books: {@link #trade(String, String, String, String)} with no variant, and the
     * case's own fields, dat file and body from {@code cases}, which win over {@code trades}.
     *
     * @throws IllegalStateException when the case ID is not one, or as {@link #trade(String, String, String, String)}
     */
    public Trade forCase(String caseId, String composition, String productId, String taxonomy) {
        checkCase(caseId);
        return resolve(caseId, composition, productId, taxonomy, null, null, null, false);
    }

    /**
     * What seed case {@code caseId} books its event {@code event} on: {@link #forCase}, whose body is the event's
     * {@code setup}, else the catalog's {@code eventSetup}, when there is one (a case's own {@code setup} wins), and
     * whose dat file ({@code seed/dat/<C>/}) is the one the case names in {@code cases} ({@code dat}), else the
     * event's ({@code events}), else its body's for its composition ({@link SetupData#dat()}), else the pair's
     * ({@code trades}, {@code <productId>.dat}).
     *
     * @throws IllegalStateException when the event is not one, or as {@link #forCase}
     */
    public Trade forEvent(String caseId, String event, String composition, String productId) {
        Event e = event(event);
        checkCase(caseId);
        return resolve(caseId, composition, productId, null, null, e.setup(), e.dat(), true);
    }

    /**
     * What seed case {@code caseId} books as variant {@code variant} (stepin-full, ...): the variant's body with the
     * case's fields merged over it; its dat file the one the case names ({@code dat}, under {@code seed/dat/<C>/}),
     * else the body's, else the pair's, as {@link #forEvent}.
     *
     * @throws IllegalStateException when the variant is not one, or as {@link #forCase}
     */
    public Trade forVariant(String caseId, String variant, String composition, String productId) {
        checkCase(caseId);
        return resolve(caseId, composition, productId, null, variant, null, null, true);
    }

    /**
     * What a booking of {@code composition} under {@code productId} with {@code taxonomy} ({@code null} for none)
     * sends, as variant {@code variant} ({@code null} for none). A {@code trades} entry with this taxonomy wins over
     * one without.
     *
     * @throws IllegalStateException when an ID or the taxonomy is not one, the composition has no Itradeable Type,
     *         or the catalog has no such variant
     */
    public Trade trade(String composition, String productId, String taxonomy, String variant) {
        return resolve(null, composition, productId, taxonomy, variant, null, null, false);
    }

    /**
     * The booking; its body: the case's {@code setup}, else the event's, else the variant's, else the pair's. Its dat
     * file, in {@code seed/dat/<C>/} and never {@code data/dat}: the case's, else {@code eventDat}, else (when
     * {@code datFromBody}: an event or a variant) its body's for its composition, else the pair's ({@code trades}),
     * else {@code <productId>.dat}.
     */
    private Trade resolve(String caseId, String composition, String productId, String taxonomy, String variant,
                          String eventSetup, String eventDat, boolean datFromBody) {
        String at = "[Seed] " + key(composition, productId, taxonomy);
        id(at, "composition", composition);
        id(at, "productId", productId);
        if (taxonomy != null) taxonomy(at, taxonomy);
        String itradeableType = itradeableTypes.get(composition);
        if (itradeableType == null) {
            throw new IllegalStateException(at + ": composition " + composition + " has no Itradeable Type in "
                    + CATALOG + " itradeableTypes");
        }
        Override override = taxonomy == null ? null : overrides.get(key(composition, productId, taxonomy));
        if (override == null) override = overrides.get(key(composition, productId, null));
        String setup = override == null || override.setup() == null ? DEFAULT_SETUP : override.setup();
        if (variant != null) {
            setup = variants.get(variant);
            if (setup == null) throw new IllegalStateException(at + ": no variant '" + variant + "' in " + CATALOG);
        }
        if (eventSetup != null) setup = eventSetup;
        CaseEntry entry = caseId == null ? null : cases.get(caseId);
        if (entry != null && entry.setup() != null) setup = entry.setup();
        ProductDatFiles registered = registered(composition);
        String dat = entry == null ? null : entry.dat();
        if (dat == null) dat = eventDat;
        if (dat == null && datFromBody) dat = setup(setup).forProduct(composition).dat();
        if (dat == null && override != null) dat = override.dat();
        String path = SEED_DAT_DIR + composition + "/" + (dat == null ? productId + ".dat" : dat);  // never data/dat
        if (entry == null) entry = NO_LOCAL;
        CaseEntry own = caseId == null ? NO_LOCAL : local(caseId);           // the real SIT values, over the entry
        ObjectNode caseRequest = JsonLayers.compose(entry.request(), own.request());
        if (caseId != null && caseId.startsWith(EVENT_CASE) && !caseRequest.path("basic").hasNonNull("comment")) {
            JsonNode basic = caseRequest.get("basic");                     // an event case's trade names its case
            (basic instanceof ObjectNode object ? object : caseRequest.putObject("basic"))
                    .put("comment", comment(caseId, own.sampleTrade()));
        }
        ObjectNode caseEventRequest = JsonLayers.compose(entry.eventRequest(), own.eventRequest());
        return new Trade(caseId, composition, itradeableType, productId, taxonomy, variant, path, setup, caseRequest,
                caseEventRequest, registered != null);
    }

    /**
     * The setup {@code name} the seed books with: {@code seed/setup/<name>.json}, which may extend an E2E setup, else
     * the E2E's {@code data/setup/<name>.json}. A name in both is an error.
     */
    public static SetupData setup(String name) {
        return SETUPS.setup(name);
    }

    /**
     * The trade body {@code trade} sends without its product ID: its setup body ({@link #setup}, with the setup's
     * {@code byProduct} values of its composition) with the case's fields merged over it (objects deeply,
     * {@code null} deletes).
     */
    public static String request(Trade trade) {
        ObjectNode body = (ObjectNode) Json.parse(setup(trade.setup()).forProduct(trade.composition()).request());
        return Json.compact(JsonLayers.merge(body, trade.caseRequest()));
    }

    private static final DateTimeFormatter EFFECTIVE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")
            .withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter MIFID = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC);

    /**
     * {@code request} with its times, as the trade ticket sends them: {@code basic.effectiveTimestamp}
     * ({@code 2026-11-20T11:42:59Z}) {@code at} when the body has none, and {@code basic.mifidExeTime} the same
     * instant ({@code 2026-11-20T11:42:59.000Z}) when the body has none. A time the body (a case) gives is kept.
     *
     * @throws IllegalStateException when the body's {@code effectiveTimestamp} is not an ISO instant
     */
    public static String withTimes(String request, Instant at) {
        ObjectNode body = (ObjectNode) Json.parse(request);
        JsonNode existing = body.path("basic");
        ObjectNode basic = existing instanceof ObjectNode object ? object : body.putObject("basic");
        Instant effective = at.truncatedTo(ChronoUnit.SECONDS);
        if (basic.hasNonNull("effectiveTimestamp")) {
            String given = basic.get("effectiveTimestamp").asText();
            try {
                effective = Instant.parse(given);
            } catch (DateTimeParseException e) {
                throw new IllegalStateException("[Seed] basic.effectiveTimestamp is not an ISO instant"
                        + " (2026-11-20T11:42:59Z): '" + given + "'", e);
            }
        } else {
            basic.put("effectiveTimestamp", EFFECTIVE.format(effective));
        }
        if (!basic.hasNonNull("mifidExeTime")) basic.put("mifidExeTime", MIFID.format(effective));
        return Json.compact(body);
    }

    /**
     * The trade part of the booking of {@code trade} at {@code at}, sent beside its dat file: {@link #request} with
     * its times ({@link #withTimes}) and {@code basic.productId} the trade's (a body names no product). The seed
     * books with it and {@code TestDataTool seed-payload} prints it, so what is printed is what a booking sends.
     */
    public static String bookingRequest(Trade trade, Instant at) {
        ObjectNode body = (ObjectNode) Json.parse(withTimes(request(trade), at));
        ((ObjectNode) body.get("basic")).put("productId", trade.productId());
        return Json.compact(body);
    }

    /** The seed case IDs that have an entry in {@code cases}. */
    public Set<String> caseIds() {
        return cases.keySet();
    }

    /** The registered composition {@code name}, or {@code null}. */
    private static ProductDatFiles registered(String name) {
        for (ProductDatFiles p : ProductDatFiles.values()) {
            if (p.name().equals(name)) return p;
        }
        return null;
    }

    private static String key(String composition, String productId, String taxonomy) {
        return composition + " + " + productId + (taxonomy == null ? "" : " (" + taxonomy + ")");
    }

    private static String id(String at, String what, String value) {
        if (value == null || !ID.matcher(value).matches()) {
            throw new IllegalStateException(at + ": \"" + what + "\" is an ID: letters, digits and _ (FX_TRF), not '"
                    + value + "'");
        }
        return value;
    }

    private static void taxonomy(String at, String value) {
        if (!TAXONOMY.matcher(value).matches()) {
            throw new IllegalStateException(at + ": \"taxonomy\" is the ISDA taxonomy after its asset class, words"
                    + " joined by : (ComplexExotic, SimpleExotic:Digital), not '" + value + "'");
        }
    }

    /**
     * Checks a seed case ID, the {@code case} column ({@code SEED-TRADE-001}).
     *
     * @throws IllegalStateException when it is not one
     */
    public static String checkCase(String caseId) {
        if (caseId == null || !CASE.matcher(caseId).matches()) {
            throw new IllegalStateException("[Seed] a seed case ID is SEED-<KIND>-<3 digits> (SEED-TRADE-001), not '"
                    + caseId + "'");
        }
        return caseId;
    }

    private static void checkDat(String at, String dat) {
        try {
            ProductDatFiles.checkFileName(dat);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(at + ": " + e.getMessage(), e);
        }
    }

    private static void checkName(String at, String name) {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalStateException(at + ": a name is lower case, digits and -");
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() || value.asText().isBlank() ? null : value.asText().trim();
    }

    /** Composition -> Itradeable Type, one to one. */
    public Map<String, String> itradeableTypes() {
        return itradeableTypes;
    }

    /** The variants, name -> setup. */
    public Map<String, String> variants() {
        return variants;
    }

    public Map<String, Event> events() {
        return events;
    }

    /** @throws IllegalStateException when the catalog has no event {@code name} */
    public Event event(String name) {
        Event e = events.get(name);
        if (e == null) throw new IllegalStateException("[Seed] no event '" + name + "' in " + CATALOG);
        return e;
    }

    /**
     * The request of {@code event} on {@code trade}: its E2E case's merged request for the trade's composition, with
     * the seed case's {@code eventRequest} merged over it (objects deeply, {@code null} deletes). Its
     * {@code effectiveFrom}, when it has one, is sent as the trade ticket sends it ({@code 2026-08-03T10:49:38.000Z}).
     *
     * @throws IllegalStateException when the composition is not registered, the case has no request, or its
     *                               {@code effectiveFrom} is not an ISO instant
     */
    public static String eventRequest(Event event, Trade trade) {
        return withEffectiveFrom(mergedEventRequest(event, trade), trade);
    }

    private static String mergedEventRequest(Event event, Trade trade) {
        if (!trade.registered()) {
            throw new IllegalStateException("[Seed] event '" + event.name() + "' on " + key(trade.composition(),
                    trade.productId(), trade.taxonomy()) + ": an event needs a registered composition (its case data is per"
                    + " composition)");
        }
        String caseId = event.caseId().replace(PRODUCT, trade.composition());
        CaseData data = TestData.forCase(caseId);
        if (!data.hasRequest()) {
            throw new IllegalStateException("[Seed] event '" + event.name() + "': case " + caseId + " has no request");
        }
        if (trade.caseEventRequest().isEmpty()) return data.request();
        ObjectNode body = (ObjectNode) Json.parse(data.request());
        return Json.compact(JsonLayers.merge(body, trade.caseEventRequest()));
    }

    /** {@code request} with its {@code effectiveFrom}, when it has one, as the trade ticket sends it. */
    private static String withEffectiveFrom(String request, Trade trade) {
        JsonNode body = Json.parse(request);
        if (!(body instanceof ObjectNode object) || !object.hasNonNull(EFFECTIVE_FROM)) return request;
        String given = object.get(EFFECTIVE_FROM).asText();
        try {
            object.put(EFFECTIVE_FROM, MIFID.format(Instant.parse(given)));
        } catch (DateTimeParseException e) {
            throw new IllegalStateException("[Seed] " + (trade.caseId() != null ? trade.caseId() : trade.setup())
                    + ": " + EFFECTIVE_FROM + " is not an ISO instant (2026-08-03T10:49:38Z): '" + given + "'", e);
        }
        return Json.compact(object);
    }

    // ── Manifest ─────────────────────────────────────────────────────────────

    /** The folder of the manifests, {@code target/seed} under the project. */
    public static Path manifestDir() {
        return ProjectPaths.projectRoot().resolve("target/seed");
    }

    /** The file naming the current run: {@code <pid of the JVM that started it> <run ID>}. */
    static final String RUN_MARKER = "current-run";
    private static final DateTimeFormatter RUN_ID = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static volatile String runId;

    /**
     * Starts a run, unless this JVM belongs to one already: called by {@code SeedTest} in the JVM that forks the
     * features, before any of them runs. The run's ID is its start time ({@code 20261120-153000}); its manifest is
     * {@code manifest-<run ID>.jsonl}, a new file per run.
     */
    public static synchronized String startRun() {
        String current = currentRun();
        if (current != null) return runId = current;
        String id = LocalDateTime.now().format(RUN_ID);
        Path marker = manifestDir().resolve(RUN_MARKER);
        try {
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, ProcessHandle.current().pid() + " " + id, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("[Seed] cannot write " + marker, e);
        }
        return runId = id;
    }

    /**
     * The ID of this JVM's run: the run in {@link #RUN_MARKER} when this JVM or one of its ancestors started it (the
     * forked JVMs of one {@code SeedTest} run share it), otherwise a new run ({@link #startRun()}).
     */
    public static String runId() {
        String id = runId;
        return id != null ? id : startRun();
    }

    /** The run of the marker when this JVM or an ancestor wrote it, or {@code null}. */
    private static String currentRun() {
        Path marker = manifestDir().resolve(RUN_MARKER);
        if (!Files.isRegularFile(marker)) return null;
        String[] parts;
        try {
            parts = Files.readString(marker, StandardCharsets.UTF_8).trim().split(" ");
        } catch (IOException e) {
            return null;
        }
        if (parts.length != 2) return null;
        long pid;
        try {
            pid = Long.parseLong(parts[0]);
        } catch (NumberFormatException e) {
            return null;
        }
        ProcessHandle process = ProcessHandle.current();
        for (int depth = 0; process != null && depth < 10; depth++) {
            if (process.pid() == pid) return parts[1];
            process = process.parent().orElse(null);
        }
        return null;
    }

    /** Forgets this JVM's run, for the tests. */
    static synchronized void forgetRun() {
        runId = null;
    }

    /** The manifest of this JVM's run, {@code manifest-<run ID>.jsonl}. */
    public static Path manifestFile() {
        return manifestDir().resolve("manifest-" + runId() + ".jsonl");
    }

    /**
     * Appends {@code entry} as one line to the run's manifest, under a file lock: the seed features run in parallel
     * JVMs.
     */
    public static void record(ObjectNode entry) {
        Path file = manifestFile();
        byte[] line = (Json.compact(entry) + "\n").getBytes(StandardCharsets.UTF_8);
        try {
            Files.createDirectories(file.getParent());
            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND);
                 FileLock ignored = channel.lock()) {
                channel.write(ByteBuffer.wrap(line));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("[Seed] cannot write " + file, e);
        }
    }

    /** The manifests in {@code dir}, oldest run first. */
    public static List<Path> manifests(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (var list = Files.list(dir)) {
            return list.filter(p -> p.getFileName().toString().matches("manifest-.*\\.jsonl")).sorted().toList();
        }
    }

    /** The entries of one manifest, line by line. */
    public static List<JsonNode> readManifest(Path file) throws IOException {
        List<JsonNode> out = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) out.add(Json.parse(line));
        }
        return out;
    }

    /** Every entry of the manifests in {@code dir}, run by run, line by line. */
    public static List<JsonNode> readManifests(Path dir) throws IOException {
        List<JsonNode> out = new ArrayList<>();
        for (Path file : manifests(dir)) {
            out.addAll(readManifest(file));
        }
        return out;
    }
}
