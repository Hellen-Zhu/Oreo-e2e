package com.example.module.oreo.testdata;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * The data files of these tests are written here, into a temporary folder, and read through a class loader that sees
 * that folder only: the project's own {@code data/} is never read, and no fixture lives under {@code src/test/resources}.
 */
public class TestDataRepositoryTest {

    @ClassRule
    public static final TemporaryFolder TMP = new TemporaryFolder();

    private static URLClassLoader fixtures;

    private final TestDataRepository repo = new TestDataRepository("data/");
    private ClassLoader previousLoader;

    @BeforeClass
    public static void writeFixtures() throws IOException {
        // Shared blocks
        write("api/common.json", """
                { "sharedSources": ["sample_event"],
                  "shared": {
                    "base": { "request": { "basic": { "a": "1", "premium": 10 } } },
                    "extra": { "request": { "basic": { "udf": ["x"] } }, "dynamicFields": { "msg": "type" } } } }""");
        // Every layer
        write("api/sample_event.json", """
                {
                  "defaults": { "use": ["base"], "dynamicFields": { "data.id": "type" },
                    "expectedBase": "TC-SAMPLE-EVENT-<product_type>-API-001" },
                  "byProduct": { "FX_PSCRIPT_TRF": { "request": { "basic": { "premium": null } } } },
                  "cases": [
                    { "id": "TC-SAMPLE-EVENT-<product_type>-API-002", "use": ["extra"],
                      "byProduct": { "FX_PSCRIPT_TRF": { "request": { "basic": { "ccy": "" } }, "expectedBase": null } } },
                    { "id": "TC-SAMPLE-EVENT-API-004", "_comment": "a negative case drops the rules",
                      "request": { "basic": { "a": "2" } }, "dynamicFields": null }
                  ]
                }""");
        // A block of the file's own (lists replace whole), and dates filled in when the case runs
        write("api/block_event.json", """
                {
                  "shared": { "target-amount": { "request": { "data": [
                    { "key": "newCptyName", "value": "A", "type": "Text" },
                    { "key": "novationDate", "value": "${date:T}", "type": "Date" },
                    { "key": "newTargetAmount", "value": 1000, "type": "Numeric" } ] } } },
                  "defaults": { "request": {
                    "data": [
                      { "key": "newCptyName", "value": "A", "type": "Text" },
                      { "key": "novationDate", "value": "${date:T}", "type": "Date" }
                    ],
                    "comments": "settles on ${date:T+2}, booked by ${userName}" } },
                  "byProduct": { "FX_TRF": { "use": ["target-amount"] } },
                  "cases": [
                    { "id": "TC-BLOCK-EVENT-API-003", "_comment": "a case without a product names the block itself",
                      "use": ["target-amount"] }
                  ]
                }""");
        // Dates and times in UTC: the current time, a relative date at a fixed time
        write("api/time_event.json", """
                { "defaults": { "request": { "basic": {
                    "tradeDate": "${date:T}",
                    "effectiveTimestamp": "${datetime:T}",
                    "expiry": "${datetime:T+1}",
                    "valueTime": "${datetime:T+1 09:00}",
                    "cutOff": "cut off at ${datetime:t-2 17:30:15}" } } } }""");
        write("api/bad_datetime.json", """
                { "defaults": { "request": { "basic": { "valueTime": "${datetime:T+1 24:00}" } } } }""");
        // The dat file as case data
        write("api/dat_event.json", """
                {
                  "byProduct": { "FX_CO": { "datFile": "variant.dat" } },
                  "cases": [
                    { "id": "TC-DAT-EVENT-<product_type>-API-002",
                      "byProduct": { "FX_TRF": { "datFile": "variant.dat" }, "FX_CO": { "datFile": null } } },
                    { "id": "TC-DAT-EVENT-FX_TRF-API-003", "datFile": "missing.dat" },
                    { "id": "TC-DAT-EVENT-API-004", "_comment": "no product: the step's product folder", "datFile": "variant.dat" }
                  ]
                }""");
        // The product ID as case data, or null for the composition's default
        write("api/product_id_event.json", """
                {
                  "byProduct": { "FX_CO": { "productId": "FX_PSCRIPT_OTHER" } },
                  "cases": [
                    { "id": "TC-PRODUCT-ID-EVENT-<product_type>-API-002", "byProduct": { "FX_CO": { "productId": null } } },
                    { "id": "TC-PRODUCT-ID-EVENT-API-004", "productId": "FX_TRF_OTHER" }
                  ]
                }""");
        write("api/bad_product_id.json", """
                { "defaults": { "productId": "" } }""");
        // The setup that goes over the trade the case's preconditions book, or null for the product's trade as it is
        write("api/trade_setup_event.json", """
                {
                  "defaults": { "tradeSetup": "udf-only-setup" },
                  "cases": [ { "id": "TC-TRADE-SETUP-EVENT-<product_type>-API-002", "tradeSetup": null } ]
                }""");
        write("api/missing_trade_setup.json", """
                { "defaults": { "tradeSetup": "nope" } }""");
        write("api/bad_trade_setup.json", """
                { "defaults": { "tradeSetup": "response-only-setup" } }""");
        write("dat/FX_TRF/variant.dat", "# a variant dat file of FX_TRF");
        write("dat/FX_CO/variant.dat", "# a variant dat file of FX_CO");
        // Broken event files, one mistake each
        write("api/two_rows.json", """
                { "cases": [ { "id": "TC-TWO-ROWS-<product_type>-API-001" }, { "id": "TC-TWO-ROWS-FX_TRF-API-001" } ] }""");
        write("api/bad_key.json", """
                { "byproduct": {} }""");
        write("api/bad_use.json", """
                { "cases": [ { "id": "TC-BAD-USE-API-009", "use": ["nope"] } ] }""");
        write("api/bad_base.json", """
                { "defaults": { "expectedBase": "TC-OTHER-EVENT-<product_type>-API-001" } }""");
        write("api/bad_date.json", """
                { "defaults": { "request": { "trade": { "tradeDate": "${date:tomorrow}" } } } }""");
        write("api/setup_use_event.json", """
                { "defaults": { "use": ["setup/list-child-setup", "extra"], "request": { "basic": { "c": "3" } } },
                  "cases": [ { "id": "TC-SETUP-USE-EVENT-API-002", "request": { "valueDate": "fixed" } } ] }""");
        write("api/bad_setup_use.json", """
                { "cases": [ { "id": "TC-BAD-SETUP-USE-API-001", "use": ["setup/response-only-setup"] } ] }""");
        write("api/missing_setup_use.json", """
                { "cases": [ { "id": "TC-MISSING-SETUP-USE-API-001", "use": ["setup/nope"] } ] }""");
        write("api/bad_dat.json", """
                { "defaults": { "datFile": "../FX_TRF.dat" } }""");
        write("api/clash_block.json", """
                { "shared": { "base": { "request": { "basic": { "a": "9" } } } } }""");
        // Shared response parts: a block names them and their files, the event gives their paths, a row adds or removes one
        write("api/fragment_event.json", """
                {
                  "shared": {
                    "parts": { "sharedFragments": { "basic": "basic/<product_type>", "instrument": "instrument/<product_type>" } },
                    "trace-part": { "sharedFragments": { "trace": "trace/common" } } },
                  "defaults": { "use": ["parts"],
                    "sharedFragments": { "basic": "data.trade.basic", "instrument": "data.trade.instrument" } },
                  "cases": [
                    { "id": "TC-FRAGMENT-EVENT-<product_type>-API-002", "use": ["trace-part"],
                      "sharedFragments": { "instrument": null, "trace": "data.trade.trace" } },
                    { "id": "TC-FRAGMENT-EVENT-<product_type>-API-003", "sharedFragments": null }
                  ]
                }""");
        // Rules written once against a shared part; this event holds the parts without "trade"
        write("api/part_rules_event.json", """
                {
                  "shared": { "response-parts": {
                    "sharedFragments": { "basic": "basic/<product_type>", "instrument": "instrument/<product_type>" },
                    "dynamicFields": { "{basic}.dealDate": "type", "{instrument}": "type-tree" } } },
                  "defaults": { "use": ["response-parts"], "dynamicFields": { "data.id": "type" },
                    "sharedFragments": { "basic": "data.basic", "instrument": "data.instrument" } },
                  "cases": [
                    { "id": "TC-PART-RULES-EVENT-<product_type>-API-002", "sharedFragments": null },
                    { "id": "TC-PART-RULES-EVENT-<product_type>-API-003", "sharedFragments": { "instrument": null } }
                  ]
                }""");
        write("api/no_path_event.json", """
                { "shared": { "parts": { "sharedFragments": { "basic": "basic/<product_type>" } } },
                  "defaults": { "use": ["parts"] } }""");
        write("api/path_key_event.json", """
                { "defaults": { "sharedFragments": { "data.trade.basic": "basic/<product_type>" } } }""");
        write("api/bad_part_rule.json", """
                { "defaults": { "dynamicFields": { "{basic.dealDate": "type" } } }""");
        write("api/bad_fragment.json", """
                { "defaults": { "sharedFragments": { "basic": "../basic" } } }""");
        // UI: flattening into ctx keys; dynamicFields, expectedBase and sharedFragments are API only
        write("ui/flatten_event.json", """
                { "defaults": { "request": { "basic": { "a": "1" }, "udf": [ { "k": "v" } ] } } }""");
        write("ui/ui_event.json", """
                { "defaults": { "dynamicFields": { "x": "type" } } }""");
        write("ui/ui_base.json", """
                { "defaults": { "expectedBase": "TC-UI-BASE-<product_type>-UI-001" } }""");
        write("ui/ui_fragment.json", """
                { "defaults": { "sharedFragments": { "basic": "basic/<product_type>" } } }""");
        // Setup data
        write("setup/base-setup.json", """
                { "request": { "basic": { "a": "1" } } }""");
        write("setup/child-setup.json", """
                { "extends": "base-setup", "request": { "basic": { "b": "2" } } }""");
        write("setup/list-setup.json", """
                { "request": { "udf": [ { "key": "a", "value": "1" } ], "data": [ { "key": "a", "value": "1" } ],
                               "valueDate": "${date:T-1}" } }""");
        write("setup/list-child-setup.json", """
                { "extends": "list-setup", "request": { "udf": [ { "key": "b", "value": "2" } ],
                                                        "data": [ { "key": "b", "value": "2" } ] } }""");
        write("setup/response-only-setup.json", """
                { "response": { "code": 200 } }""");
        write("setup/udf-only-setup.json", """
                { "request": { "basic": { "udf": [ { "key": "u", "value": "1" } ], "a": "from-udf" } } }""");
        write("setup/two-parents-setup.json", """
                { "extends": ["child-setup", "udf-only-setup"], "request": { "basic": { "c": "3" } } }""");
        write("setup/loop-a.json", """
                { "extends": "loop-b" }""");
        // The SIT seed's setups, beside data/: their own, never the E2E's, which never read them either
        writeAt("seed/setup/seed-base-setup.json", """
                { "request": { "basic": { "a": "1", "b": "2" } } }""");
        writeAt("seed/setup/seed-child-setup.json", """
                { "extends": "seed-base-setup", "request": { "basic": { "s": "1" } } }""");
        writeAt("seed/setup/seed-grandchild-setup.json", """
                { "extends": "seed-child-setup", "request": { "basic": { "g": "1" } } }""");
        writeAt("seed/setup/base-setup.json", """
                { "request": { "basic": { "a": "seed" } } }""");
        writeAt("seed/setup/seed-extends-e2e-setup.json", """
                { "extends": "child-setup" }""");
        // A product's own values: merged over the request for that product, along the extends chain
        write("setup/product-setup.json", """
                { "request": { "basic": { "portfolioId": "P-ALL", "a": "1" } },
                  "byProduct": { "FX_TRF": { "request": { "basic": { "portfolioId": "P-TRF" } } },
                                 "FX_CO": { "request": { "basic": { "portfolioId": "P-CO", "a": null } } },
                                 "FX_ACCUMULATOR": { "request": { "basic": { "portfolioId": "P-ACC" } } } } }""");
        write("setup/product-child-setup.json", """
                { "extends": "product-setup", "request": { "basic": { "b": "2" } },
                  "byProduct": { "FX_TRF": { "request": { "basic": { "c": "3" } } } } }""");
        write("setup/bad-product-setup.json", """
                { "request": { "basic": {} }, "byProduct": { "FX_NOPE": { "request": { "basic": {} } } } }""");
        // a product only the E2E cases register, in a seed setup
        writeAt("seed/setup/seed-e2e-only-product-setup.json", """
                { "request": { "basic": {} }, "byProduct": { "FX_AO": { "request": { "basic": {} } } } }""");
        write("setup/bad-product-part-setup.json", """
                { "request": { "basic": {} }, "byProduct": { "FX_TRF": { "response": { "code": 200 } } } }""");
        // A product's request in a file of its own, in its module's folder (trade-creation/), named by
        // byProduct.<P>.extends
        write("setup/trade-creation/trf-product.json", """
                { "extends": "trf-family", "request": { "basic": { "portfolioId": "P-FILE", "t": "1" } } }""");
        write("setup/trf-family.json", """
                { "request": { "basic": { "family": "trf" } } }""");
        write("setup/product-file-setup.json", """
                { "request": { "basic": { "portfolioId": "P-ALL", "a": "1" } },
                  "byProduct": { "FX_TRF": { "extends": "trade-creation/trf-product" },
                                 "FX_CO": { "extends": ["trade-creation/trf-product", "udf-only-setup"],
                                            "request": { "basic": { "t": "2" } } } } }""");
        write("setup/product-file-child-setup.json", """
                { "extends": "product-file-setup",
                  "byProduct": { "FX_TRF": { "request": { "basic": { "c": "3" } } } } }""");
        write("setup/bad-product-file-setup.json", """
                { "request": { "basic": {} }, "byProduct": { "FX_TRF": { "extends": "product-setup" } } }""");
        write("setup/bad-product-no-request-setup.json", """
                { "request": { "basic": {} }, "byProduct": { "FX_TRF": { "extends": "response-only-setup" } } }""");
        write("setup/bad-product-empty-setup.json", """
                { "request": { "basic": {} }, "byProduct": { "FX_TRF": {} } }""");
        write("setup/bad-product-extends-setup.json", """
                { "request": { "basic": {} }, "byProduct": { "FX_TRF": { "extends": [] } } }""");
        write("setup/product-loop-setup.json", """
                { "request": { "basic": {} }, "byProduct": { "FX_TRF": { "extends": "product-loop-setup" } } }""");
        // The dat file a seed setup's trade is booked with: its own, a product's, along the chain; the seed's only
        writeAt("seed/setup/seed-dat-product.json", """
                { "request": { "basic": { "t": "1" } }, "dat": "event-trade.dat" }""");
        writeAt("seed/setup/seed-dat-setup.json", """
                { "extends": "seed-base-setup", "dat": "all.dat",
                  "byProduct": { "FX_TRF": { "extends": "seed-dat-product" }, "FX_CO": { "dat": "co.dat" },
                                 "FX_FSB": { "request": { "basic": { "f": "1" } } } } }""");
        writeAt("seed/setup/seed-dat-child-setup.json", """
                { "extends": "seed-dat-setup",
                  "byProduct": { "FX_TRF": { "request": { "basic": { "c": "3" } } } } }""");
        writeAt("seed/setup/seed-bad-dat-setup.json", """
                { "request": { "basic": {} }, "dat": "FX_TRF/a.dat" }""");
        write("setup/bad-dat-setup.json", """
                { "request": { "basic": {} }, "dat": "a.dat" }""");
        write("api/setup_by_product.json", """
                { "defaults": { "use": ["setup/product-child-setup"] } }""");
        write("setup/loop-b.json", """
                { "extends": "loop-a" }""");

        // No parent: a resource is looked up in the temporary folder only, never in target/test-classes
        fixtures = new URLClassLoader(new URL[] {TMP.getRoot().toURI().toURL()}, null);
    }

