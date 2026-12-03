package com.example.module.oreo.testdata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads case data ({@code <root><api|ui>/common.json}, {@code <root><api|ui>/<event>.json}; the {@code use} of a
 * layer names a block of either file's {@code shared}) and setup data
 * ({@code <root>setup/<name>.json}) from the classpath. Every file is read, stripped of {@code _comment} and
 * validated once, on first use; results are cached. All errors are {@link IllegalStateException}s naming the
 * file and the key. A repository with a setup fallback reads a setup name it does not have from that one: the
 * SIT seed's setups ({@code seed/setup/}) extend the E2E's ({@code data/setup/}), which never see them.
 */
public final class TestDataRepository {

    private static final Set<String> COMMON_KEYS = Set.of("shared", "sharedSources");
    private static final Pattern EVENT_NAME = Pattern.compile("[a-z0-9]+(_[a-z0-9]+)*");
    private static final Set<String> BLOCK_KEYS = Set.of("request", "dynamicFields", "sharedFragments");
    private static final Set<String> EVENT_KEYS = Set.of("shared", "defaults", "byProduct", "cases");
    private static final Set<String> LAYER_KEYS = Set.of("use", "request", "dynamicFields", "sharedFragments",
            "expectedBase", "datFile", "productId");
    private static final Set<String> ROW_KEYS = Set.of("id", "use", "request", "dynamicFields", "sharedFragments",
            "expectedBase", "datFile", "productId", "byProduct");
    private static final Pattern RESPONSE_PATH = Pattern.compile("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*");
    /** A rule path that starts at a shared part: {@code {basic}.dealDate}, {@code {instrument}} (the whole part). */
    private static final Pattern PART_NAME = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern PART_RULE = Pattern.compile("\\{([A-Za-z0-9_-]+)}([.\\[].*)?");
    private static final Set<String> SETUP_KEYS = Set.of("extends", "request", "response", "byProduct", "dat");
    /** The SIT seed's root ({@code SeedData}): only its setups, {@code seed/setup/}, name a dat file. */
    private static final String SEED_ROOT = "seed/";
    private static final Pattern SETUP_NAME = Pattern.compile("[a-z0-9][a-z0-9-]*");
    /** A {@code use} entry {@code setup/<name>}: the request of setup data {@code <name>} as a block. */
    static final String SETUP_USE = "setup/";

    private final String root;
    /** Where a setup name not in {@code <root>setup/} is read from, {@code null} for nowhere. */
    private final TestDataRepository setupFallback;
    private final ConcurrentHashMap<String, Optional<ObjectNode>> files = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CaseData> cases = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SetupData> setups = new ConcurrentHashMap<>();

    /** @param classpathRoot the folder holding {@code api/}, {@code ui/} and {@code setup/}, e.g. {@code "data/"} */
    public TestDataRepository(String classpathRoot) {
        this(classpathRoot, null);
    }

    /**
     * @param classpathRoot the folder holding {@code setup/} (and {@code api/}, {@code ui/})
     * @param setupFallback where a setup name not in {@code <root>setup/} is read from, so that a setup of this root
     *        may extend one of the fallback's; a name in both is an error: neither replaces the other
     */
    public TestDataRepository(String classpathRoot, TestDataRepository setupFallback) {
        this.root = classpathRoot.endsWith("/") ? classpathRoot : classpathRoot + "/";
        this.setupFallback = setupFallback;
    }

    // ── Case data ────────────────────────────────────────────────────────────

    /** The merged data of a case; a case without a row runs on the defaults, a case without an event file has none. */
    public CaseData forCase(String caseId) {
        CaseData cached = cases.get(caseId);
        if (cached != null) return cached;
        CaseData built = build(parseCaseId(caseId));
        CaseData previous = cases.putIfAbsent(caseId, built);
        return previous != null ? previous : built;
    }

    private static CaseId parseCaseId(String caseId) {
        try {
            return CaseId.parse(caseId);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("[TestData] " + e.getMessage(), e);
        }
    }

    private CaseData build(CaseId id) {
        String eventPath = root + id.channelDir() + "/" + id.eventFile() + ".json";
        Optional<ObjectNode> eventFile = eventFile(id, eventPath);
        Merged merged = new Merged();
        if (eventFile.isEmpty()) {
            return merged.toCaseData(id, eventPath);
        }
        ObjectNode event = eventFile.get();
        Map<String, JsonNode> shared = sharedBlocks(id.channelDir());
        event.path("shared").properties().forEach(e -> shared.put(e.getKey(), e.getValue()));
        String file = id.eventFile() + ".json";

        apply(merged, objectOrNull(event.get("defaults")), file + " defaults", shared, eventPath, id.product());
        if (id.product() != null) {
            apply(merged, objectOrNull(event.path("byProduct").get(id.product())),
                    file + " byProduct " + id.product(), shared, eventPath, id.product());
        }
        ObjectNode row = rowFor(id, event, eventPath);
        if (row != null) {
            String rowId = row.get("id").asText();
            apply(merged, row, "row " + rowId, shared, eventPath, id.product());
            if (id.product() != null) {
                apply(merged, objectOrNull(row.path("byProduct").get(id.product())),
                        "row " + rowId + " byProduct " + id.product(), shared, eventPath, id.product());
            }
        }
        checkDatFileExists(merged, id, eventPath);
        return merged.toCaseData(id, eventPath);
    }

    /** The {@code datFile} the layers chose is a file of the case's product (a case without a product: by its step). */
    private void checkDatFileExists(Merged merged, CaseId id, String eventPath) {
        if (merged.datFile == null || id.product() == null) return;
        String datPath = root + "dat/" + id.product() + "/" + merged.datFile;
        if (classLoader().getResource(datPath) == null) {
            throw error(eventPath, merged.datFileFrom + " datFile", "no dat file " + datPath
                    + " on the classpath: a variant is a file of the product's folder");
        }
    }

    private ObjectNode rowFor(CaseId id, ObjectNode event, String eventPath) {
        ObjectNode found = null;
        for (JsonNode row : event.path("cases")) {
            if (id.matchesRow(row.get("id").asText())) {
                if (found != null) {
                    throw error(eventPath, "cases", "case " + id.raw() + " is matched by two rows, '"
                            + found.get("id").asText() + "' and '" + row.get("id").asText()
                            + "': one scenario, one row (put product differences into the row's byProduct)");
                }
                found = (ObjectNode) row;
            }
        }
        return found;
    }

    /**
     * Applies one layer: its {@code use} blocks in order, then its own {@code request}, {@code dynamicFields},
     * {@code sharedFragments} and {@code expectedBase}. A {@code use} entry {@code setup/<name>} is the request of
     * that setup data ({@code extends} included, {@code ${date:...}} still unresolved: the case resolves them), for
     * the case's {@code product} (its {@code byProduct}) when it has one.
     */
    private void apply(Merged merged, ObjectNode layer, String label, Map<String, JsonNode> shared, String path,
                       String product) {
        if (layer == null) return;
        List<String> uses = new ArrayList<>();
        for (JsonNode use : layer.path("use")) {
            String name = use.asText();
            JsonNode block = name.startsWith(SETUP_USE) ? setupBlock(name, path, label, product) : shared.get(name);
            if (block == null) {
                throw error(path, label + " use", "no shared block '" + name + "' in common.json or this file "
                        + shared.keySet());
            }
            merged.add(block);
            uses.add(name);
        }
        merged.add(layer);
        if (layer.has("datFile")) {
            merged.datFile = layer.get("datFile").isNull() ? null : layer.get("datFile").asText();
            merged.datFileFrom = label;
        }
        if (layer.has("productId")) {
            merged.productId = layer.get("productId").isNull() ? null : layer.get("productId").asText();
        }
        merged.layers.add(uses.isEmpty() ? label : label + " (use " + String.join(", ", uses) + ")");
    }

    /**
     * The block of a {@code use} entry {@code setup/<name>}: {@code {"request": <the setup's request>}}, its
     * {@code byProduct} request of {@code product} (null: none) merged over it.
     */
    private ObjectNode setupBlock(String use, String path, String where, String product) {
        SetupData setup;
        try {
            setup = setup(use.substring(SETUP_USE.length())).forProduct(product);
        } catch (IllegalStateException e) {
            throw error(path, where + " use", e.getMessage());
        }
        if (setup.requestNode() == null) {
            throw error(path, where + " use", use + " has no request: data/" + use + ".json");
        }
        ObjectNode block = Json.MAPPER.createObjectNode();
        block.set("request", setup.requestNode().deepCopy());
        return block;
    }

    /** The request, dynamic fields, shared fragments, expected base, dat file and product ID merged so far. */
    private static final class Merged {
        ObjectNode request = Json.MAPPER.createObjectNode();
        final Map<String, String> dynamicFields = new LinkedHashMap<>();
        /** Shared part name -> its file ({@code basic/<product_type>}), from a block such as trade-response-parts. */
        final Map<String, String> partFiles = new LinkedHashMap<>();
        /** Shared part name -> where this event's response holds it ({@code data.trade.basic}). */
        final Map<String, String> partPaths = new LinkedHashMap<>();
        String expectedBase;
        String datFile;
        String datFileFrom;
        String productId;
        final List<String> layers = new ArrayList<>();

        void add(JsonNode part) {
            JsonNode base = part.get("expectedBase");
            if (base != null) {
                expectedBase = base.isNull() ? null : base.asText();
            }
            JsonNode req = part.get("request");
            if (req != null) {
                request = JsonLayers.merge(request, (ObjectNode) req);
            }
            mergeMap(dynamicFields, part.get("dynamicFields"));
            mergeFragments(part.get("sharedFragments"));
        }

        /**
         * {@code sharedFragments}: part name -> its file (a value with {@code /}) or its path in the response (a
         * value without). {@code null} drops every part, a name with {@code null} drops that part, file and path.
         */
        private void mergeFragments(JsonNode layer) {
            if (layer == null) return;
            if (layer.isNull()) {
                partFiles.clear();
                partPaths.clear();
                return;
            }
            for (Map.Entry<String, JsonNode> entry : layer.properties()) {
                String name = entry.getKey();
                if (entry.getValue().isNull()) {
                    partFiles.remove(name);
                    partPaths.remove(name);
                } else if (entry.getValue().asText().contains("/")) {
                    partFiles.put(name, entry.getValue().asText());
                } else {
                    partPaths.put(name, entry.getValue().asText());
                }
            }
        }

        /** {@code null} clears the map; a key with {@code null} removes that key; any other value is set. */
        private static void mergeMap(Map<String, String> into, JsonNode layer) {
            if (layer == null) return;
            if (layer.isNull()) {
                into.clear();
                return;
            }
            for (Map.Entry<String, JsonNode> entry : layer.properties()) {
                if (entry.getValue().isNull()) {
                    into.remove(entry.getKey());
                } else {
                    into.put(entry.getKey(), entry.getValue().asText());
                }
            }
        }

        CaseData toCaseData(CaseId id, String eventPath) {
            for (String name : partFiles.keySet()) {
                if (!partPaths.containsKey(name)) {
                    throw error(eventPath, "sharedFragments." + name, id.raw() + " has the shared part '" + name
                            + "' (" + partFiles.get(name) + ") but not its path in this event's response:"
                            + " \"" + name + "\": \"data.trade." + name + "\", or null when the response has none");
                }
            }
            for (String name : partPaths.keySet()) {
                if (!partFiles.containsKey(name)) {
                    throw error(eventPath, "sharedFragments." + name, id.raw() + " gives the path of '" + name
                            + "', a part no block declares (\"" + name + "\": \"" + name + "/<product_type>\")");
                }
            }
            return new CaseData(id, request, resolveRules(), resolveFragments(id), resolveBase(id), datFile,
                    productId, layers);
        }

        /**
         * The dynamic fields, a path that starts at a shared part ({@code {basic}.dealDate}) made a response path
         * with the part's path in this event ({@code data.trade.basic.dealDate}, {@code data.basic.dealDate}). A case
         * without the part ({@code "sharedFragments": null}) has none of its rules.
         */
        private Map<String, String> resolveRules() {
            Map<String, String> out = new LinkedHashMap<>();
            for (Map.Entry<String, String> rule : dynamicFields.entrySet()) {
                String path = rule.getKey();
                Matcher part = PART_RULE.matcher(path);
                if (part.matches()) {
                    String at = partPaths.get(part.group(1));
                    if (at == null) continue;
                    path = at + (part.group(2) == null ? "" : part.group(2));
                }
                out.put(path, rule.getValue());
            }
            return out;
        }

        /**
         * The shared fragments as response path -> file, {@code <...>} replaced by the case's product; a file that
         * needs a product is left out on a case without one.
         */
        private Map<String, String> resolveFragments(CaseId id) {
            Map<String, String> out = new LinkedHashMap<>();
            for (Map.Entry<String, String> entry : partFiles.entrySet()) {
                String file = entry.getValue();
                if (file.contains("<")) {
                    if (id.product() == null) continue;
                    file = file.replaceAll("<[^>]+>", id.product());
                }
                out.put(partPaths.get(entry.getKey()), file);
            }
            return out;
        }

        /**
         * The base case ID: {@code <...>} replaced by the case's product; none on a case without a product when
         * the value names one, and none when it is the case itself.
         */
        private String resolveBase(CaseId id) {
            if (expectedBase == null) return null;
            String resolved = expectedBase;
            if (resolved.contains("<")) {
                if (id.product() == null) return null;
                resolved = resolved.replaceAll("<[^>]+>", id.product());
            }
            return resolved.equals(id.raw()) ? null : resolved;
        }
    }

    // ── Case data files and their validation ─────────────────────────────────

    private Optional<ObjectNode> eventFile(CaseId id, String path) {
        return load(path, json -> validateEvent(json, path, id));
    }

    private Map<String, JsonNode> sharedBlocks(String channelDir) {
        String path = root + channelDir + "/common.json";
        Optional<ObjectNode> common = load(path, json -> validateCommon(json, path, channelDir));
        Map<String, JsonNode> blocks = new LinkedHashMap<>();
        common.ifPresent(c -> c.path("shared").properties().forEach(e -> blocks.put(e.getKey(), e.getValue())));
        return blocks;
    }

    private void validateCommon(ObjectNode common, String path, String channelDir) {
        checkKeys(common, COMMON_KEYS, path, "");
        checkBlocks(common.get("shared"), path, channelDir);
        JsonNode sources = common.get("sharedSources");
        if (sources == null || sources.isNull()) return;
        if (!channelDir.equals("api")) {
            throw error(path, "sharedSources", "sharedSources exist in data/api/ only (UI has no recorded responses)");
        }
        if (!sources.isArray()) {
            throw error(path, "sharedSources", "must be an array of event names (trade_creation), or null");
        }
        Set<String> seen = new HashSet<>();
        for (JsonNode source : sources) {
            if (!source.isTextual() || !EVENT_NAME.matcher(source.asText()).matches()) {
                throw error(path, "sharedSources", "'" + source.asText() + "' is not an event name: the name of an"
                        + " event file without .json, lower case, digits and _ (trade_creation)");
            }
            if (!seen.add(source.asText())) {
                throw error(path, "sharedSources", source.asText() + " is listed twice");
            }
        }
    }

    /**
     * The events {@code compact} takes the shared parts from first, in order ({@code sharedSources} of
     * {@code <channelDir>/common.json}); empty when it names none.
     */
    public List<String> sharedSources(String channelDir) {
        String path = root + channelDir + "/common.json";
        Optional<ObjectNode> common = load(path, json -> validateCommon(json, path, channelDir));
        List<String> out = new ArrayList<>();
        common.ifPresent(c -> c.path("sharedSources").forEach(s -> out.add(s.asText())));
        return List.copyOf(out);
    }

    /** The {@code shared} blocks of {@code common.json} or of an event file. */
    private static void checkBlocks(JsonNode shared, String path, String channelDir) {
        if (shared == null) return;
        requireObject(shared, path, "shared");
        for (Map.Entry<String, JsonNode> block : shared.properties()) {
            String where = "shared." + block.getKey();
            requireObject(block.getValue(), path, where);
            checkKeys((ObjectNode) block.getValue(), BLOCK_KEYS, path, where);
            checkRequest(block.getValue(), path, where);
            checkDynamicFields(block.getValue(), path, where, channelDir);
            checkSharedFragments(block.getValue(), path, where, channelDir);
        }
    }

    private void validateEvent(ObjectNode event, String path, CaseId id) {
        String channelDir = id.channelDir();
        Set<String> shared = new TreeSet<>(sharedBlocks(channelDir).keySet());
        checkKeys(event, EVENT_KEYS, path, "");
        checkBlocks(event.get("shared"), path, channelDir);
        for (Map.Entry<String, JsonNode> block : event.path("shared").properties()) {
            if (!shared.add(block.getKey())) {
                throw error(path, "shared." + block.getKey(), "a block of that name is in " + channelDir
                        + "/common.json too: give this one another name");
            }
        }
        JsonNode defaults = event.get("defaults");
        if (defaults != null) {
            checkLayer(defaults, LAYER_KEYS, path, "defaults", shared, id);
        }
        checkByProduct(event.get("byProduct"), path, "byProduct", shared, id);
        JsonNode rows = event.get("cases");
        if (rows == null) return;
        if (!rows.isArray()) {
            throw error(path, "cases", "must be an array of rows");
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            JsonNode row = rows.get(i);
            String where = "cases[" + i + "]";
            JsonNode rowId = row.get("id");
            if (rowId == null || !rowId.isTextual()) {
                throw error(path, where + ".id", "every row needs an id (the case ID as written in the feature)");
            }
            where = "row " + rowId.asText();
            checkCaseIdPattern(rowId.asText(), id, path, where, "a row");
            if (!seen.add(rowId.asText())) {
                throw error(path, where, "the row ID appears twice");
            }
            checkLayer(row, ROW_KEYS, path, where, shared, id);
            checkByProduct(row.get("byProduct"), path, where + " byProduct", shared, id);
        }
    }

    /** A row ID or an {@code expectedBase}: written like a row ID, a case of this file's event and channel. */
    private static void checkCaseIdPattern(String value, CaseId id, String path, String where, String what) {
        CaseId example;
        try {
            CaseId.checkRowId(value);
            example = CaseId.parse(value.replaceAll("<[^>]+>", ProductDatFiles.values()[0].name()));
        } catch (IllegalArgumentException e) {
            throw error(path, where, e.getMessage());
        }
        if (!example.event().equals(id.event()) || !example.channel().equals(id.channel())) {
            throw error(path, where, what + " of " + id.eventFile() + ".json must be a TC-" + id.event() + "-..."
                    + id.channel() + "-NNN case");
        }
    }

    private void checkByProduct(JsonNode byProduct, String path, String where, Set<String> shared, CaseId id) {
        if (byProduct == null) return;
        requireObject(byProduct, path, where);
        Set<String> products = new LinkedHashSet<>();
        for (ProductDatFiles p : ProductDatFiles.values()) products.add(p.name());
        for (Map.Entry<String, JsonNode> entry : byProduct.properties()) {
            if (!products.contains(entry.getKey())) {
                throw error(path, where + "." + entry.getKey(), "not a product of ProductDatFiles " + products);
            }
            checkLayer(entry.getValue(), LAYER_KEYS, path, where + "." + entry.getKey(), shared, id);
        }
    }

    private void checkLayer(JsonNode layer, Set<String> allowed, String path, String where, Set<String> shared,
                            CaseId id) {
        String channelDir = id.channelDir();
        requireObject(layer, path, where);
        checkKeys((ObjectNode) layer, allowed, path, where);
        JsonNode use = layer.get("use");
        if (use != null) {
            if (!use.isArray()) {
                throw error(path, where + ".use", "must be an array of shared block names or setup/<name>");
            }
            for (JsonNode name : use) {
                if (name.isTextual() && name.asText().startsWith(SETUP_USE)) {
                    setupBlock(name.asText(), path, where, null);
                } else if (!name.isTextual() || !shared.contains(name.asText())) {
                    throw error(path, where + ".use", "no shared block " + name + " in "
                            + channelDir + "/common.json or this file's shared " + shared
                            + " (setup data is setup/<name>)");
                }
            }
        }
        checkRequest(layer, path, where);
        checkDynamicFields(layer, path, where, channelDir);
        checkSharedFragments(layer, path, where, channelDir);
        checkExpectedBase(layer, path, where, id);
        checkDatFile(layer, path, where);
        checkProductId(layer, path, where);
    }

    private static void checkProductId(JsonNode layer, String path, String where) {
        JsonNode productId = layer.get("productId");
        if (productId == null || productId.isNull()) return;
        if (!productId.isTextual() || productId.asText().isBlank()) {
            throw error(path, where + ".productId", "must be a product ID, or null for the composition's default"
                    + " (ProductDatFiles)");
        }
    }

    private static void checkDatFile(JsonNode layer, String path, String where) {
        JsonNode datFile = layer.get("datFile");
        if (datFile == null || datFile.isNull()) return;
        try {
            ProductDatFiles.checkFileName(datFile.isTextual() ? datFile.asText() : null);
        } catch (IllegalArgumentException e) {
            throw error(path, where + ".datFile", e.getMessage() + "; or null for the product's default");
        }
    }

    private static void checkExpectedBase(JsonNode layer, String path, String where, CaseId id) {
        JsonNode base = layer.get("expectedBase");
        if (base == null) return;
        if (!id.channelDir().equals("api")) {
            throw error(path, where + ".expectedBase", "expectedBase exists in data/api/ only (UI has no recorded responses)");
        }
        if (base.isNull()) return;
        if (!base.isTextual()) {
            throw error(path, where + ".expectedBase", "must be a case ID (with <product_type> for the case's product) or null");
        }
        checkCaseIdPattern(base.asText(), id, path, where + ".expectedBase", "expectedBase");
    }

    private static void checkRequest(JsonNode part, String path, String where) {
        JsonNode request = part.get("request");
        if (request == null) return;
        if (!request.isObject()) {
            throw error(path, where + ".request", "must be a JSON object (the request body or the form values)");
        }
        checkValues(request, path, where + ".request");
    }

    /** The {@code ${date:...}} placeholders of a request or a response. */
    private static void checkValues(JsonNode part, String path, String where) {
        try {
            DataPlaceholders.check(part);
        } catch (IllegalArgumentException e) {
            throw error(path, where, e.getMessage());
        }
    }

    private static void checkDynamicFields(JsonNode part, String path, String where, String channelDir) {
        JsonNode dyn = part.get("dynamicFields");
        if (dyn == null) return;
        if (!channelDir.equals("api")) {
            throw error(path, where + ".dynamicFields", "dynamicFields exist in data/api/ only (UI has no recorded responses)");
        }
        if (dyn.isNull()) return;
        if (!dyn.isObject()) {
            throw error(path, where + ".dynamicFields", "must be an object of path -> rule, or null");
        }
        for (Map.Entry<String, JsonNode> rule : dyn.properties()) {
            if (rule.getKey().startsWith("{") && !PART_RULE.matcher(rule.getKey()).matches()) {
                throw error(path, where + ".dynamicFields." + rule.getKey(),
                        "a path that starts at a shared part is {<part>} then the path inside it ({basic}.dealDate)");
            }
            if (!rule.getValue().isTextual() && !rule.getValue().isNull()) {
                throw error(path, where + ".dynamicFields." + rule.getKey(),
                        "a rule is a string (type, type-tree, regex:<pattern>, var:<name>, request:<path>, ignore)"
                                + " or null");
            }
            String text = rule.getValue().asText("");
            if (text.startsWith(ResponseMasker.REQUEST_PREFIX)) {
                try {
                    ResponseMasker.checkRequestPath(text.substring(ResponseMasker.REQUEST_PREFIX.length()), where);
                } catch (IllegalStateException e) {
                    throw error(path, where + ".dynamicFields." + rule.getKey(), e.getMessage());
                }
            }
        }
    }

    private static void checkSharedFragments(JsonNode part, String path, String where, String channelDir) {
        JsonNode fragments = part.get("sharedFragments");
        if (fragments == null) return;
        if (!channelDir.equals("api")) {
            throw error(path, where + ".sharedFragments",
                    "sharedFragments exist in data/api/ only (UI has no recorded responses)");
        }
        if (fragments.isNull()) return;
        if (!fragments.isObject()) {
            throw error(path, where + ".sharedFragments",
                    "must be an object of part name -> its file (basic/<product_type>) or its path (data.trade.basic),"
                            + " or null");
        }
        for (Map.Entry<String, JsonNode> entry : fragments.properties()) {
            String at = where + ".sharedFragments." + entry.getKey();
            if (!PART_NAME.matcher(entry.getKey()).matches()) {
                throw error(path, at, "the key is the part's name (basic, instrument), not a path: \""
                        + entry.getKey().replaceAll(".*\\.", "") + "\": \"" + entry.getKey() + "\"");
            }
            JsonNode value = entry.getValue();
            if (value.isNull()) continue;
            String text = value.isTextual() ? value.asText() : "";
            boolean file = text.contains("/") && SharedFragments.isName(text.replaceAll("<[^>]+>", "P"));
            if (!file && !RESPONSE_PATH.matcher(text).matches()) {
                throw error(path, at, "the value is the part's file, words of letters, digits, _ or - joined by /"
                        + " with <product_type> for the case's product (basic/<product_type>), or its path in the"
                        + " response, keys joined by '.' (data.trade.basic), or null");
            }
        }
    }

    /**
     * Loads and validates {@code <root><channelDir>/common.json} and, unless {@code eventFile} is {@code null},
     * {@code <root><channelDir>/<eventFile>.json}, as {@link #forCase} does (for the offline checks, which list
     * the files themselves).
     */
    public void validate(String channelDir, String eventFile) {
        sharedBlocks(channelDir);
        if (eventFile == null) return;
        String channel = channelDir.toUpperCase(Locale.ROOT);
        String event = eventFile.toUpperCase(Locale.ROOT).replace('_', '-');
        CaseId any = new CaseId("TC-" + event + "-" + channel + "-000", event, null, channel, "000");
        String path = root + channelDir + "/" + eventFile + ".json";
        if (eventFile(any, path).isEmpty()) {
            throw new IllegalStateException("[TestData] " + path + " not found on the classpath");
        }
    }

    // ── Setup data ───────────────────────────────────────────────────────────

    /**
     * The setup payload {@code <root>setup/<name>.json}, with its {@code extends} chain merged under it: one parent, or
     * a list of parents merged in order.
     */
    public SetupData setup(String name) {
        SetupData cached = setups.get(name);
        if (cached != null) return cached;
        SetupData built = resolveSetup(name, new ArrayList<>());
        SetupData previous = setups.putIfAbsent(name, built);
        return previous != null ? previous : built;
    }

    private SetupData resolveSetup(String name, List<String> chain) {
        if (name == null || !SETUP_NAME.matcher(name).matches()) {
            throw new IllegalStateException("[TestData] '" + name + "' is not a setup data name"
                    + " (the file name in " + root + "setup/ without .json: lower case, digits and -)"
                    + via(chain));
        }
        if (chain.contains(name)) {
            List<String> loop = new ArrayList<>(chain);
            loop.add(name);
            throw new IllegalStateException("[TestData] setup data extends itself: " + String.join(" -> ", loop));
        }
        String path = setupPath(name);
        Optional<ObjectNode> found = load(path, json -> validateSetup(json, path));
        if (setupFallback != null && setupFallback.hasSetup(name)) {
            if (found.isEmpty()) return setupFallback.setup(name);
            throw new IllegalStateException("[TestData] setup data '" + name + "' is both " + path + " and "
                    + setupFallback.setupPath(name) + ": give " + path + " another name (it may extend the other)"
                    + via(chain));
        }
        ObjectNode file = found.orElseThrow(() -> new IllegalStateException("[TestData] No setup data '" + name
                + "': " + path + (setupFallback == null ? "" : " and " + setupFallback.setupPath(name))
                + " not found" + via(chain)));
        ObjectNode request = objectOrNull(file.get("request"));
        ObjectNode response = objectOrNull(file.get("response"));
        // extends: one setup name, or a list merged in order (each later one over the earlier), then this file;
        // byProduct the same way, product by product
        JsonNode parentNames = file.get("extends");
        ObjectNode parentRequest = null;
        ObjectNode parentResponse = null;
        String dat = null;
        Map<String, ObjectNode> byProduct = new LinkedHashMap<>();
        Map<String, String> byProductDat = new LinkedHashMap<>();
        if (parentNames != null) {
            chain.add(name);
            for (JsonNode parentName : parentNames.isArray() ? parentNames : List.of(parentNames)) {
                SetupData parent = resolveSetup(parentName.asText(), chain);
                parentRequest = under(parentRequest, parent.requestNode());
                parentResponse = under(parentResponse, parent.responseNode());
                if (parent.dat() != null) dat = parent.dat();
                parent.byProductNodes().forEach((product, over) -> byProduct.merge(product, over, SetupData::over));
                byProductDat.putAll(parent.byProductDats());
            }
            chain.removeLast();
        }
        for (Map.Entry<String, JsonNode> e : file.path("byProduct").properties()) {
            ProductPart part = productPart(name, path, e.getKey(), e.getValue(), chain);
            if (part.request() != null) byProduct.merge(e.getKey(), part.request(), SetupData::over);
            if (part.dat() != null) byProductDat.put(e.getKey(), part.dat());
        }
        request = under(parentRequest, request);
        response = under(parentResponse, response);
        if (file.hasNonNull("dat")) dat = file.get("dat").asText();
        return new SetupData(name, path, request, response, byProduct, dat, byProductDat);
    }

    /** A product's own request ({@code null}: none) and dat file ({@code null}: the setup's) in a setup. */
    private record ProductPart(ObjectNode request, String dat) {}

    /**
     * Product {@code product}'s own part in setup {@code name}: the requests of the setups its {@code extends} names
     * (each with its own chain, a list merged in order), then its own {@code request} over them; its dat file the
     * same way, the last one given. A setup named there holds one product's request and dat file: it has no
     * {@code byProduct} of its own.
     */
    private ProductPart productPart(String name, String path, String product, JsonNode entry, List<String> chain) {
        String where = "byProduct." + product;
        ObjectNode request = null;
        String dat = null;
        JsonNode names = entry.get("extends");
        if (names != null) {
            chain.add(name);
            for (JsonNode productSetup : names.isArray() ? names : List.of(names)) {
                SetupData from = resolveSetup(productSetup.asText(), chain);
                if (!from.byProductNodes().isEmpty() || !from.byProductDats().isEmpty()) {
                    throw error(path, where + ".extends", "'" + productSetup.asText() + "' has a byProduct: a setup"
                            + " named here holds the product's request only");
                }
                if (!from.hasRequest()) {
                    throw error(path, where + ".extends", "'" + productSetup.asText() + "' has no request");
                }
                request = under(request, from.requestNode());
                if (from.dat() != null) dat = from.dat();
            }
            chain.removeLast();
        }
        if (entry.hasNonNull("dat")) dat = entry.get("dat").asText();
        return new ProductPart(under(request, objectOrNull(entry.get("request"))), dat);
    }

    private String setupPath(String name) {
        return root + "setup/" + name + ".json";
    }

    /** Whether {@code <root>setup/<name>.json} exists (validated when it does). */
    private boolean hasSetup(String name) {
        String path = setupPath(name);
        return load(path, json -> validateSetup(json, path)).isPresent();
    }

    /** {@code child} merged over {@code parent}. */
    private static ObjectNode under(ObjectNode parent, ObjectNode child) {
        if (child == null) return parent;
        if (parent == null) return child;
        return JsonLayers.merge(parent, child);
    }

    private static String via(List<String> chain) {
        return chain.isEmpty() ? "" : " (extended by " + String.join(" <- ", chain.reversed()) + ")";
    }

    private static void validateSetup(ObjectNode setup, String path) {
        checkKeys(setup, SETUP_KEYS, path, "");
        checkExtends(setup.get("extends"), path, "extends");
        checkDat(setup.get("dat"), path, "dat");
        for (String key : List.of("request", "response")) {
            JsonNode part = setup.get(key);
            if (part == null) continue;
            if (!part.isObject()) {
                throw error(path, key, "must be a JSON object");
            }
            checkValues(part, path, key);
        }
        JsonNode byProduct = setup.get("byProduct");
        if (byProduct == null) return;
        requireObject(byProduct, path, "byProduct");
        // a product the E2E cases register, or one the SIT seed books (the seed's catalog): a setup body serves both
        Set<String> products = new LinkedHashSet<>();
        for (ProductDatFiles p : ProductDatFiles.values()) products.add(p.name());
        for (Map.Entry<String, JsonNode> entry : byProduct.properties()) {
            String where = "byProduct." + entry.getKey();
            if (!products.contains(entry.getKey())
                    && !SeedData.catalog().itradeableTypes().containsKey(entry.getKey())) {
                throw error(path, where, "not a product of ProductDatFiles " + products + " nor a composition of "
                        + SeedData.CATALOG + " itradeableTypes");
            }
            requireObject(entry.getValue(), path, where);
            checkKeys((ObjectNode) entry.getValue(), Set.of("extends", "request", "dat"), path, where);
            JsonNode parents = entry.getValue().get("extends");
            checkExtends(parents, path, where + ".extends");
            JsonNode dat = entry.getValue().get("dat");
            checkDat(dat, path, where + ".dat");
            JsonNode request = entry.getValue().get("request");
            if (request == null && parents == null && dat == null) {
                throw error(path, where, "gives a request (what this product sends differently), the setup file that"
                        + " holds it (extends) or its dat file");
            }
            if (request == null) continue;
            if (!request.isObject()) {
                throw error(path, where + ".request", "must be a JSON object: what this product sends differently");
            }
            checkValues(request, path, where + ".request");
        }
    }

    /** {@code dat}, when given: a dat file name of the seed's {@code seed/dat/<C>/}, in a seed setup only. */
    private static void checkDat(JsonNode dat, String path, String where) {
        if (dat == null) return;
        if (!path.startsWith(SEED_ROOT)) {
            throw error(path, where, "only a setup of the SIT seed (" + SEED_ROOT + "setup/) names a dat file");
        }
        try {
            ProductDatFiles.checkFileName(dat.isTextual() ? dat.asText() : null);
        } catch (IllegalArgumentException e) {
            throw error(path, where, "'" + dat + "' is not a dat file name: a file of the seed's " + SEED_ROOT
                    + "dat/<composition>/, such as FX_TRF.dat, without a folder");
        }
    }

    /** {@code extends}, when given: the name of another setup file, or a non-empty list of them. */
    private static void checkExtends(JsonNode parent, String path, String where) {
        boolean names = parent != null && parent.isArray() && !parent.isEmpty();
        if (names) {
            for (JsonNode name : parent) names &= name.isTextual();
        }
        if (parent != null && !parent.isTextual() && !names) {
            throw error(path, where, "must be the name of another setup file, without .json, or a list of them"
                    + " (merged in order)");
        }
    }

    // ── Files ────────────────────────────────────────────────────────────────

    /** Reads, strips and validates a file once; an absent file is cached as empty. A broken file is never cached. */
    private Optional<ObjectNode> load(String path, Consumer<ObjectNode> validator) {
        Optional<ObjectNode> cached = files.get(path);
        if (cached != null) return cached;
        Optional<ObjectNode> loaded = read(path);
        loaded.ifPresent(validator);
        Optional<ObjectNode> previous = files.putIfAbsent(path, loaded);
        return previous != null ? previous : loaded;
    }

    private static Optional<ObjectNode> read(String path) {
        try (InputStream in = classLoader().getResourceAsStream(path)) {
            if (in == null) return Optional.empty();
            JsonNode json;
            try {
                json = Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IllegalStateException e) {
                throw new IllegalStateException("[TestData] " + path + ": " + e.getMessage(), e);
            }
            if (!json.isObject()) {
                throw error(path, "", "the file must hold a JSON object");
            }
            return Optional.of((ObjectNode) JsonLayers.withoutComments(json));
        } catch (IOException e) {
            throw new IllegalStateException("[TestData] cannot read " + path + ": " + e.getMessage(), e);
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static ClassLoader classLoader() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return loader != null ? loader : TestDataRepository.class.getClassLoader();
    }

    private static void checkKeys(ObjectNode node, Set<String> allowed, String path, String where) {
        for (Map.Entry<String, JsonNode> field : node.properties()) {
            if (!allowed.contains(field.getKey())) {
                throw error(path, where.isEmpty() ? field.getKey() : where + "." + field.getKey(),
                        "unknown key; allowed here: " + new TreeSet<>(allowed) + " and _comment");
            }
        }
    }

    private static void requireObject(JsonNode node, String path, String where) {
        if (!node.isObject()) {
            throw error(path, where, "must be a JSON object");
        }
    }

    private static ObjectNode objectOrNull(JsonNode node) {
        return node instanceof ObjectNode object ? object : null;
    }

    private static IllegalStateException error(String path, String where, String message) {
        return new IllegalStateException("[TestData] " + path + (where.isEmpty() ? "" : " [" + where + "]")
                + ": " + message);
    }
}
