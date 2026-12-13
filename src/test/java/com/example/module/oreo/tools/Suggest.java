package com.example.module.oreo.tools;

import com.example.module.oreo.testdata.CaseData;
import com.example.module.oreo.testdata.CaseId;
import com.example.module.oreo.testdata.ExpectedResponses;
import com.example.module.oreo.testdata.Json;
import com.example.module.oreo.testdata.ProjectPaths;
import com.example.module.oreo.testdata.ResponseSuggestions;
import com.example.module.oreo.testdata.TestData;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * Suggests the {@code dynamicFields} rules and the {@code expectedBase} of one event from its recorded responses
 * ({@code suggest trade_creation}); with {@code --write} it adds the rules to the event's data file, in the layout of
 * the file, and changes nothing else. Run it after a first recording or a re-recording, before {@code compact}: a
 * value that changed since the committed recording is the strongest evidence of a dynamic value, so re-record
 * (OREO_EXPECTED=update) without committing, then suggest. Every suggestion is for a person to judge: written ones in
 * {@code git diff}. A value the request sends as it is is fixed data: printed, never written.
 */
final class Suggest {

    private Suggest() {}

    static int run(String event, boolean write) throws IOException, InterruptedException {
        Path project = ProjectPaths.projectRoot();
        TestDataTool.requireFreshData(project);
        ExpectedResponses files = ExpectedResponses.standard();
        if (!files.events().contains(event)) {
            System.out.println("suggest " + event + ": no such folder of expected files; known: " + files.events());
            return 1;
        }
        Optional<ExpectedResponses> committed = committed(project, files, event);

        Map<String, JsonNode> responses = new TreeMap<>();
        Map<String, List<ResponseSuggestions.Finding>> findings = new TreeMap<>();
        Map<String, String> declaredBase = new TreeMap<>();
        List<String> problems = new ArrayList<>();
        for (CaseId id : files.cases(event)) {
            JsonNode actual;
            CaseData data;
            try {
                actual = Json.parse(files.resolve(id).orElseThrow().json());
                data = TestData.forCase(id.raw());
            } catch (RuntimeException e) {
                problems.add(id.raw() + ": " + e.getMessage());
                continue;
            }
            JsonNode previous = committed.flatMap(c -> previous(c, id)).orElse(null);
            responses.put(id.raw(), actual);
            findings.put(id.raw(), ResponseSuggestions.dynamicValues(actual, previous, data.request(),
                    data.dynamicFields()));
            declaredBase.put(id.raw(), data.expectedBase());
        }

        StringBuilder out = new StringBuilder();
        out.append("Suggestions for ").append(event).append(" (").append(responses.size()).append(" recorded case(s); ")
                .append(committed.isPresent() ? "compared with the committed recordings" : "no committed recordings to compare with")
                .append(write ? "). Judge each one: the rules are written, review git diff.\n"
                        : "). Judge each one; nothing is written (--write writes the rules).\n");
        problems.forEach(p -> out.append("  [problem] ").append(p).append('\n'));

        out.append("\n1. dynamicFields: plain values that look generated\n");
        List<ResponseSuggestions.Rule> rules = ResponseSuggestions.placeRules(findings,
                (c, path) -> ResponseSuggestions.has(responses.get(c), path));
        if (rules.isEmpty()) out.append("  (none: every dynamic value already has a rule)\n");
        for (ResponseSuggestions.Rule rule : rules) {
            out.append("  ").append(rule.layer()).append(": ").append(rule.path()).append(" = ").append(rule.rule())
                    .append("\n      ").append(rule.reason())
                    .append(rule.layer().startsWith("row") ? "" : " (" + rule.cases().size() + " case(s))").append('\n');
        }
        if (!rules.isEmpty()) {
            Path file = project.resolve("src/test/resources/data/api/" + event + ".json");
            String text = Files.readString(file, StandardCharsets.UTF_8);
            JsonNode data = Json.parse(text);
            Edits edits = edits(data, rules, responses);
            out.append("  As data (").append(project.relativize(file).toString().replace('\\', '/')).append("):\n");
            edits.members().forEach((at, members) -> out.append("    ").append(name(data, at)).append(": ")
                    .append(Json.compact(Json.MAPPER.valueToTree(members))).append('\n'));
            edits.left().forEach(left -> out.append("    not as data: ").append(left).append('\n'));
            if (write && !edits.members().isEmpty()) {
                for (Map.Entry<List<Object>, Map<String, String>> edit : edits.members().entrySet()) {
                    text = withMembers(text, edit.getKey(), edit.getValue());
                }
                Files.writeString(file, text, StandardCharsets.UTF_8);
                out.append("  Written. Review git diff, then record again (OREO_EXPECTED=update) and run suggest once"
                        + " more.\n");
            } else if (!edits.members().isEmpty()) {
                out.append("  suggest ").append(event).append(" --write adds them. Then record again"
                        + " (OREO_EXPECTED=update) and run suggest once more.\n");
            }
        }

        out.append("\n2. expectedBase: the base that leaves the fewest characters\n");
        List<ResponseSuggestions.Base> bases = ResponseSuggestions.bases(responses);
        if (bases.isEmpty()) out.append("  (none: no product has two recorded cases)\n");
        boolean keepDeclared = true;
        for (ResponseSuggestions.Base base : bases) {
            String declared = declaredBase.entrySet().stream()
                    .filter(e -> base.product().equals(CaseId.parse(e.getKey()).product()) && e.getValue() != null)
                    .map(Map.Entry::getValue).findFirst().orElse(null);
            out.append("  ").append(base.product()).append(": all full ").append(base.allFull()).append(" characters");
            if (declared != null) {
                Integer with = base.with(declared);
                out.append("; declared ").append(declared).append(" ")
                        .append(with == null ? "(not a recorded case of this product)" : with + " characters");
            }
            out.append("; best ").append(base.worthIt() ? base.caseId() + " " + base.withBase() + " characters"
                    : "no base (no patch is shorter than its full response)").append('\n');
            if (base.worthIt()) {
                base.forms().forEach((c, form) -> out.append("      on the best: ").append(c).append(": ")
                        .append(form).append('\n'));
            }
            keepDeclared &= base.declaredIsGoodEnough(declared);
        }
        String common = ResponseSuggestions.commonBase(bases);
        if (bases.isEmpty()) {
            // reported above: no product has two recorded cases
        } else if (keepDeclared) {
            out.append("  Keep the declared base: it is within 10% of the best for every product, and the plain case"
                    + " is the easier base to read a patch against.\n");
        } else if (bases.stream().noneMatch(ResponseSuggestions.Base::worthIt)) {
            out.append("  No base: leave expectedBase out (or null) and say why in _comment.\n");
        } else if (common != null) {
            out.append("  As data: \"defaults\": { \"expectedBase\": \"").append(common).append("\" }\n");
        } else {
            out.append("  The products differ: name each base in byProduct.<P>.expectedBase, or none.\n");
        }
        out.append("\nMask first, then the base: the base is measured on the recordings as they are."
                + " After changing the data: compact ").append(event).append(", review git diff.");
        System.out.println(out);
        return problems.size();
    }