    private static void write(String path, String content) throws IOException {
        writeAt("data/" + path, content);
    }

    private static void writeAt(String path, String content) throws IOException {
        Path file = TMP.getRoot().toPath().resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    @Before
    public void readFixtures() {
        previousLoader = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(fixtures);
    }

    @After
    public void restoreClassLoader() {
        Thread.currentThread().setContextClassLoader(previousLoader);
    }

    private static void assertJson(String expected, String actual) {
        assertEquals(Json.parse(expected), Json.parse(actual));
    }

    /** Today in UTC plus {@code days}, as {@code ${date:T+days}} gives it. */
    private static String day(int days) {
        return LocalDate.now(ZoneOffset.UTC).plusDays(days).toString();
    }

    private static void assertFailsWith(Runnable load, String... parts) {
        try {
            load.run();
            fail("expected an IllegalStateException");
        } catch (IllegalStateException e) {
            for (String part : parts) {
                assertTrue(e.getMessage(), e.getMessage().contains(part));
            }
        }
    }

    @Test
    public void caseWithoutRowRunsOnDefaults() {
        CaseData data = repo.forCase("TC-SAMPLE-EVENT-FX_TRF-API-001");
        assertJson("{\"basic\":{\"a\":\"1\",\"premium\":10}}", data.request());
        assertEquals(Map.of("data.id", "type"), data.dynamicFields());
        assertEquals(List.of("sample_event.json defaults (use base)"), data.layers());
    }

    @Test
    public void allLayersInOrder() {
        CaseData data = repo.forCase("TC-SAMPLE-EVENT-FX_PSCRIPT_TRF-API-002");
        assertJson("{\"basic\":{\"a\":\"1\",\"udf\":[\"x\"],\"ccy\":\"\"}}", data.request());
        assertEquals(List.of(
                "sample_event.json defaults (use base)",
                "sample_event.json byProduct FX_PSCRIPT_TRF",
                "row TC-SAMPLE-EVENT-<product_type>-API-002 (use extra)",
                "row TC-SAMPLE-EVENT-<product_type>-API-002 byProduct FX_PSCRIPT_TRF"), data.layers());
        assertEquals(Map.of("data.id", "type", "msg", "type"), data.dynamicFields());
    }

    @Test
    public void caseWithoutProductSkipsByProduct() {
        CaseData data = repo.forCase("TC-SAMPLE-EVENT-API-004");
        assertJson("{\"basic\":{\"a\":\"2\",\"premium\":10}}", data.request());
        assertTrue(data.dynamicFields().isEmpty());
    }

    @Test
    public void missingEventFileMeansNoData() {
        CaseData data = repo.forCase("TC-NO-SUCH-EVENT-FX_TRF-UI-001");
        assertFalse(data.hasRequest());
        assertEquals("{}", data.request());
        assertTrue(data.layers().isEmpty());
    }

    @Test
    public void flattensLikeTheOldRecord() {
        Map<String, String> fields = repo.forCase("TC-FLATTEN-EVENT-FX_TRF-UI-001").flattenRequest();
        assertEquals(Map.of("basic.a", "1", "udf[0].k", "v"), fields);
    }

    @Test(expected = IllegalStateException.class)
    public void unknownKeyIsAnError() {
        repo.forCase("TC-BAD-KEY-FX_TRF-API-001");
    }

    @Test(expected = IllegalStateException.class)
    public void twoMatchingRowsIsAnError() {
        repo.forCase("TC-TWO-ROWS-FX_TRF-API-001");
    }

    @Test(expected = IllegalStateException.class)
    public void unknownSharedBlockIsAnError() {
        repo.forCase("TC-BAD-USE-API-009");
    }

    @Test(expected = IllegalStateException.class)
    public void dynamicFieldsRejectedInUi() {
        repo.forCase("TC-UI-EVENT-FX_TRF-UI-001");
    }

    @Test
    public void expectedBaseFollowsTheProduct() {
        assertEquals("TC-SAMPLE-EVENT-FX_TRF-API-001", repo.forCase("TC-SAMPLE-EVENT-FX_TRF-API-002").expectedBase());
    }

    @Test
    public void baseCaseHasNoBase() {
        assertNull(repo.forCase("TC-SAMPLE-EVENT-FX_TRF-API-001").expectedBase());
    }

    @Test
    public void caseWithoutProductHasNoBase() {
        assertNull(repo.forCase("TC-SAMPLE-EVENT-API-004").expectedBase());
    }

    @Test
    public void nullRemovesTheBase() {
        assertNull(repo.forCase("TC-SAMPLE-EVENT-FX_PSCRIPT_TRF-API-002").expectedBase());
    }

    @Test(expected = IllegalStateException.class)
    public void baseInAnotherEventIsAnError() {
        repo.forCase("TC-BAD-BASE-FX_TRF-API-002");
    }

    @Test(expected = IllegalStateException.class)
    public void expectedBaseRejectedInUi() {
        repo.forCase("TC-UI-BASE-FX_TRF-UI-002");
    }

    @Test
    public void sharedFragmentsFollowTheProduct() {
        assertEquals(Map.of("data.trade.basic", "basic/FX_TRF", "data.trade.instrument", "instrument/FX_TRF"),
                repo.forCase("TC-FRAGMENT-EVENT-FX_TRF-API-001").sharedFragments());
    }

    @Test
    public void rowAddsAndRemovesSharedFragments() {
        assertEquals(Map.of("data.trade.basic", "basic/FX_CO", "data.trade.trace", "trace/common"),
                repo.forCase("TC-FRAGMENT-EVENT-FX_CO-API-002").sharedFragments());
        assertEquals(Map.of(), repo.forCase("TC-FRAGMENT-EVENT-FX_TRF-API-003").sharedFragments());
    }

    @Test
    public void caseWithoutProductSkipsProductFragments() {
        assertEquals(Map.of(), repo.forCase("TC-FRAGMENT-EVENT-API-009").sharedFragments());
    }

    @Test
    public void ruleOnASharedPartTakesThePathTheEventGivesThePart() {
        assertEquals(Map.of("data.basic.dealDate", "type", "data.instrument", "type-tree", "data.id", "type"),
                repo.forCase("TC-PART-RULES-EVENT-FX_TRF-API-001").dynamicFields());
    }

    @Test(expected = IllegalStateException.class)
    public void partWithoutItsPathIsAnError() {
        repo.forCase("TC-NO-PATH-EVENT-FX_TRF-API-001");
    }

    @Test(expected = IllegalStateException.class)
    public void pathAsKeyIsAnError() {
        repo.forCase("TC-PATH-KEY-EVENT-FX_TRF-API-001");
    }

    @Test
    public void partTakesThePathTheEventGives() {
        assertEquals(Map.of("data.basic", "basic/FX_TRF", "data.instrument", "instrument/FX_TRF"),
                repo.forCase("TC-PART-RULES-EVENT-FX_TRF-API-001").sharedFragments());
    }

    @Test
    public void caseWithoutThePartHasNoneOfItsRules() {
        assertEquals(Map.of("data.id", "type"), repo.forCase("TC-PART-RULES-EVENT-FX_TRF-API-002").dynamicFields());
        assertEquals(Map.of("data.basic.dealDate", "type", "data.id", "type"),
                repo.forCase("TC-PART-RULES-EVENT-FX_TRF-API-003").dynamicFields());
    }

    @Test(expected = IllegalStateException.class)
    public void malformedPartRuleIsAnError() {
        repo.forCase("TC-BAD-PART-RULE-FX_TRF-API-001");
    }

    @Test(expected = IllegalStateException.class)
    public void badFragmentNameIsAnError() {
        repo.forCase("TC-BAD-FRAGMENT-FX_TRF-API-001");
    }

    @Test(expected = IllegalStateException.class)
    public void sharedFragmentsRejectedInUi() {
        repo.forCase("TC-UI-FRAGMENT-FX_TRF-UI-001");
    }

    @Test
    public void productThatUsesTheFilesBlockGetsItsWholeList() {
        CaseData data = repo.forCase("TC-BLOCK-EVENT-FX_TRF-API-001");
        assertJson("{\"data\":[{\"key\":\"newCptyName\",\"value\":\"A\",\"type\":\"Text\"},"
                + "{\"key\":\"novationDate\",\"value\":\"" + day(0) + "\",\"type\":\"Date\"},"
                + "{\"key\":\"newTargetAmount\",\"value\":1000,\"type\":\"Numeric\"}],"
                + "\"comments\":\"settles on " + day(2) + ", booked by ${userName}\"}", data.request());
        assertEquals(List.of("block_event.json defaults", "block_event.json byProduct FX_TRF (use target-amount)"),
                data.layers());
    }

    @Test
    public void productWithoutTheBlockKeepsTheDefaultList() {
        CaseData data = repo.forCase("TC-BLOCK-EVENT-FX_PSCRIPT_TRF-API-001");
        assertEquals(2, Json.parse(data.request()).get("data").size());
        assertEquals(day(0), data.flattenRequest().get("data[1].value"));
    }

    @Test
    public void datesAndTimesAreUtcAtTheFixedMoment() {
        TimeZone machine = TimeZone.getDefault();
        try {
            // On UTC+14 the fixed moment is already 2026-11-25: the data still gives UTC
            TimeZone.setDefault(TimeZone.getTimeZone("Etc/GMT-14"));
            DataPlaceholders.fixNow(Instant.parse("2026-11-24T23:59:30.789Z"));
            CaseData data = repo.forCase("TC-TIME-EVENT-API-001");
            assertJson("{\"basic\":{\"tradeDate\":\"2026-11-24\","
                    + "\"effectiveTimestamp\":\"2026-11-24T23:59:30Z\","
                    + "\"expiry\":\"2026-11-25T23:59:30Z\","
                    + "\"valueTime\":\"2026-11-25T09:00:00Z\","
                    + "\"cutOff\":\"cut off at 2026-11-22T17:30:15Z\"}}", data.request());
            assertEquals("2026-11-24T23:59:30Z", data.flattenRequest().get("basic.effectiveTimestamp"));
        } finally {
            DataPlaceholders.fixNow(null);
            TimeZone.setDefault(machine);
        }
    }

    @Test
    public void theTradeIdPlaceholderIsTheGivenTradeAtAnyPathAndLeftAloneOtherwise() {
        String request = "{\"trade\":{\"basic\":{\"tradeId\":\"${tradeId}\",\"tradeDate\":\"${date:T}\"}},"
                + "\"legs\":[{\"ref\":\"leg of ${tradeId}\"}],\"updateComments\":\"\",\"version\":2}";
        assertJson("{\"trade\":{\"basic\":{\"tradeId\":\"T42\",\"tradeDate\":\"${date:T}\"}},"
                + "\"legs\":[{\"ref\":\"leg of T42\"}],\"updateComments\":\"\",\"version\":2}",
                TestData.withTradeId(request, "T42"));
        String without = "{ \"updateReason\": \"ECON_CHANGE\" }";
        assertSame(without, TestData.withTradeId(without, "T42"));    // as it is, not even compacted
        assertSame(without, TestData.withTradeId(without, null));
        try {
            TestData.withTradeId(request, " ");
            fail("a body with ${tradeId} needs the trade");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("${tradeId}"));
        }
    }

