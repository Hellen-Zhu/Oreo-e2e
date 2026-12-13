package com.example.module.oreo.testdata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class SeedDataTest {

    /** The trade's entity in {@code basic}, which no booking of the seed sends. */
    private static final String ENTITY = "entity_GeneralLedgerBusinessUnitName";

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @After
    public void clearProjectDir() {
        System.clearProperty(ProjectPaths.PROPERTY);
    }

    @Test
    public void theCatalogLoadsAndItsSetupsExist() {
        SeedData catalog = SeedData.load(SeedData.CATALOG);
        for (String setup : catalog.variants().values()) {
            SeedData.setup(setup);
        }
        for (SeedData.Event event : catalog.events().values()) {
            if (event.setup() != null) SeedData.setup(event.setup());
        }
        SeedData.setup(catalog.amendment().setup());
        SeedData.Trade fsb = catalog.trade("FX_FSB", "FX_PSCRIPT_FSKO", null);
        assertEquals("Cortex.Finance.Tradeable.PayoffScript.Ctrl.FloatingStrikeB", fsb.itradeableType());
        assertTrue(fsb.registered());
        // the amendment is the trade's update, not a lifecycle event: its own entry
        assertFalse(catalog.events().containsKey(SeedData.AMENDMENT));
        assertEquals("TC-TRADE-AMENDMENT-<product_type>-API-001", catalog.amendment().caseId());
    }

    /**
     * Every row of the seed features resolves (its case ID, IDs, taxonomy, variant, event or amendment), has its dat
     * file and
     * body, and no two rows of one channel (the step's {@code via api} or {@code via ui}) share a case ID or, without
     * one, book the same thing: a case may be booked through the API and from the booking page, by two features
     * that are never run together. The booking page books trade cases only. An event's composition is registered;
     * every case of the catalog's {@code cases} is a row. A row commented out ({@code # | ... |}, to leave it out of
     * a run) still names its case: it is checked only for that.
     */
    @Test
    public void everyRowOfTheSeedFeaturesResolvesOnce() throws IOException, URISyntaxException {
        SeedData catalog = SeedData.catalog();          // with the cases' local files, where there are any
        Path features = Paths.get(getClass().getClassLoader().getResource("seed/features").toURI());
        Pattern row = Pattern.compile("^\\s*(#\\s*)?\\|(.*)\\|\\s*$");
        Pattern via = Pattern.compile(".* via (api|ui)\\s*$");
        Set<String> seen = new HashSet<>();
        Set<String> booked = new HashSet<>();
        Set<String> commentedOut = new HashSet<>();
        Set<String> cases = new HashSet<>();
        int rows = 0;
        try (var files = Files.list(features)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".feature")).sorted().toList()) {
                List<String> header = null;
                String channel = "api";
                boolean amendment = false;
                for (String line : Files.readAllLines(file)) {
                    Matcher m = row.matcher(line);
                    if (!m.matches()) {
                        if (line.trim().startsWith("Scenario")) {
                            header = null;
                            channel = "api";
                            amendment = false;
                        }
                        if (line.trim().startsWith("Examples")) header = null;     // each block has its own header
                        if (line.contains(SeedData.AMENDMENT_STEP)) amendment = true;
                        Matcher step = via.matcher(line);
                        if (step.matches()) channel = step.group(1);
                        continue;
                    }
                    List<String> cells = List.of(m.group(2).split("\\|")).stream().map(String::trim).toList();
                    if (header == null) {
                        header = cells;
                        continue;
                    }
                    if (m.group(1) != null) {
                        String caseId = cell(header, cells, "case");
                        if (caseId != null) commentedOut.add(caseId);
                        continue;
                    }
                    String variant = cell(header, cells, "variant");
                    String event = amendment ? SeedData.AMENDMENT : cell(header, cells, "event");
                    String caseId = cell(header, cells, "case");
                    if (caseId != null) {
                        cases.add(caseId);
                        assertTrue(file + ": case ID twice via " + channel + ": " + caseId,
                                booked.add(channel + "|" + caseId));
                    }
                    assertTrue(file + ": the booking page books a seed trade case only (a case ID, no event or"
                            + " variant): " + line, !"ui".equals(channel)
                            || caseId != null && event == null && variant == null);
                    SeedData.Trade trade = caseId != null && amendment
                            ? catalog.forAmendment(caseId, cell(header, cells, "composition"),
                                    cell(header, cells, "product_id"))
                            : caseId != null && event != null
                            ? catalog.forEvent(caseId, event, cell(header, cells, "composition"),
                                    cell(header, cells, "product_id"))
                            : caseId != null && variant != null
                            ? catalog.forVariant(caseId, variant, cell(header, cells, "composition"),
                                    cell(header, cells, "product_id"))
                            : caseId != null
                            ? catalog.forCase(caseId, cell(header, cells, "composition"),
                                    cell(header, cells, "product_id"), cell(header, cells, "taxonomy"))
                            : catalog.trade(cell(header, cells, "composition"), cell(header, cells, "product_id"),
                                    cell(header, cells, "taxonomy"), variant);
                    if (event != null || variant != null) {
                        assertTrue(file + ": an event or variant case books a seed dat file: " + trade.dat(),
                                trade.dat().startsWith(SeedData.SEED_DAT_DIR + trade.composition() + "/"));
                    }
                    assertTrue(file + ": no dat file " + trade.dat(),
                            getClass().getClassLoader().getResource(trade.dat()) != null);
                    Json.parse(SeedData.request(trade));
                    if (event != null) {
                        if (!amendment) catalog.event(event);
                        assertTrue(file + ": " + event + " on an unregistered " + trade.composition(),
                                trade.registered());
                    } else {
                        assertTrue(SeedData.CATALOG + " cases." + caseId + ": eventRequest on a row with no event",
                                trade.caseEventRequest().isEmpty());
                    }
                    // a seed case is its own booking (its case ID is unique): two cases may book one pair and
                    // taxonomy with their own portfolios; the other rows are known by what they book
                    String key = channel + "|" + (caseId != null ? caseId : trade.composition() + "|"
                            + trade.productId() + "|" + trade.taxonomy() + "|" + variant + "|" + event);
                    assertTrue(file + " books twice: " + key, seen.add(key));
                    rows++;
                }
            }
        }
        assertTrue("the seed features have rows", rows > 0);
        for (String caseId : catalog.caseIds()) {
            assertTrue(SeedData.CATALOG + " cases." + caseId + ": no such row in the seed features",
                    cases.contains(caseId) || commentedOut.contains(caseId));
        }
        URL local = getClass().getClassLoader().getResource(SeedData.LOCAL_CASES);
        if (local == null) return;                      // no case has a local file (the public copy)
        try (var files = Files.list(Paths.get(local.toURI()))) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                String caseId = name.endsWith(SeedData.LOCAL)
                        ? name.substring(0, name.length() - SeedData.LOCAL.length()) : name;
                assertTrue(SeedData.LOCAL_CASES + name + ": a case's file is <seed case ID>" + SeedData.LOCAL
                        + " of a row of the seed features", name.endsWith(SeedData.LOCAL)
                        && (cases.contains(caseId) || commentedOut.contains(caseId)));
            }
        }
    }

    private static String cell(List<String> header, List<String> cells, String column) {
        int i = header.indexOf(column);
        return i < 0 ? null : cells.get(i);
    }

    @Test
    public void aPairTakesItsDatFileFromTheSeedsFolderRegisteredOrNot() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_X": "T.X", "FXBO": "T.FXBO", "FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "trades": [{"composition": "FX_X", "productId": "FX_X2", "dat": "OTHER.dat", "setup": "other-body"}],
                 "variants": {"stepin-full": {"setup": "trade-create-stepin-full"}}}"""));
        SeedData.Trade x = catalog.trade("FX_X", "FX_X1", null);
        assertFalse(x.registered());
        assertEquals("seed/dat/FX_X/FX_X1.dat", x.dat());
        assertEquals(SeedData.DEFAULT_SETUP, x.setup());
        assertNull(x.variant());
        SeedData.Trade x2 = catalog.trade("FX_X", "FX_X2", null);
        assertEquals("seed/dat/FX_X/OTHER.dat", x2.dat());
        assertEquals("other-body", x2.setup());
        SeedData.Trade trf = catalog.trade("FX_TRF", "FX_TRF_DLYSTTL", "stepin-full");
        assertTrue(trf.registered());
        assertEquals("a registered composition's dat file is the seed's too, never data/dat",
                "seed/dat/FX_TRF/FX_TRF_DLYSTTL.dat", trf.dat());
        assertEquals("trade-create-stepin-full", trf.setup());
        assertEquals("stepin-full", trf.variant());
    }

    @Test
    public void anEntryWithATaxonomyWinsOverOneWithout() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_X": "T.X", "FXBO": "T.FXBO", "FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "trades": [{"composition": "FXBO", "productId": "FX_BO_X", "setup": "body-a"},
                            {"composition": "FXBO", "productId": "FX_BO_X", "taxonomy": "Metals:Precious:Exotic",
                             "setup": "body-b"}]}"""));
        SeedData.Trade metals = catalog.trade("FXBO", "FX_BO_X", "Metals:Precious:Exotic", null);
        assertEquals("body-b", metals.setup());
        assertEquals("Metals:Precious:Exotic", metals.taxonomy());
        assertEquals("seed/dat/FXBO/FX_BO_X.dat", metals.dat());
        assertEquals("body-a", catalog.trade("FXBO", "FX_BO_X", "ComplexExotic", null).setup());
        assertEquals("body-a", catalog.trade("FXBO", "FX_BO_X", null).setup());
        assertEquals(SeedData.DEFAULT_SETUP, catalog.trade("FXBO", "FX_BO_Y", "ComplexExotic", null).setup());
    }

    /** One composition + product ID books another dat file under another taxonomy, registered or not. */
    @Test
    public void onePairTakesADatFilePerTaxonomy() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FXBO": "T.FXBO", "FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "trades": [{"composition": "FX_TRF", "productId": "FX_TRF", "taxonomy": "Metals:Precious:Exotic",
                             "dat": "FX_TRF_METALS.dat"},
                            {"composition": "FXBO", "productId": "FX_BO_X", "taxonomy": "Metals:Precious:Exotic",
                             "dat": "FX_BO_X_METALS.dat"}]}"""));
        assertEquals("seed/dat/FX_TRF/FX_TRF_METALS.dat",
                catalog.trade("FX_TRF", "FX_TRF", "Metals:Precious:Exotic", null).dat());
        assertEquals("seed/dat/FX_TRF/FX_TRF.dat", catalog.trade("FX_TRF", "FX_TRF", "ComplexExotic", null).dat());
        assertEquals("seed/dat/FXBO/FX_BO_X_METALS.dat",
                catalog.trade("FXBO", "FX_BO_X", "Metals:Precious:Exotic", null).dat());
        assertEquals("seed/dat/FXBO/FX_BO_X.dat", catalog.trade("FXBO", "FX_BO_X", "ComplexExotic", null).dat());
    }

    @Test
    public void anEventNeedsARegisteredComposition() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_X": "T.X", "FXBO": "T.FXBO", "FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "events": {"termination": {"case": "TC-TRADE-EARLY-TERMINATION-<product_type>-API-001"}}}"""));
        try {
            SeedData.eventRequest(catalog.event("termination"), catalog.trade("FX_X", "FX_X1", null));
            fail("an event needs a registered composition");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("registered composition"));
        }
        assertEquals(TestData.forCase("TC-TRADE-EARLY-TERMINATION-FX_TRF-API-001").request(),
                SeedData.eventRequest(catalog.event("termination"), catalog.trade("FX_TRF", "FX_TRF", null)));
    }

    @Test
    public void anEventCaseSendsItsFieldsOverTheTradeAndTheEvent() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "events": {"termination": {"case": "TC-TRADE-EARLY-TERMINATION-<product_type>-API-001"}},
                 "cases": {"SEED-EVENT-004": {"request": {"basic":
                     {"portfolio_BookingEntityTradePortfolioName": "EXAMPLE_PORTFOLIO_E"}},
                                              "eventRequest": {"seedField": "X", "nested": {"a": 1}}}}}"""));
        SeedData.Trade trade = catalog.forCase("SEED-EVENT-004", "FX_TRF", "FX_TRF", null);
        assertEquals("EXAMPLE_PORTFOLIO_E",
                Json.parse(SeedData.request(trade)).path("basic").path(SeedData.PORTFOLIO).asText());
        String base = TestData.forCase("TC-TRADE-EARLY-TERMINATION-FX_TRF-API-001").request();
        com.fasterxml.jackson.databind.node.ObjectNode expected =
                (com.fasterxml.jackson.databind.node.ObjectNode) Json.parse(base);
        expected.put("seedField", "X").putObject("nested").put("a", 1);
        assertEquals(expected, Json.parse(SeedData.eventRequest(catalog.event("termination"), trade)));
        assertEquals(Json.parse(base), Json.parse(SeedData.eventRequest(catalog.event("termination"),
                catalog.forCase("SEED-EVENT-014", "FX_TRF", "FX_TRF", null))));
        try {
            SeedData.fromJson("t.json", Json.parse("""
                    {"cases": {"SEED-EVENT-001": {"eventRequest": {"x": "TODO the party"}}}}"""));
            fail("a TODO eventRequest is refused");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("eventRequest.x is still TODO"));
        }
    }

    @Test
    public void anEventWhoseRequestGivesALinkLinksABackToBackTradeToTheReferenceLegStellaBooked() {
        String request = """
                {"eventType": "PortfolioReassignment", "tradeLinkIdsBySourceTradeId": {"TRD-OTHER": "S0"},
                 "data": [], "tradeIds": ["PLACEHOLDER"]}""";
        JsonNode entry = Json.parse("""
                {"tradeId": "TRD-0001", "stellaTrades": [
                    {"tradeId": "S2", "leg": "BtbToRisk", "packageId": "P1"},
                    {"tradeId": "S1", "leg": "ReferenceLeg", "packageId": "P1"},
                    {"tradeId": "S3", "leg": "RiskToBtb", "packageId": "P1"}]}""");
        JsonNode linked = Json.parse(SeedData.withTradeLink(request, "TRD-0001", entry));
        assertEquals(Json.parse("{\"TRD-0001\": \"S1\"}"), linked.get(SeedData.TRADE_LINKS));
        // the request's own link replaced where it was, the rest as given
        assertEquals(List.of("eventType", SeedData.TRADE_LINKS, "data", "tradeIds"),
                Json.MAPPER.convertValue(linked, Map.class).keySet().stream().toList());
        assertEquals("PLACEHOLDER", linked.path("tradeIds").path(0).asText());

        // a single-leg trade, no package: no link, and none the request gives
        for (String single : List.of("""
                {"stellaTrades": [{"tradeId": "S1", "leg": "ReferenceLeg", "packageId": ""}]}""", """
                {"stellaTrades": [{"tradeId": "S1", "leg": "", "packageId": ""}]}""")) {
            JsonNode sent = Json.parse(SeedData.withTradeLink(request, "TRD-0001", Json.parse(single)));
            assertFalse(single, sent.has(SeedData.TRADE_LINKS));
            assertEquals(List.of("eventType", "data", "tradeIds"),
                    Json.MAPPER.convertValue(sent, Map.class).keySet().stream().toList());
        }

        Map<String, String> notSent = Map.of(
                "{\"stellaTrades\": []}", "is not known: Stella has not acknowledged it",
                "{\"stellaError\": \"429 Too Many Requests\"}", "is not known: its trades in Stella could not be"
                        + " read: 429 Too Many Requests",
                "{\"stellaTrades\": [{\"tradeId\": \"S2\", \"leg\": \"BtbToRisk\", \"packageId\": \"P1\"}]}",
                "is back-to-back in Stella but has no ReferenceLeg trade");
        notSent.forEach((line, why) -> {
            try {
                SeedData.withTradeLink(request, "TRD-0001", Json.parse(line));
                fail("the event is not sent: " + line);
            } catch (IllegalStateException e) {
                assertTrue(e.getMessage(), e.getMessage().contains("trade TRD-0001") && e.getMessage().contains(why));
            }
        });

        // a request that gives no link is sent as it is: Stella is not asked, whatever the trade's line says
        String unlinked = """
                {"eventType": "PortfolioReassignment", "data": [], "tradeIds": ["PLACEHOLDER"]}""";
        for (String line : List.of(entry.toString(), "{\"stellaTrades\": []}",
                "{\"stellaError\": \"429 Too Many Requests\"}")) {
            assertEquals(line, unlinked, SeedData.withTradeLink(unlinked, "TRD-0001", Json.parse(line)));
        }
    }

    @Test
    public void stellaIsReadAgainUntilItDecidesTheLinkAnEventAsksFor() {
        assertTrue(SeedData.asksForLink("{\"tradeLinkIdsBySourceTradeId\": {\"PLACEHOLDER\": \"PLACEHOLDER\"}}"));
        assertFalse(SeedData.asksForLink("{\"eventType\": \"Cancellation\", \"tradeIds\": [\"T1\"]}"));
        Map<String, Boolean> decided = Map.of(
                "[]", false,                                                           // not acknowledged yet
                "[{\"tradeId\": \"S1\", \"leg\": \"\", \"packageId\": \"\"}]", true,       // single-leg
                "[{\"tradeId\": \"S2\", \"leg\": \"BtbToRisk\", \"packageId\": \"P1\"}]", false,  // no ReferenceLeg yet
                "[{\"tradeId\": \"S2\", \"leg\": \"BtbToRisk\", \"packageId\": \"P1\"},"
                        + " {\"tradeId\": \"S1\", \"leg\": \"ReferenceLeg\", \"packageId\": \"P1\"}]", true);
        decided.forEach((stella, expected) -> assertEquals(stella, expected, SeedData.linkDecided(Json.parse(stella))));
        assertFalse("no read yet", SeedData.linkDecided(Json.parse("{}").path("stellaTrades")));
    }

    @Test
    public void anEventCaseBooksItsOwnDatFileElseItsEventsElseThePairsNeverTheE2eOne() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "events": {"termination": {"case": "TC-TRADE-EARLY-TERMINATION-<product_type>-API-001",
                                            "dat": "termination.dat"},
                            "withdrawal": {"case": "TC-TRADE-CANCELLATION-<product_type>-API-001"}},
                 "cases": {"SEED-EVENT-005": {"dat": "own.dat"},
                           "SEED-EVENT-009": {"request": {"basic":
                               {"portfolio_BookingEntityTradePortfolioName": "EXAMPLE_PORTFOLIO_E"}}}}}"""));
        assertEquals("termination.dat", catalog.event("termination").dat());
        for (String caseId : List.of("SEED-EVENT-004", "SEED-EVENT-009")) {
            assertEquals(caseId + ": its event's", "seed/dat/FX_TRF/termination.dat",
                    catalog.forEvent(caseId, "termination", "FX_TRF", "FX_TRF").dat());
        }
        assertEquals("a case's own wins", "seed/dat/FX_TRF/own.dat",
                catalog.forEvent("SEED-EVENT-005", "termination", "FX_TRF", "FX_TRF").dat());
        assertEquals("none given: the pair's, the seed's own, never data/dat", "seed/dat/FX_TRF/FX_TRF.dat",
                catalog.forEvent("SEED-EVENT-003", "withdrawal", "FX_TRF", "FX_TRF").dat());
        try {
            catalog.forEvent("SEED-EVENT-004", "no-such-event", "FX_TRF", "FX_TRF");
            fail("an unknown event is refused");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("no event 'no-such-event'"));
        }
    }

    @Test
    public void anEventsSetupIsTheBodyOfEachOfItsCasesACasesOwnWins() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF", "FX_X": "T.X"},
                 "trades": [{"composition": "FX_TRF", "productId": "FX_TRF", "setup": "pair-body"}],
                 "events": {"termination": {"case": "TC-TRADE-EARLY-TERMINATION-<product_type>-API-001",
                                            "setup": "event-body"},
                            "withdrawal": {"case": "TC-TRADE-CANCELLATION-<product_type>-API-001"}},
                 "cases": {"SEED-EVENT-004": {"dat": "termination.dat"},
                           "SEED-EVENT-014": {"dat": "termination.dat"},
                           "SEED-EVENT-005": {"dat": "termination.dat", "setup": "case-body"},
                           "SEED-EVENT-003": {"dat": "withdrawal.dat"}}}"""));
        assertEquals("event-body", catalog.event("termination").setup());
        assertEquals("the event's over the pair's", "event-body",
                catalog.forEvent("SEED-EVENT-004", "termination", "FX_TRF", "FX_TRF").setup());
        assertEquals("one place for every composition", "event-body",
                catalog.forEvent("SEED-EVENT-014", "termination", "FX_X", "FX_X1").setup());
        assertEquals("a case's own wins", "case-body",
                catalog.forEvent("SEED-EVENT-005", "termination", "FX_TRF", "FX_TRF").setup());
        assertEquals("an event with none books the pair's", "pair-body",
                catalog.forEvent("SEED-EVENT-003", "withdrawal", "FX_TRF", "FX_TRF").setup());
        assertEquals("a trade case never takes an event's", "pair-body",
                catalog.forCase("SEED-TRADE-001", "FX_TRF", "FX_TRF", null).setup());
        assertNull(catalog.event("withdrawal").setup());
    }

    @Test
    public void theCatalogsEventSetupIsTheBodyOfEveryEventWithoutItsOwn() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF",
                                     "FX_PSCRIPT_TRF": "Cortex.Finance.Tradeable.PayoffScript.Ctrl.TRFGeneric"},
                 "trades": [{"composition": "FX_TRF", "productId": "FX_TRF", "setup": "pair-body"}],
                 "eventSetup": "events-body",
                 "events": {"termination": {"case": "TC-TRADE-EARLY-TERMINATION-<product_type>-API-001",
                                            "setup": "event-body"},
                            "withdrawal": {"case": "TC-TRADE-CANCELLATION-<product_type>-API-001"}},
                 "cases": {"SEED-EVENT-003": {"dat": "withdrawal.dat"},
                           "SEED-EVENT-013": {"dat": "withdrawal.dat"},
                           "SEED-EVENT-004": {"dat": "termination.dat"},
                           "SEED-EVENT-005": {"dat": "withdrawal.dat", "setup": "case-body"}}}"""));
        assertEquals("events-body", catalog.event("withdrawal").setup());
        assertEquals("over the pair's", "events-body",
                catalog.forEvent("SEED-EVENT-003", "withdrawal", "FX_TRF", "FX_TRF").setup());
        assertEquals("one place for every composition", "events-body",
                catalog.forEvent("SEED-EVENT-013", "withdrawal", "FX_PSCRIPT_TRF", "FX_PSCRIPT").setup());
        assertEquals("an event's own wins", "event-body",
                catalog.forEvent("SEED-EVENT-004", "termination", "FX_TRF", "FX_TRF").setup());
        assertEquals("a case's own wins", "case-body",
                catalog.forEvent("SEED-EVENT-005", "withdrawal", "FX_TRF", "FX_TRF").setup());
        assertEquals("a trade case never takes it", "pair-body",
                catalog.forCase("SEED-TRADE-001", "FX_TRF", "FX_TRF", null).setup());
        assertEquals("nor a variant", "trade-create-stepin-full", SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"}, "eventSetup": "events-body",
                 "variants": {"stepin-full": {"setup": "trade-create-stepin-full"}},
                 "cases": {"SEED-STEPIN-001": {"dat": "stepin-full.dat"}}}"""))
                .forVariant("SEED-STEPIN-001", "stepin-full", "FX_TRF", "FX_TRF").setup());
    }

    @Test
    public void theAmendmentIsBookedLikeAnEventFromItsOwnEntry() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "eventSetup": "events-body",
                 "events": {"withdrawal": {"case": "TC-TRADE-CANCELLATION-<product_type>-API-001"}},
                 "amendment": {"case": "TC-TRADE-AMENDMENT-<product_type>-API-001", "dat": "amendment.dat"}}"""));
        SeedData.Trade trade = catalog.forAmendment("SEED-EVENT-002", "FX_TRF", "FX_TRF");
        assertEquals(SeedData.AMENDMENT, trade.event());
        assertEquals("the events' body, one place", "events-body", trade.setup());
        assertEquals(SeedData.SEED_DAT_DIR + "FX_TRF/amendment.dat", trade.dat());
        assertEquals("not a lifecycle event", List.of("withdrawal"), List.copyOf(catalog.events().keySet()));
        try {
            catalog.forEvent("SEED-EVENT-002", SeedData.AMENDMENT, "FX_TRF", "FX_TRF");
            fail("the amendment is not booked as an event");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("no event 'amendment'"));
        }
        try {
            SeedData.fromJson("t.json", Json.parse("{}")).amendment();
            fail("a catalog without an amendment books none");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("no \"amendment\""));
        }
    }

    @Test
    public void anEventOrVariantCaseWithoutADatFileBooksItsEventsElseItsBodys() throws IOException {
        Path classpath = tmp.newFolder("classpath").toPath();
        Path body = classpath.resolve("seed/setup/seed-test-event-body.json");
        Files.createDirectories(body.getParent());
        Files.writeString(body, """
                {"extends": "trade-create", "dat": "all-events.dat",
                 "byProduct": {"FX_TRF": {"dat": "trf-event.dat"}}}""");
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(
                new URLClassLoader(new URL[] {classpath.toUri().toURL()}, getClass().getClassLoader()));
        try {
            SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                    {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF",
                                         "FX_PSCRIPT_TRF": "Cortex.Finance.Tradeable.PayoffScript.Ctrl.TRFGeneric"},
                     "eventSetup": "seed-test-event-body",
                     "variants": {"stepin-full": {"setup": "seed-test-event-body"}},
                     "events": {"termination": {"case": "TC-TRADE-EARLY-TERMINATION-<product_type>-API-001"},
                                "withdrawal": {"case": "TC-TRADE-CANCELLATION-<product_type>-API-001",
                                               "setup": "trade-create"},
                                "allocation-full": {"case": "TC-TRADE-ALLOCATION-<product_type>-API-001",
                                                    "dat": "allocation-full.dat"}},
                     "cases": {"SEED-EVENT-005": {"dat": "own.dat"}}}"""));
            assertEquals("its product's", "seed/dat/FX_TRF/trf-event.dat",
                    catalog.forEvent("SEED-EVENT-004", "termination", "FX_TRF", "FX_TRF").dat());
            assertEquals("the body's own, for a product without one", "seed/dat/FX_PSCRIPT_TRF/all-events.dat",
                    catalog.forEvent("SEED-EVENT-014", "termination", "FX_PSCRIPT_TRF", "FX_PSCRIPT").dat());
            assertEquals("a case's own wins", "seed/dat/FX_TRF/own.dat",
                    catalog.forEvent("SEED-EVENT-005", "termination", "FX_TRF", "FX_TRF").dat());
            assertEquals("a variant's body too", "seed/dat/FX_TRF/trf-event.dat",
                    catalog.forVariant("SEED-STEPIN-001", "stepin-full", "FX_TRF", "FX_TRF").dat());
            assertEquals("a new trade never takes it", "seed/dat/FX_TRF/FX_TRF.dat",
                    catalog.forCase("SEED-TRADE-035", "FX_TRF", "FX_TRF", null).dat());
            assertEquals("an event's own over its body's", "seed/dat/FX_TRF/allocation-full.dat",
                    catalog.forEvent("SEED-EVENT-001", "allocation-full", "FX_TRF", "FX_TRF").dat());
            assertEquals("a body without one: the pair's", "seed/dat/FX_TRF/FX_TRF.dat",
                    catalog.forEvent("SEED-EVENT-003", "withdrawal", "FX_TRF", "FX_TRF").dat());
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }
    }

    @Test
    public void anEventCaseBooksItsOwnDatFileAndItsE2eCasesRequest() {
        SeedData catalog = SeedData.load(SeedData.CATALOG);    // the catalog alone, no local file
        for (String caseId : List.of("SEED-EVENT-001", "SEED-EVENT-011")) {
            String composition = caseId.equals("SEED-EVENT-001") ? "FX_TRF" : "FX_PSCRIPT_TRF";
            SeedData.Trade trade = catalog.forEvent(caseId, "allocation-full", composition,
                    composition.equals("FX_TRF") ? "FX_TRF" : "FX_PSCRIPT");
            assertEquals("seed/dat/" + composition + "/allocation-full.dat", trade.dat());
            JsonNode basic = Json.parse(SeedData.request(trade)).path("basic");
            assertTrue(caseId + ": the seed sends no entity", basic.path(ENTITY).isMissingNode());
            assertEquals(caseId + ": the event sends its E2E case's request", 0, trade.caseEventRequest().size());
        }
    }

    @Test
    public void aStepInCaseBooksItsVariantsBodyWithItsOwnDat() {
        SeedData catalog = SeedData.load(SeedData.CATALOG);
        SeedData.Trade full = catalog.forVariant("SEED-STEPIN-001", "stepin-full", "FX_TRF", "FX_TRF");
        assertEquals("trade-create-stepin-full", full.setup());
        assertEquals("seed/dat/FX_TRF/stepin-full.dat", full.dat());
        assertEquals("stepin-full", full.variant());
        assertEquals("the variant's body, the catalog giving no field, its case ID as Comment",
                withComment(TestData.setup("trade-create-stepin-full").forProduct("FX_TRF").request(),
                        "SEED-STEPIN-001"),
                Json.parse(SeedData.request(full)));
        JsonNode basic = Json.parse(SeedData.request(full)).path("basic");
        assertTrue("the seed sends no entity", basic.path(ENTITY).isMissingNode());
        assertEquals("seed/dat/FX_TRF/stepin-partial.dat",
                catalog.forVariant("SEED-STEPIN-002", "stepin-partial", "FX_TRF", "FX_TRF").dat());
        assertEquals("a variant case naming none, whose body gives none: the pair's", "seed/dat/FX_TRF/FX_TRF.dat",
                catalog.forVariant("SEED-STEPIN-099", "stepin-full", "FX_TRF", "FX_TRF").dat());
    }

    @Test
    public void badEntriesNameWhereTheyAre() {
        bad("""
                {"trades": {}}""", "a list of");
        bad("""
                {"trades": [{"productId": "FX_X"}]}""", "trades[0]: \"composition\"");
        bad("""
                {"trades": [{"composition": "FX_X"}]}""", "\"productId\"");
        bad("""
                {"trades": [{"composition": "FX_X", "productId": "P", "dat": "a/b.dat"}]}""", "trades[0]");
        bad("""
                {"trades": [{"composition": "FX_X", "productId": "P"}, {"composition": "FX_X", "productId": "P"}]}""",
                "listed twice");
        bad("""
                {"variants": {"StepIn": {"setup": "x"}}}""", "variants.StepIn");
        bad("""
                {"variants": {"stepin": {}}}""", "the variant's body");
        bad("""
                {"events": {"e": {"case": "TC-TRADE-X-FX_TRF-API-001"}}}""", "events.e");
        bad("""
                {"events": {"e": {"case": "TC-TRADE-AMENDMENT-<product_type>-API-001", "via": "update"}}}""",
                "no \"via\"");
        bad("""
                {"events": {"amendment": {"case": "TC-TRADE-AMENDMENT-<product_type>-API-001"}}}""",
                "events.amendment: the amendment is not a lifecycle event");
        bad("""
                {"amendment": {"case": "TC-TRADE-AMENDMENT-FX_TRF-API-001"}}""", "t.json amendment");
        bad("""
                {"events": {"e": {"case": "TC-TRADE-AMENDMENT-<product_type>-API-001", "dat": "FX_TRF/a.dat"}}}""",
                "events.e");
        bad("""
                {"eventSetup": {"setup": "x"}}""", "eventSetup");
        bad("""
                {"trades": [{"composition": "FX_X", "productId": "P", "taxonomy": "Complex Exotic"}]}""",
                "\"taxonomy\"");
        bad("""
                {"trades": [{"composition": "FX_X", "productId": "P", "taxonomy": "A"},
                            {"composition": "FX_X", "productId": "P", "taxonomy": "A"}]}""", "listed twice");
        bad("""
                {"itradeableTypes": []}""", "itradeableTypes:");
        bad("""
                {"itradeableTypes": {"FX_FSB": "FX_PSCRIPT_FSB"}}""", "full dotted name");
        bad("""
                {"itradeableTypes": {"FX_FSB": 1}}""", "full dotted name");
        bad("""
                {"itradeableTypes": {"FX FSB": "T.FSB"}}""", "\"composition\"");
        bad("""
                {"itradeableTypes": {"FX_FSB": "T.FSB", "FX_FSB2": "T.FSB"}}""", "one to one");
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"}}"""));
        try {
            catalog.trade("FX_CO", "FX_PSCRIPT", null);
            fail("a composition needs its Itradeable Type");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("has no Itradeable Type"));
        }
        try {
            catalog.trade("FX-TRF", "FX_TRF", null);
            fail("an ID is letters, digits and _");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("\"composition\" is an ID"));
        }
        try {
            catalog.trade("FX_TRF", "FX_TRF", "ComplexExotic (CorrOption)", null);
            fail("a taxonomy is words joined by :");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("\"taxonomy\""));
        }
        try {
            catalog.trade("FX_TRF", "FX_TRF", "nope");
            fail("no such variant");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("no variant 'nope'"));
        }
    }

    /** {@code request} with {@code comment} as {@code basic.traderComments}, as the seed sends a case giving none. */
    private static JsonNode withComment(String request, String comment) {
        ObjectNode body = (ObjectNode) Json.parse(request);
        ((ObjectNode) body.get("basic")).put(SeedData.TRADER_COMMENTS, comment);
        return body;
    }

    @Test
    public void aCaseSendsItsOwnFieldsDatFileAndBody() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "trades": [{"composition": "FX_TRF", "productId": "FX_TRF", "dat": "FX_TRF_PAIR.dat"}],
                 "cases": {"_comment": "skipped",
                           "SEED-TRADE-001": {"request": {"basic":
                               {"portfolio_BookingEntityTradePortfolioName": "PORTFOLIO_1",
                                                                    "riskPortfolio": "PORTFOLIO_1R"}}},
                           "SEED-TRADE-002": {"dat": "FX_TRF_CASE.dat", "setup": "trade-create-stepin-full",
                                              "request": {"basic": {"entity_CounterpartyLongName": null}}}}}"""));
        assertEquals(Set.of("SEED-TRADE-001", "SEED-TRADE-002"), catalog.caseIds());
        SeedData.Trade one = catalog.forCase("SEED-TRADE-001", "FX_TRF", "FX_TRF", "ComplexExotic");
        assertEquals("SEED-TRADE-001", one.caseId());
        assertEquals("seed/dat/FX_TRF/FX_TRF_PAIR.dat", one.dat());
        JsonNode basic = Json.parse(SeedData.request(one)).path("basic");
        assertEquals("PORTFOLIO_1", basic.path(SeedData.PORTFOLIO).asText());
        assertEquals("PORTFOLIO_1R", basic.path("riskPortfolio").asText());
        JsonNode setupBasic = Json.parse(TestData.setup(SeedData.DEFAULT_SETUP).request()).path("basic");
        assertEquals(setupBasic.path("buySellIndicator"), basic.path("buySellIndicator"));
        SeedData.Trade two = catalog.forCase("SEED-TRADE-002", "FX_TRF", "FX_TRF", "ComplexExotic");
        assertEquals("a case's own dat file is the seed's, even for a registered composition",
                "seed/dat/FX_TRF/FX_TRF_CASE.dat", two.dat());
        assertEquals("trade-create-stepin-full", two.setup());
        assertTrue(Json.parse(SeedData.request(two)).path("basic").path("entity_CounterpartyLongName").isMissingNode());
        SeedData.Trade three = catalog.forCase("SEED-TRADE-003", "FX_TRF", "FX_TRF", "ComplexExotic");
        // a case without fields of its own sends the setup body of its composition (the setup's byProduct included),
        // its case ID as Comment
        assertEquals(withComment(TestData.setup(SeedData.DEFAULT_SETUP).forProduct("FX_TRF").request(),
                "SEED-TRADE-003"), Json.parse(SeedData.request(three)));
        assertTrue("the setup body sends no entity",
                Json.parse(SeedData.request(three)).path("basic").path(ENTITY).isMissingNode());
        bad("""
                {"cases": {"SEED-TRADE-001": {"request": []}}}""", "\"request\"");
        bad("""
                {"cases": {"SEED-TRADE-001": {"dat": "a/b.dat"}}}""", "cases.SEED-TRADE-001");
        bad("""
                {"cases": {"SEED-TRADE-007": {"request": {"basic":
                    {"portfolio_BookingEntityTradePortfolioName": "TODO portfolio of FT2 SHA"}}}}}""",
                "cases.SEED-TRADE-007: request.basic.portfolio_BookingEntityTradePortfolioName is still TODO");
    }

    @Test
    public void aCasesLocalFileGoesOverItsCatalogEntry() {
        String catalogJson = """
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "events": {"termination": {"case": "TC-TRADE-EARLY-TERMINATION-<product_type>-API-001"}},
                 "cases": {"SEED-TRADE-001": {"request": {"basic":
                     {"portfolio_BookingEntityTradePortfolioName": "EXAMPLE_A",
                                                                  "riskPortfolio": "EXAMPLE_A"}}},
                           "SEED-EVENT-004": {"dat": "termination.dat", "eventRequest": {"keep": "E", "x": 1}}}}""";
        Map<String, JsonNode> files = Map.of(
                "SEED-TRADE-001", Json.parse("""
                        {"_comment": "real values", "sampleTrade": "T1",
                         "request": {"basic": {"riskPortfolio": "REAL_R", "entity_CounterpartyLongName": null,
                                               "marketers": [{"marketerId": "M1", "revenueShare": 100}]}}}"""),
                "SEED-TRADE-002", Json.parse("""
                        {"request": {"basic": {"portfolio_BookingEntityTradePortfolioName": "REAL_2"}}}"""),
                "SEED-EVENT-004", Json.parse("""
                        {"eventRequest": {"x": 2}}"""));
        SeedData catalog = SeedData.fromJson("t.json", Json.parse(catalogJson), files::get);
        JsonNode one = Json.parse(SeedData.request(catalog.forCase("SEED-TRADE-001", "FX_TRF", "FX_TRF", null)))
                .path("basic");
        assertEquals("the catalog's value where the file gives none", "EXAMPLE_A",
                one.path(SeedData.PORTFOLIO).asText());
        assertEquals("the file's over the catalog's", "REAL_R", one.path("riskPortfolio").asText());
        assertTrue("a null of the file deletes the field", one.path("entity_CounterpartyLongName").isMissingNode());
        assertEquals("M1", one.path("marketers").path(0).path("marketerId").asText());
        SeedData.Trade two = catalog.forCase("SEED-TRADE-002", "FX_TRF", "FX_TRF", null);
        assertEquals("a case with a file and no catalog entry", "REAL_2",
                Json.parse(SeedData.request(two)).path("basic").path(SeedData.PORTFOLIO).asText());
        SeedData.Trade event = catalog.forEvent("SEED-EVENT-004", "termination", "FX_TRF", "FX_TRF");
        assertEquals("the dat file stays the catalog's", "seed/dat/FX_TRF/termination.dat", event.dat());
        assertEquals(Json.parse("""
                {"keep": "E", "x": 2}"""), event.caseEventRequest());
        assertEquals("load reads the catalog alone", "EXAMPLE_A", Json.parse(SeedData.request(
                SeedData.fromJson("t.json", Json.parse(catalogJson)).forCase("SEED-TRADE-001", "FX_TRF", "FX_TRF",
                        null))).path("basic").path("riskPortfolio").asText());
        for (String[] bad : new String[][] {
                {"""
                 {"dat": "x.dat"}""", "seed/cases/SEED-TRADE-003.json: no key 'dat'"},
                {"""
                 {"request": []}""", "seed/cases/SEED-TRADE-003.json: {\"sampleTrade\""},
                {"""
                 {"request": {"basic": {"portfolio_BookingEntityTradePortfolioName": "TODO the portfolio"}}}""",
                 "SEED-TRADE-003.json: request.basic.portfolio_BookingEntityTradePortfolioName is still TODO"}}) {
            SeedData withBad = SeedData.fromJson("t.json", Json.parse(catalogJson),
                    id -> id.equals("SEED-TRADE-003") ? Json.parse(bad[0]) : null);
            try {
                withBad.forCase("SEED-TRADE-003", "FX_TRF", "FX_TRF", null);
                fail("refused: " + bad[0]);
            } catch (IllegalStateException e) {
                assertTrue(e.getMessage(), e.getMessage().contains(bad[1]));
            }
        }
    }

    @Test
    public void anEventCaseBooksItsBodyAndItsTemplateItsOwnFileOverThemWhenItHasOne() {
        Map<String, JsonNode> files = Map.of(
                "SEED-EVENT-005", Json.parse("""
                        {"request": {"basic": {"traderComments": "SEED-EVENT-005 note"}}}"""),
                "SEED-EVENT-007", Json.parse("""
                        {"sampleTrade": "T7",
                         "request": {"basic": {"portfolio_BookingEntityTradePortfolioName": "P7",
                           "effectiveDateTime": "2026-08-01T09:00:00Z"}},
                         "eventRequest": {"effectiveFrom": "2026-08-03T10:49:38.000Z", "reason": "Seed reason",
                                          "anyField": {"of": "its own"}}}"""));
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "events": {"termination": {"case": "TC-TRADE-EARLY-TERMINATION-<product_type>-API-001",
                                            "dat": "termination.dat"}}}"""), files::get);
        SeedData.Event termination = catalog.event("termination");
        JsonNode body = Json.parse(TestData.setup(SeedData.DEFAULT_SETUP).forProduct("FX_TRF").request()).path("basic");
        JsonNode template = Json.parse(TestData.forCase("TC-TRADE-EARLY-TERMINATION-FX_TRF-API-001").request());
        // no file: its body's trade, its case ID as Comment, the template's event
        SeedData.Trade four = catalog.forEvent("SEED-EVENT-004", "termination", "FX_TRF", "FX_TRF");
        catalog.requireOwnValues(four);
        JsonNode basic = Json.parse(SeedData.bookingRequest(four)).path("basic");
        assertEquals("its body's portfolio", body.path(SeedData.PORTFOLIO), basic.path(SeedData.PORTFOLIO));
        assertEquals("its body's risk portfolio", body.path("riskPortfolio"), basic.path("riskPortfolio"));
        assertEquals("its case ID as the trade's Comment", "SEED-EVENT-004",
                basic.path(SeedData.TRADER_COMMENTS).asText());
        assertFalse("no time not given", basic.has("effectiveDateTime") || basic.has("executionDateTime"));
        assertEquals(template, Json.parse(SeedData.eventRequest(termination, four)));
        // its file's request over the body, its eventRequest over the template: any field, as it is given
        SeedData.Trade seven = catalog.forEvent("SEED-EVENT-007", "termination", "FX_TRF", "FX_TRF");
        catalog.requireOwnValues(seven);
        JsonNode own = Json.parse(SeedData.bookingRequest(seven)).path("basic");
        assertEquals("P7", own.path(SeedData.PORTFOLIO).asText());
        assertEquals("its body's risk portfolio", body.path("riskPortfolio"), own.path("riskPortfolio"));
        assertEquals("SEED-EVENT-007 (Sample Trade T7)", own.path(SeedData.TRADER_COMMENTS).asText());
        assertEquals("2026-08-01T09:00:00Z", own.path("effectiveDateTime").asText());
        assertFalse("nothing derived from it", own.has("executionDateTime"));
        JsonNode event = Json.parse(SeedData.eventRequest(termination, seven));
        assertEquals("2026-08-03T10:49:38.000Z", event.path("effectiveFrom").asText());
        assertEquals("Seed reason", event.path("reason").asText());
        assertEquals(Json.parse("{\"of\": \"its own\"}"), event.path("anyField"));
        assertEquals("the rest is the template's", template.path("data"), event.path("data"));
        // a comment of its own is kept
        assertEquals("SEED-EVENT-005 note", Json.parse(SeedData.bookingRequest(
                catalog.forEvent("SEED-EVENT-005", "termination", "FX_TRF", "FX_TRF"))).path("basic")
                .path(SeedData.TRADER_COMMENTS).asText());
        // an event row's case needs no file whatever its ID; a trade case needs its file whatever its ID
        catalog.requireOwnValues(catalog.forEvent("SEED-UDP-EVENT-001", "termination", "FX_TRF", "FX_TRF"));
        for (String trade : new String[] {"SEED-TRADE-001", "SEED-EVENT-099"}) {
            try {
                catalog.requireOwnValues(catalog.forCase(trade, "FX_TRF", "FX_TRF", null));
                fail("a trade case without its own file is refused: " + trade);
            } catch (IllegalStateException e) {
                assertTrue(e.getMessage(), e.getMessage().contains("no seed/cases/" + trade + ".json"));
            }
        }
    }

    @Test
    public void aBookingNeedsItsCasesOwnPortfoliosAndSendsAnyCommentItGives() throws Exception {
        Map<String, JsonNode> files = Map.of(
                "SEED-TRADE-001", Json.parse("""
                        {"sampleTrade": "T1",
                          "request": {"basic": {"portfolio_BookingEntityTradePortfolioName": "P1",
                            "riskPortfolio": "P1",
                                                       "traderComments": "SEED-TRADE-001 (Sample Trade T1)"}}}"""),
                "SEED-TRADE-008", Json.parse("""
                        {"request": {"basic": {"portfolio_BookingEntityTradePortfolioName": "P8", "riskPortfolio": "P8",
                                               "traderComments": "SEED-TRADE-008"}}}"""),
                "SEED-TRADE-009", Json.parse("""
                        {"sampleTrade": "T9",
                          "request": {"basic": {"portfolio_BookingEntityTradePortfolioName": "P9",
                            "riskPortfolio": "P9",
                                                                    "traderComments": "SEED-TRADE-009"}}}"""),
                "SEED-TRADE-006", Json.parse("""
                        {"request": {"basic": {"portfolio_BookingEntityTradePortfolioName": "P6",
                          "riskPortfolio": "P6"}}}"""),
                "SEED-TRADE-007", Json.parse("""
                        {"request": {"basic": {"portfolio_BookingEntityTradePortfolioName": "P7", "riskPortfolio": "P7",
                                               "traderComments": "SEED-TRADE-001"}}}"""),
                "SEED-TRADE-002", Json.parse("""
                        {"request": {"basic": {"portfolio_BookingEntityTradePortfolioName": "P2",
                          "riskPortfolio": " "}}}"""),
                "SEED-TRADE-003", Json.parse("""
                        {"sampleTrade": "T3"}"""),
                "SEED-TRADE-005", Json.parse("""
                        {"request": {"basic": {"portfolio_BookingEntityTradePortfolioName": null,
                          "riskPortfolio": null}}}"""));
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"},
                 "cases": {"SEED-TRADE-004": {"request": {"basic":
                     {"portfolio_BookingEntityTradePortfolioName": "C4", "riskPortfolio": "C4"}}}}}"""),
                files::get);
        // the comment is never checked: the file's is sent as it is, the case ID and Sample Trade when it gives none
        for (String[] booked : new String[][] {
                {"SEED-TRADE-001", "SEED-TRADE-001 (Sample Trade T1)"},
                {"SEED-TRADE-008", "SEED-TRADE-008"},
                {"SEED-TRADE-006", "SEED-TRADE-006"},
                {"SEED-TRADE-007", "SEED-TRADE-001"},                       // a file copied from another case's
                {"SEED-TRADE-009", "SEED-TRADE-009"}}) {                    // written before it named the Sample Trade
            catalog.requireOwnValues(catalog.forCase(booked[0], "FX_TRF", "FX_TRF", null));
            assertEquals(booked[0], booked[1], Json.parse(SeedData.request(
                    catalog.forCase(booked[0], "FX_TRF", "FX_TRF", null))).path("basic")
                    .path(SeedData.TRADER_COMMENTS).asText());
        }
        for (String[] refused : new String[][] {
                {"SEED-TRADE-002", "seed/cases/SEED-TRADE-002.json gives no request.basic.riskPortfolio"},
                {"SEED-TRADE-003", "seed/cases/SEED-TRADE-003.json gives no request.basic." + SeedData.PORTFOLIO},
                {"SEED-TRADE-004", "SEED-TRADE-004: no seed/cases/SEED-TRADE-004.json"},
                // a portfolio given as null
                {"SEED-TRADE-005", "seed/cases/SEED-TRADE-005.json gives no request.basic." + SeedData.PORTFOLIO}}) {
            try {
                catalog.requireOwnValues(catalog.forCase(refused[0], "FX_TRF", "FX_TRF", null));
                fail(refused[0] + " is refused (the catalog's values do not count)");
            } catch (IllegalStateException e) {
                assertTrue(e.getMessage(), e.getMessage().contains(refused[1]));
            }
        }
        try (var in = getClass().getClassLoader().getResourceAsStream(SeedData.CATALOG)) {
            Json.MAPPER.readTree(in).path("cases").properties().forEach(e -> {
                for (String field : List.of("portfolio_BookingEntityTradePortfolioName", "riskPortfolio")) {
                    assertTrue(SeedData.CATALOG + " cases." + e.getKey() + " gives " + field
                                    + ": a SIT value goes in the case's own file",
                            e.getValue().path("request").path("basic").path(field).isMissingNode());
                }
            });
        }
    }

    @Test
    public void aBookingSendsTheBodyAsTheDataGivesItWithItsCasesProductId() {
        SeedData catalog = SeedData.fromJson("t.json", Json.parse("""
                {"itradeableTypes": {"FX_TRF": "Cortex.Finance.Tradeable.TRF"}}"""), id -> Json.parse(
                id.equals("SEED-TRADE-001") ? """
                        {"request": {"basic": {"riskPortfolio": "REAL_R", "productId": "FX_OTHER"}}}""" : """
                        {"request": {"basic": {"effectiveDateTime": "2026-08-30",
                          "executionDateTime": "any text"}}}"""));
        JsonNode basic = Json.parse(SeedData.bookingRequest(
                catalog.forCase("SEED-TRADE-001", "FX_TRF", "FX_TRF_DLYSTTL", null))).path("basic");
        assertEquals("the case's product ID, whatever a file gives", "FX_TRF_DLYSTTL",
                basic.path("productId").asText());
        assertEquals("the case's own value", "REAL_R", basic.path("riskPortfolio").asText());
        assertFalse("no time not given", basic.has("effectiveDateTime") || basic.has("executionDateTime"));
        basic = Json.parse(SeedData.bookingRequest(catalog.forCase("SEED-TRADE-002", "FX_TRF", "FX_TRF", null)))
                .path("basic");
        assertEquals("a time the case gives is sent as it is, never checked", "2026-08-30",
                basic.path("effectiveDateTime").asText());
        assertEquals("any text", basic.path("executionDateTime").asText());
    }

    @Test
    public void eachRunWritesItsOwnManifest() throws IOException {
        System.setProperty(ProjectPaths.PROPERTY, tmp.getRoot().toString());
        try {
            SeedData.forgetRun();
            String first = SeedData.startRun();
            assertEquals("a JVM belongs to the run it started", first, SeedData.startRun());
            SeedData.record(Json.MAPPER.createObjectNode().put("kind", "trade").put("composition", "FX_TRF"));
            SeedData.record(Json.MAPPER.createObjectNode().put("kind", "event").put("composition", "FX_TRF"));
            assertEquals(tmp.getRoot().toPath().resolve("target/seed/manifest-" + first + ".jsonl"),
                    SeedData.manifestFile());
            // another JVM's run, not an ancestor's: this JVM starts its own
            Files.writeString(SeedData.manifestDir().resolve(SeedData.RUN_MARKER), Long.MAX_VALUE + " 20000101-000000");
            SeedData.forgetRun();
            String second = SeedData.runId();
            assertEquals(first.length(), second.length());
            assertTrue(second, !second.equals("20000101-000000"));
            Files.writeString(SeedData.manifestDir().resolve("manifest-20000101-000000.jsonl"), "{\"kind\": \"old\"}\n");
            List<Path> manifests = SeedData.manifests(SeedData.manifestDir());
            assertEquals(List.of("manifest-20000101-000000.jsonl", "manifest-" + first + ".jsonl"),
                    manifests.stream().map(p -> p.getFileName().toString()).toList());
            assertEquals(2, SeedData.readManifest(SeedData.manifestDir().resolve("manifest-" + first + ".jsonl")).size());
            List<JsonNode> all = SeedData.readManifests(SeedData.manifestDir());
            assertEquals("old", all.get(0).path("kind").asText());
            assertEquals(3, all.size());
        } finally {
            SeedData.forgetRun();
        }
    }

    private static void bad(String json, String expected) {
        try {
            SeedData.fromJson("t.json", Json.parse(json));
            fail("expected an error with: " + expected);
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(expected));
        }
    }
}