    // ── the rules as data ────────────────────────────────────────────────────

    /**
     * The members to add, by the object they go in (its path in the event file: keys, and a row's index in
     * {@code cases}), and the rules left out, with why.
     */
    record Edits(Map<List<Object>, Map<String, String>> members, List<String> left) {}

    /**
     * Where each rule goes in the event file {@code data}: a layer's {@code dynamicFields}; on a {@code <product_type>}
     * row, a case's own goes in the row's {@code byProduct.<P>}. A recorded case that inherits a {@code defaults} rule
     * and lacks its path gets it as {@code null} in its row (the whole row's when none of its recorded cases has the
     * path). Never replaced: a path the object has already, an object that is {@code null}, a case without a row.
     */
    static Edits edits(JsonNode data, List<ResponseSuggestions.Rule> rules, Map<String, JsonNode> recorded) {
        Map<List<Object>, Map<String, String>> members = new LinkedHashMap<>();
        List<String> left = new ArrayList<>();
        for (ResponseSuggestions.Rule rule : rules) {
            String what = rule.layer() + ": " + rule.path();
            if (rule.fromRequest()) {
                left.add(what + ": the request sends this value");
                continue;
            }
            if (rule.layer().equals("defaults")) {
                if (!add(data, List.of("defaults", "dynamicFields"), rule.path(), rule.rule(), what, members, left)) {
                    continue;
                }
                Set<String> lacking = new TreeSet<>();
                for (String c : recorded.keySet()) {
                    if (!ResponseSuggestions.has(recorded.get(c), rule.path())) lacking.add(c);
                }
                for (String c : lacking) {
                    if (!inheritsDefaults(data, c)) continue;
                    String nullWhat = "row " + c + ": " + rule.path() + " (the response has no such path)";
                    rowRules(data, c, lacking, recorded.keySet()).ifPresentOrElse(
                            at -> add(data, at, rule.path(), null, nullWhat, members, left),
                            () -> left.add(nullWhat + ": the case has no row; set it to null by hand"));
                }
            } else if (rule.layer().startsWith("byProduct.")) {
                String product = rule.layer().substring("byProduct.".length());
                List<Object> at = List.of("byProduct", product, "dynamicFields");
                add(data, at, rule.path(), rule.rule(), what, members, left);
            } else {
                String c = rule.layer().substring("row ".length());
                rowRules(data, c, Set.of(), recorded.keySet()).ifPresentOrElse(
                        at -> add(data, at, rule.path(), rule.rule(), what, members, left),
                        () -> left.add(what + ": the case has no row; write it by hand"));
            }
        }
        return new Edits(members, left);
    }