    @Test
    public void unknownDateTimeIsALoadErrorNamingTheField() {
        assertFailsWith(() -> repo.forCase("TC-BAD-DATETIME-API-001"),
                "bad_datetime.json [defaults.request]", "basic.valueTime", "${datetime:T+1 24:00}");
    }

    @Test
    public void caseWithoutProductCanUseTheBlock() {
        CaseData data = repo.forCase("TC-BLOCK-EVENT-API-003");
        assertEquals("newTargetAmount", Json.parse(data.request()).at("/data/2/key").asText());
    }

    @Test
    public void unknownDateIsALoadErrorNamingTheField() {
        assertFailsWith(() -> repo.forCase("TC-BAD-DATE-FX_TRF-API-001"),
                "bad_date.json [defaults.request]", "trade.tradeDate", "${date:tomorrow}");
    }

    @Test
    public void sharedSourcesAreReadFromTheApiCommonFile() {
        assertEquals(List.of("sample_event"), repo.sharedSources("api"));
    }

    @Test
    public void sharedSourceThatIsNotAnEventNameIsAnError() throws IOException {
        Path file = TMP.getRoot().toPath().resolve("bad-sources/api/common.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{ \"sharedSources\": [\"Trade-Creation\"] }", StandardCharsets.UTF_8);
        assertFailsWith(() -> new TestDataRepository("bad-sources/").sharedSources("api"),
                "[sharedSources]", "Trade-Creation", "not an event name");
    }

    @Test
    public void blockNamedLikeACommonBlockIsAnError() {
        assertFailsWith(() -> repo.forCase("TC-CLASH-BLOCK-FX_TRF-API-001"), "[shared.base]", "common.json");
    }

    @Test
    public void setupListReplacesTheListOfTheSetupItExtendsAndItsTagsMerge() {
        assertJson("{\"udf\":[{\"key\":\"a\",\"value\":\"1\"},{\"key\":\"b\",\"value\":\"2\"}],"
                + "\"data\":[{\"key\":\"b\",\"value\":\"2\"}],"
                + "\"valueDate\":\"" + day(-1) + "\"}", repo.setup("list-child-setup").request());
    }

    @Test
    public void datFileIsTheProductsDefaultUnlessALayerNamesOne() {
        assertNull(repo.forCase("TC-DAT-EVENT-FX_TRF-API-001").datFile());
        assertEquals("variant.dat", repo.forCase("TC-DAT-EVENT-FX_CO-API-001").datFile());
        assertEquals("variant.dat", repo.forCase("TC-DAT-EVENT-FX_TRF-API-002").datFile());
        assertNull(repo.forCase("TC-DAT-EVENT-FX_CO-API-002").datFile());
        assertEquals("variant.dat", repo.forCase("TC-DAT-EVENT-API-004").datFile());
    }