    /**
     * The {@code dynamicFields} of the row of {@code caseId}: the row's own when the row is the case's alone, or when
     * {@code same} holds every recorded case of the row; otherwise the row's {@code byProduct.<P>}: a
     * {@code <product_type>} row is also the products not recorded yet. Empty without a row.
     */
    private static Optional<List<Object>> rowRules(JsonNode data, String caseId, Set<String> same,
                                                   Set<String> recorded) {
        CaseId id = CaseId.parse(caseId);
        JsonNode rows = data.path("cases");
        for (int i = 0; i < rows.size(); i++) {
            String row = rows.get(i).path("id").asText();
            if (!id.matchesRow(row)) continue;
            boolean whole = id.product() == null || row.equals(caseId)
                    || recorded.stream().filter(r -> CaseId.parse(r).matchesRow(row)).allMatch(same::contains);
            return Optional.of(whole ? List.of("cases", i, "dynamicFields")
                    : List.of("cases", i, "byProduct", id.product(), "dynamicFields"));
        }
        return Optional.empty();
    }

    /** No layer after {@code defaults} clears the case's rules ({@code "dynamicFields": null}). */
    private static boolean inheritsDefaults(JsonNode data, String caseId) {
        CaseId id = CaseId.parse(caseId);
        List<JsonNode> layers = new ArrayList<>();
        if (id.product() != null) layers.add(data.path("byProduct").path(id.product()));
        for (JsonNode row : data.path("cases")) {
            if (!id.matchesRow(row.path("id").asText())) continue;
            layers.add(row);
            if (id.product() != null) layers.add(row.path("byProduct").path(id.product()));
        }
        return layers.stream().noneMatch(layer -> layer.path("dynamicFields").isNull());
    }

    /** Adds the member, or says in {@code left} why not; {@code true} when added. */
    private static boolean add(JsonNode data, List<Object> at, String path, String rule, String what,
                               Map<List<Object>, Map<String, String>> members, List<String> left) {
        JsonNode node = data;
        for (Object step : at) {
            node = step instanceof Integer i ? node.path(i) : node.path((String) step);
            if (!node.isMissingNode() && !node.isContainerNode()) {
                left.add(what + ": " + name(data, at) + " is " + Json.compact(node) + "; write it by hand");
                return false;
            }
        }
        if (node.has(path)) {
            left.add(what + ": " + name(data, at) + " has it already, as " + Json.compact(node.get(path)));
            return false;
        }
        members.computeIfAbsent(at, k -> new LinkedHashMap<>()).put(path, rule);
        return true;
    }