    @Test
    public void missingVariantNamesTheLayerAndTheFile() {
        assertFailsWith(() -> repo.forCase("TC-DAT-EVENT-FX_TRF-API-003"),
                "[row TC-DAT-EVENT-FX_TRF-API-003 datFile]", "data/dat/FX_TRF/missing.dat");
    }

    @Test
    public void datFileWithAFolderIsALoadError() {
        assertFailsWith(() -> repo.forCase("TC-BAD-DAT-FX_TRF-API-001"), "[defaults.datFile]", "'../FX_TRF.dat'");
    }

    @Test
    public void productIdIsTheCompositionsDefaultUnlessALayerNamesOne() {
        assertNull(repo.forCase("TC-PRODUCT-ID-EVENT-FX_TRF-API-001").productId());
        assertEquals("FX_PSCRIPT_OTHER", repo.forCase("TC-PRODUCT-ID-EVENT-FX_CO-API-001").productId());
        assertNull(repo.forCase("TC-PRODUCT-ID-EVENT-FX_CO-API-002").productId());
        assertEquals("FX_TRF_OTHER", repo.forCase("TC-PRODUCT-ID-EVENT-API-004").productId());
    }

    @Test
    public void tradeSetupIsNoneUnlessALayerNamesOne() {
        assertNull(repo.forCase("TC-PRODUCT-ID-EVENT-FX_TRF-API-001").tradeSetup());
        assertEquals("udf-only-setup", repo.forCase("TC-TRADE-SETUP-EVENT-FX_TRF-API-001").tradeSetup());
        assertNull(repo.forCase("TC-TRADE-SETUP-EVENT-FX_TRF-API-002").tradeSetup());
    }

    @Test
    public void tradeSetupWithoutAFileOrARequestIsALoadError() {
        assertFailsWith(() -> repo.forCase("TC-MISSING-TRADE-SETUP-FX_TRF-API-001"),
                "[defaults.tradeSetup]", "data/setup/nope.json");
        assertFailsWith(() -> repo.forCase("TC-BAD-TRADE-SETUP-FX_TRF-API-001"),
                "[defaults.tradeSetup]", "a setup file with a request");
    }

    @Test
    public void aTradeSetupGoesOverTheProductsTrade() {
        SetupData trade = repo.setup("product-setup").forProduct("FX_TRF").with(repo.setup("udf-only-setup"));
        assertJson("{\"basic\":{\"portfolioId\":\"P-TRF\",\"a\":\"from-udf\","
                + "\"udf\":[{\"key\":\"u\",\"value\":\"1\"}]}}", trade.request());
        assertEquals("named after both, for the log", "product-setup + udf-only-setup", trade.name());
    }

    @Test
    public void blankProductIdIsALoadError() {
        assertFailsWith(() -> repo.forCase("TC-BAD-PRODUCT-ID-FX_TRF-API-001"), "[defaults.productId]");
    }

    @Test
    public void datPathsAreInTheProductsFolder() {
        assertEquals("data/dat/FX_TRF/FX_TRF.dat", ProductDatFiles.FX_TRF.path());
        assertEquals("data/dat/FX_TRF/FX_TRF.dat", ProductDatFiles.FX_TRF.path(null));
        assertEquals("data/dat/FX_TRF/variant.dat", ProductDatFiles.FX_TRF.path("variant.dat"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void datPathRejectsAFolder() {
        ProductDatFiles.FX_TRF.path("sub/variant.dat");
    }

    @Test
    public void setupExtends() {
        SetupData setup = repo.setup("child-setup");
        assertJson("{\"basic\":{\"a\":\"1\",\"b\":\"2\"}}", setup.request());
        assertFalse(setup.hasResponse());
    }

    @Test(expected = IllegalStateException.class)
    public void setupCycleIsAnError() {
        repo.setup("loop-a");
    }

    @Test
    public void missingSetupRequestIsAnErrorNamingTheFile() {
        SetupData setup = repo.setup("response-only-setup");
        assertFalse(setup.hasRequest());
        try {
            setup.request();
            fail("expected an IllegalStateException");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("'response-only-setup' has no request"));
            assertTrue(e.getMessage(), e.getMessage().contains("data/setup/response-only-setup.json"));
        }
    }

    @Test
    public void missingSetupResponseIsAnError() {
        try {
            repo.setup("child-setup").response();
            fail("expected an IllegalStateException");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("'child-setup' has no response"));
            assertTrue(e.getMessage(), e.getMessage().contains("data/setup/child-setup.json"));
        }
    }

    @Test
    public void theSeedsSetupsAndTheE2esNeverReadEachOther() {
        TestDataRepository seed = new TestDataRepository("seed/");
        assertJson("{\"basic\":{\"a\":\"1\",\"b\":\"2\",\"s\":\"1\",\"g\":\"1\"}}",
                seed.setup("seed-grandchild-setup").request());
        // a name in both: each reads its own
        assertJson("{\"basic\":{\"a\":\"seed\"}}", seed.setup("base-setup").request());
        assertJson("{\"basic\":{\"a\":\"1\"}}", repo.setup("base-setup").request());
        assertFailsWith(() -> repo.setup("seed-child-setup"), "data/setup/seed-child-setup.json not found");
        assertFailsWith(() -> seed.setup("child-setup"), "seed/setup/child-setup.json not found");
        assertFailsWith(() -> seed.setup("seed-extends-e2e-setup"), "No setup data 'child-setup'",
                "seed/setup/child-setup.json not found", "(extended by seed-extends-e2e-setup)");
    }

    @Test
    public void missingSetupNamesTheFolder() {
        try {
            repo.setup("nope");
            fail("expected an IllegalStateException");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("data/setup/nope.json"));
        }
    }