    /** {@code byProduct.FX_TRF.dynamicFields}, {@code cases[TC-...-API-002].dynamicFields}. */
    static String name(JsonNode data, List<Object> at) {
        StringBuilder out = new StringBuilder();
        for (Object step : at) {
            if (step instanceof Integer i) {
                out.append('[').append(data.path("cases").path(i).path("id").asText()).append(']');
            } else {
                out.append(out.isEmpty() ? "" : ".").append(step);
            }
        }
        return out.toString();
    }

    // ── adding to a JSON text in its layout ──────────────────────────────────

    /** The keys that keep their order in a layer or an event file: a new one goes before the first that follows it. */
    private static final List<String> ORDER = List.of("_comment", "shared", "defaults", "byProduct", "cases");

    /**
     * {@code text} with {@code members} (path -> rule, {@code null} for JSON null) added to the object at {@code at};
     * the objects missing on the way are created. A member goes after the last one of the object, before a key that
     * {@link #ORDER} puts after it, one per line in an object written one member per line, on the same line in one
     * written on a line ({@code { "id": ... }}). The rest of the text stays as it is.
     */
    static String withMembers(String text, List<Object> at, Map<String, String> members) {
        int open = skip(text, 0);
        for (int s = 0; s < at.size(); s++) {
            Object step = at.get(s);
            int value = step instanceof Integer i ? element(text, open, i) : member(text, open, (String) step);
            if (value < 0) {
                List<String> missing = at.subList(s, at.size()).stream().map(String.class::cast).toList();
                List<String> inner = missing.subList(1, missing.size());
                return insert(text, open, missing.getFirst(), indent -> object(inner, members, indent));
            }
            open = value;
        }
        for (Map.Entry<String, String> m : members.entrySet()) {
            text = insert(text, open, m.getKey(), indent -> literal(m.getValue()));
        }
        return text;
    }

    /** A member's position in the text: where its key starts, its value starts and ends. */
    private record Member(String key, int keyStart, int valueStart, int valueEnd) {}

    /** {@code text} with the member {@code key} added to the object that opens at {@code open}. */
    private static String insert(String text, int open, String key,
                                 java.util.function.Function<String, String> value) {
        List<Member> members = members(text, open);
        if (members.isEmpty()) {
            int close = skip(text, open + 1);
            return text.substring(0, open) + "{ " + literal(key) + ": " + value.apply(null) + " }"
                    + text.substring(close + 1);
        }
        int first = members.getFirst().keyStart();
        boolean lines = text.substring(open, first).contains("\n");
        String indent = lines ? text.substring(text.lastIndexOf('\n', first) + 1, first) : null;
        String entry = literal(key) + ": " + value.apply(indent);
        String separator = lines ? ",\n" + indent : ", ";
        int rank = ORDER.indexOf(key);
        for (Member m : members) {
            if (rank >= 0 && ORDER.indexOf(m.key()) > rank) {
                return text.substring(0, m.keyStart()) + entry + separator + text.substring(m.keyStart());
            }
        }
        int end = members.getLast().valueEnd();
        return text.substring(0, end) + separator + entry + text.substring(end);
    }

    /**
     * The objects of {@code keys} nested, the innermost holding {@code members}: on one line ({@code indent} null), or
     * one member per line at {@code indent}.
     */
    private static String object(List<String> keys, Map<String, String> members, String indent) {
        List<String> entries = new ArrayList<>();
        if (keys.isEmpty()) {
            members.forEach((k, v) -> entries.add(literal(k) + ": " + literal(v)));
        } else {
            entries.add(literal(keys.getFirst()) + ": "
                    + object(keys.subList(1, keys.size()), members, indent == null ? null : indent + "  "));
        }
        return indent == null ? "{ " + String.join(", ", entries) + " }"
                : "{\n" + indent + "  " + String.join(",\n" + indent + "  ", entries) + "\n" + indent + "}";
    }