    @Test
    public void aSetupFileIsABlockOfUse() {
        CaseData data = repo.forCase("TC-SETUP-USE-EVENT-API-001");
        // the setup's request with its extends chain, its date resolved by the case, then the next block and layer
        assertEquals("{\"udf\":[{\"key\":\"a\",\"value\":\"1\"},{\"key\":\"b\",\"value\":\"2\"}],"
                + "\"data\":[{\"key\":\"b\",\"value\":\"2\"}],\"valueDate\":\"" + day(-1) + "\","
                + "\"basic\":{\"udf\":[\"x\"],\"c\":\"3\"}}", data.request());
        assertEquals(List.of("setup_use_event.json defaults (use setup/list-child-setup, extra)"), data.layers());
        assertEquals("fixed", Json.parse(repo.forCase("TC-SETUP-USE-EVENT-API-002").request()).path("valueDate").asText());
    }

    @Test
    public void aSetupBlockWithoutARequestOrFileFails() {
        assertFailsWith(() -> repo.forCase("TC-BAD-SETUP-USE-API-001"), "setup/response-only-setup", "no request");
        assertFailsWith(() -> repo.forCase("TC-MISSING-SETUP-USE-API-001"), "data/setup/nope.json");
    }

    @Test
    public void setupExtendsAListInOrder() {
        // child-setup (over base-setup), then udf-only-setup over it, then the file itself
        assertEquals("{\"basic\":{\"a\":\"from-udf\",\"b\":\"2\",\"udf\":[{\"key\":\"u\",\"value\":\"1\"}],"
                + "\"c\":\"3\"}}", repo.setup("two-parents-setup").request());
    }

    @Test
    public void aSetupGivesAProductItsOwnValues() {
        assertJson("{\"basic\":{\"portfolioId\":\"P-TRF\",\"a\":\"1\"}}",
                repo.setup("product-setup").forProduct("FX_TRF").request());
        assertJson("{\"basic\":{\"portfolioId\":\"P-CO\"}}", repo.setup("product-setup").forProduct("FX_CO").request());
        assertJson("{\"basic\":{\"portfolioId\":\"P-ACC\",\"a\":\"1\"}}",
                repo.setup("product-setup").forProduct("FX_ACCUMULATOR").request());
        // a product without values of its own, or no product: the request as it is
        assertJson("{\"basic\":{\"portfolioId\":\"P-ALL\",\"a\":\"1\"}}",
                repo.setup("product-setup").forProduct("FX_FSB").request());
        assertJson("{\"basic\":{\"portfolioId\":\"P-ALL\",\"a\":\"1\"}}",
                repo.setup("product-setup").forProduct(null).request());
    }

    @Test
    public void aSetupsProductValuesFollowItsExtendsChain() {
        // the parent's and the child's values of the product, over the whole chain's request
        assertJson("{\"basic\":{\"portfolioId\":\"P-TRF\",\"a\":\"1\",\"b\":\"2\",\"c\":\"3\"}}",
                repo.setup("product-child-setup").forProduct("FX_TRF").request());
        assertJson("{\"basic\":{\"portfolioId\":\"P-CO\",\"b\":\"2\"}}",
                repo.setup("product-child-setup").forProduct("FX_CO").request());
    }

    @Test
    public void aSetupsByProductExtendsTheFileThatHoldsTheProductsRequest() {
        // the product file's request (with its own extends chain) over the request
        assertJson("{\"basic\":{\"portfolioId\":\"P-FILE\",\"a\":\"1\",\"family\":\"trf\",\"t\":\"1\"}}",
                repo.setup("product-file-setup").forProduct("FX_TRF").request());
        // a list in order, then the entry's own request over it
        assertJson("{\"basic\":{\"portfolioId\":\"P-FILE\",\"a\":\"from-udf\",\"family\":\"trf\",\"t\":\"2\","
                + "\"udf\":[{\"key\":\"u\",\"value\":\"1\"}]}}",
                repo.setup("product-file-setup").forProduct("FX_CO").request());
        // a child's values of the product over its parent's, as for a request given in place
        assertJson("{\"basic\":{\"portfolioId\":\"P-FILE\",\"a\":\"1\",\"family\":\"trf\",\"t\":\"1\","
                + "\"c\":\"3\"}}", repo.setup("product-file-child-setup").forProduct("FX_TRF").request());
        // a product without an entry: the request as it is
        assertJson("{\"basic\":{\"portfolioId\":\"P-ALL\",\"a\":\"1\"}}",
                repo.setup("product-file-setup").forProduct("FX_FSB").request());
        // one folder at most, its name lower case as a file's
        for (String name : List.of("trade-creation/a/b", "../x", "Trade-creation/x", "trade_creation/x",
                "trade-creation/", "/x")) {
            assertFailsWith(() -> repo.setup(name), "'" + name + "' is not a setup data name");
        }
    }

    @Test
    public void aProductFileHoldsARequestOnly() {
        assertFailsWith(() -> repo.setup("bad-product-file-setup"), "byProduct.FX_TRF.extends", "'product-setup' has a"
                + " byProduct");
        assertFailsWith(() -> repo.setup("bad-product-no-request-setup"), "byProduct.FX_TRF.extends",
                "'response-only-setup' has no request");
        assertFailsWith(() -> repo.setup("bad-product-empty-setup"), "byProduct.FX_TRF", "gives a request");
        assertFailsWith(() -> repo.setup("bad-product-extends-setup"), "byProduct.FX_TRF.extends", "a list of them");
        assertFailsWith(() -> repo.setup("product-loop-setup"), "extends itself",
                "product-loop-setup -> product-loop-setup");
    }

    @Test
    public void aSeedSetupNamesTheDatFileOfItsTradeItsOwnOrAProducts() {
        TestDataRepository seed = new TestDataRepository("seed/");
        SetupData setup = seed.setup("seed-dat-setup");
        assertEquals("all.dat", setup.dat());
        // a product's file, through the setup that holds its request
        assertEquals("event-trade.dat", setup.forProduct("FX_TRF").dat());
        assertJson("{\"basic\":{\"a\":\"1\",\"b\":\"2\",\"t\":\"1\"}}", setup.forProduct("FX_TRF").request());
        // given in place, alone; a product with a request only, or none, books the setup's
        assertEquals("co.dat", setup.forProduct("FX_CO").dat());
        assertJson("{\"basic\":{\"a\":\"1\",\"b\":\"2\"}}", setup.forProduct("FX_CO").request());
        assertEquals("all.dat", setup.forProduct("FX_FSB").dat());
        assertEquals("all.dat", setup.forProduct("FX_ACCUMULATOR").dat());
        // along the extends chain, a product's kept under the child's request
        assertEquals("event-trade.dat", seed.setup("seed-dat-child-setup").forProduct("FX_TRF").dat());
        assertEquals("all.dat", seed.setup("seed-dat-child-setup").dat());
        // an E2E setup gives none
        assertNull(repo.setup("product-setup").forProduct("FX_TRF").dat());
        assertFailsWith(() -> seed.setup("seed-bad-dat-setup"), "[dat]", "is not a dat file name");
        assertFailsWith(() -> repo.setup("bad-dat-setup"), "[dat]", "only a setup of the SIT seed");
    }

    @Test
    public void aSetupBlockOfUseTakesTheCasesProduct() {
        assertJson("{\"basic\":{\"portfolioId\":\"P-TRF\",\"a\":\"1\",\"b\":\"2\",\"c\":\"3\"}}",
                repo.forCase("TC-SETUP-BY-PRODUCT-FX_TRF-API-001").request());
        assertJson("{\"basic\":{\"portfolioId\":\"P-ALL\",\"a\":\"1\",\"b\":\"2\"}}",
                repo.forCase("TC-SETUP-BY-PRODUCT-FX_FSB-API-001").request());
    }

    @Test
    public void aSetupsByProductNamesARegisteredProductAndOnlyARequest() {
        assertFailsWith(() -> repo.setup("bad-product-setup"), "byProduct.FX_NOPE", "not a product of ProductDatFiles");
        assertFailsWith(() -> new TestDataRepository("seed/").setup("seed-e2e-only-product-setup"), "byProduct.FX_AO",
                "not a composition of seed/catalog.json itradeableTypes");
        assertFailsWith(() -> repo.setup("bad-product-part-setup"), "byProduct.FX_TRF");
    }
}