    private static String literal(String value) {
        return value == null ? "null" : Json.compact(Json.MAPPER.getNodeFactory().textNode(value));
    }

    private static List<Member> members(String text, int open) {
        List<Member> out = new ArrayList<>();
        int i = skip(text, open + 1);
        while (text.charAt(i) != '}') {
            int keyEnd = end(text, i);
            int value = skip(text, skip(text, keyEnd) + 1);
            int valueEnd = end(text, value);
            out.add(new Member(Json.parse(text.substring(i, keyEnd)).asText(), i, value, valueEnd));
            i = skip(text, valueEnd);
            if (text.charAt(i) == ',') i = skip(text, i + 1);
        }
        return out;
    }

    /** Where the value of {@code key} starts in the object that opens at {@code open}; -1 without the key. */
    private static int member(String text, int open, String key) {
        return members(text, open).stream().filter(m -> m.key().equals(key)).mapToInt(Member::valueStart)
                .findFirst().orElse(-1);
    }

    /** Where element {@code index} starts in the array that opens at {@code open}; -1 past its end. */
    private static int element(String text, int open, int index) {
        int i = skip(text, open + 1);
        for (int n = 0; text.charAt(i) != ']'; n++) {
            if (n == index) return i;
            i = skip(text, end(text, i));
            if (text.charAt(i) == ',') i = skip(text, i + 1);
        }
        return -1;
    }

    /** Just after the JSON value that starts at {@code i}. */
    private static int end(String text, int i) {
        char c = text.charAt(i);
        if (c == '"') {
            int j = i + 1;
            while (text.charAt(j) != '"') j += text.charAt(j) == '\\' ? 2 : 1;
            return j + 1;
        }
        if (c == '{' || c == '[') {
            int depth = 0;
            for (int j = i; ; j++) {
                char d = text.charAt(j);
                if (d == '"') {
                    j = end(text, j) - 1;
                } else if (d == '{' || d == '[') {
                    depth++;
                } else if ((d == '}' || d == ']') && --depth == 0) {
                    return j + 1;
                }
            }
        }
        int j = i;
        while (j < text.length() && ",}] \t\r\n".indexOf(text.charAt(j)) < 0) j++;
        return j;
    }

    private static int skip(String text, int i) {
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) i++;
        return i;
    }

    /** The committed recordings of the event (with the shared parts), in a temporary folder; empty without git. */
    private static Optional<ExpectedResponses> committed(Path project, ExpectedResponses files, String event)
            throws IOException, InterruptedException {
        String prefix = project.relativize(files.root()).toString().replace('\\', '/') + "/";
        Optional<String> listing = git(project, "ls-tree", "-r", "--name-only", "HEAD", "--", prefix + event,
                prefix + "_shared");
        if (listing.isEmpty() || listing.get().isBlank()) return Optional.empty();
        Path tmp = Files.createTempDirectory("oreo-suggest");
        tmp.toFile().deleteOnExit();
        for (String name : listing.get().split("\n")) {
            Optional<String> text = git(project, "show", "HEAD:" + name);
            if (text.isEmpty()) continue;
            Path file = tmp.resolve(name.substring(prefix.length()));
            Files.createDirectories(file.getParent());
            Files.writeString(file, text.get(), StandardCharsets.UTF_8);
        }
        return Optional.of(new ExpectedResponses(tmp));
    }

    private static Optional<JsonNode> previous(ExpectedResponses committed, CaseId id) {
        try {
            return committed.resolve(id).map(r -> Json.parse(r.json()));
        } catch (RuntimeException e) {
            return Optional.empty(); // a committed file that no longer resolves gives no evidence
        }
    }

    private static Optional<String> git(Path project, String... args) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("git", "-C", project.toString()));
        command.addAll(List.of(args));
        Process process;
        try {
            process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            return Optional.empty(); // no git: suggestions from the patterns only
        }
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(30, TimeUnit.SECONDS) || process.exitValue() != 0) return Optional.empty();
        return Optional.of(text);
    }
}
