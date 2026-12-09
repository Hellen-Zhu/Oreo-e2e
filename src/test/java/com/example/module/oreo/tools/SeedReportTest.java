package com.example.module.oreo.tools;

import com.example.module.oreo.testdata.Json;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SeedReportTest {

    @Test
    public void theReportShowsEachBookingsItradeableType() {
        List<JsonNode> entries = List.of(
                Json.parse("""
                        {"kind": "trade", "channel": "ui", "composition": "FX_FSB", "productId": "FX_PSCRIPT",
                         "status": "booked"}"""),
                Json.parse("""
                        {"kind": "trade", "itradeableType": "T.Recorded", "composition": "FX_TRF",
                         "productId": "FX_TRF", "status": "booked"}"""),
                Json.parse("""
                        {"kind": "trade", "composition": "FX_NEW", "productId": "FX_NEW", "status": "failed"}"""));
        List<JsonNode> filled = SeedReport.withItradeableTypes(entries,
                Map.of("FX_FSB", "Cortex.Finance.Tradeable.PayoffScript.Ctrl.FloatingStrikeB",
                        "FX_TRF", "Cortex.Finance.Tradeable.TRF"));
        assertEquals("Cortex.Finance.Tradeable.PayoffScript.Ctrl.FloatingStrikeB",
                filled.get(0).path("itradeableType").asText());
        assertEquals("T.Recorded", filled.get(1).path("itradeableType").asText());
        assertTrue(filled.get(2).path("itradeableType").isMissingNode());
        String csv = SeedReport.csv(filled);
        assertTrue(csv, csv.startsWith("run,tradeId,env,kind,channel,case,itradeableType,composition,productId,taxonomy,portfolioId,"));
        assertTrue(csv, csv.contains(",,,trade,ui,,Cortex.Finance.Tradeable.PayoffScript.Ctrl.FloatingStrikeB,FX_FSB,FX_PSCRIPT,"));
    }

    @Test
    public void thePageHoldsTheDataWhereTheMarkIs() throws java.io.IOException {
        String template = java.nio.file.Files.readString(
                com.example.module.oreo.testdata.ProjectPaths.projectRoot().resolve(SeedReport.TEMPLATE));
        String json = SeedReport.model("20261120-153000", 2, List.of(Json.parse("""
                {"kind": "trade", "case": "SEED-TRADE-001", "tradeId": "T1", "status": "failed",
                 "error": "</script><b>"}""")));
        String page = SeedReport.page(template, json);
        assertTrue(!page.contains(SeedReport.DATA_MARK));
        assertTrue(page.contains("\\u003c/script>\\u003cb>"));
        assertTrue(page.contains("\"run\":\"20261120-153000\""));
        try {
            SeedReport.page("<html></html>", json);
            org.junit.Assert.fail("a template without the mark");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(SeedReport.DATA_MARK));
        }
    }

    @Test
    public void eachSeedCaseHasTheDatFileItBooks() throws java.io.IOException {
        List<SeedReport.CaseDat> dats = SeedReport.caseDats(
                com.example.module.oreo.testdata.ProjectPaths.projectRoot(),
                com.example.module.oreo.testdata.SeedData.catalog());
        Map<String, SeedReport.CaseDat> byCase = new java.util.HashMap<>();
        dats.forEach(d -> byCase.put(d.caseId(), d));
        assertEquals("one row per seed case, commented-out rows too", dats.size(), byCase.size());
        assertEquals("src/test/resources/seed/dat/FXBO/FX_BO_MULTIDIGI_Precious.dat",
                byCase.get("SEED-TRADE-008").path());
        assertEquals("src/test/resources/seed/dat/FXBO/FX_BO_MULTIDIGI.dat", byCase.get("SEED-TRADE-009").path());
        assertEquals("src/test/resources/seed/dat/FX_TRF/FX_TRF_DLYSTTL.dat", byCase.get("SEED-TRADE-037").path());
        assertEquals("src/test/resources/seed/dat/FX_TRF/amendment.dat", byCase.get("SEED-EVENT-002").path());
        for (SeedReport.CaseDat d : dats) {
            assertTrue(d.caseId() + " books a seed file, never data/dat: " + d.path(),
                    d.path().startsWith(SeedReport.RESOURCES + com.example.module.oreo.testdata.SeedData.SEED_DAT_DIR
                            + d.composition() + "/"));
            if (d.state() == SeedReport.DatState.shared) {
                assertTrue(d.caseId(), d.sameAs() != null && !d.sameAs().equals(d.caseId()));
            }
        }
    }

    @Test
    public void eachSeedCasesPayloadBooksItsRowsProductId() throws java.io.IOException {
        Map<String, List<String>> rows = SeedReport.seedRows(
                com.example.module.oreo.testdata.ProjectPaths.projectRoot());
        assertEquals(List.of("FX_PSCRIPT_TRF", "FX_PSCRIPT", "ComplexExotic", "", ""), rows.get("SEED-TRADE-024"));
        // a row of the amendment's own step, no event column: its event is the amendment
        assertEquals(List.of("FX_TRF", "FX_TRF", "", com.example.module.oreo.testdata.SeedData.AMENDMENT, ""),
                rows.get("SEED-EVENT-002"));
        com.example.module.oreo.testdata.SeedData catalog = com.example.module.oreo.testdata.SeedData.catalog();
        rows.forEach((caseId, cells) -> {
            com.fasterxml.jackson.databind.JsonNode basic = com.example.module.oreo.testdata.Json.parse(
                    com.example.module.oreo.testdata.SeedData.bookingRequest(SeedReport.trade(catalog, caseId, cells)))
                    .path("basic");
            assertEquals(caseId, cells.get(1), basic.path("productId").asText());
        });
    }

    @Test
    public void theCsvListsTheTradesStellaBookedForEachBooking() {
        String csv = SeedReport.csv(List.of(
                Json.parse("""
                        {"kind": "trade", "tradeId": "T1", "status": "booked", "stellaTrades": [
                          {"tradeId": "S1", "leg": "ReferenceLeg", "packageId": "P1"},
                          {"tradeId": "S2", "leg": "BtbToRisk", "packageId": "P1"},
                          {"tradeId": "S3", "leg": "RiskToBtb", "packageId": "P1"}]}"""),
                Json.parse("""
                        {"kind": "trade", "tradeId": "T2", "status": "booked", "stellaTrades": [
                          {"tradeId": "S4", "leg": "ReferenceLeg", "packageId": ""}]}"""),
                Json.parse("""
                        {"kind": "trade", "tradeId": "T3", "status": "booked",
                         "stellaError": "GET /stella/request-messages returned HTTP 429"}"""),
                Json.parse("{\"kind\": \"trade\", \"tradeId\": \"T4\", \"status\": \"booked\"}")));
        List<String> lines = csv.lines().toList();
        List<String> header = List.of(lines.get(0).split(",", -1));
        // a cell with commas is quoted: split on the commas outside quotes, then unquote
        java.util.function.BiFunction<Integer, String, String> at = (row, column) -> lines.get(row)
                .split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", -1)[header.indexOf(column)].replace("\"", "");
        assertEquals("S1,S2,S3", at.apply(1, "stellaTradeIds"));
        assertTrue("one quoted cell in the CSV", lines.get(1).contains("\"S1,S2,S3\""));
        assertEquals("ReferenceLeg,BtbToRisk,RiskToBtb", at.apply(1, "stellaLegs"));
        assertEquals("a package once", "P1", at.apply(1, "stellaPackageIds"));
        assertEquals("S4", at.apply(2, "stellaTradeIds"));
        assertEquals("no package", "", at.apply(2, "stellaPackageIds"));
        assertEquals("", at.apply(3, "stellaTradeIds"));
        assertEquals("GET /stella/request-messages returned HTTP 429", at.apply(3, "stellaError"));
        assertEquals("a line written before the seed read Stella", "", at.apply(4, "stellaLegs"));
        assertEquals("childTradeIds stays a space-joined array", "C1 C2", SeedReport.text(
                Json.parse("{\"childTradeIds\": [\"C1\", \"C2\"]}"), "childTradeIds"));
    }

    @Test
    public void aStepInIsReportedAmongTheEventsWhateverItsRunWrote() {
        List<JsonNode> in = List.of(
                Json.parse("{\"kind\": \"trade\", \"case\": \"SEED-TRADE-001\"}"),
                Json.parse("{\"kind\": \"trade\", \"variant\": \"stepin-full\"}"),
                Json.parse("{\"kind\": \"event\", \"case\": \"SEED-STEPIN-002\", \"variant\": \"stepin-partial\"}"),
                Json.parse("{\"kind\": \"event\", \"event\": \"termination\"}"));
        List<String> kinds = SeedReport.asEvents(in).stream().map(e -> e.path("kind").asText()).toList();
        assertEquals(List.of("trade", "event", "event", "event"), kinds);
        assertEquals("the manifest's line is left as it was", "trade", in.get(1).path("kind").asText());
    }

    @Test
    public void aBookingLeftSubmittedIsReportedFailedWithItsTrade() {
        List<JsonNode> in = List.of(
                Json.parse("{\"kind\": \"trade\", \"case\": \"SEED-TRADE-001\", \"tradeId\": \"T-1\", \"status\": \"submitted\"}"),
                Json.parse("{\"kind\": \"trade\", \"case\": \"SEED-TRADE-002\", \"tradeId\": \"T-2\", \"status\": \"submitted\"}"),
                Json.parse("{\"kind\": \"trade\", \"case\": \"SEED-TRADE-002\", \"tradeId\": \"T-2\", \"status\": \"booked\"}"));
        List<JsonNode> latest = SeedReport.unfinishedAsFailed(SeedReport.latest(in));
        assertEquals(2, latest.size());
        assertEquals("failed", latest.get(0).path("status").asText());
        assertEquals("T-1", latest.get(0).path("tradeId").asText());
        assertEquals(SeedReport.UNFINISHED, latest.get(0).path("error").asText());
        assertEquals("a later line of the booking wins over its submitted line", "booked",
                latest.get(1).path("status").asText());
        assertEquals("the manifest's line is left as it was", "submitted", in.get(0).path("status").asText());
    }

    @Test
    public void aReportMergesTheRunsItNamesTheLatestLineWinning() {
        List<String> all = List.of("20261120-100000", "20261120-110000", "20261120-120000");
        assertEquals(List.of("20261120-120000"), SeedReport.runs(null, all));
        assertEquals(all, SeedReport.runs("all", all));
        assertEquals(List.of("20261120-110000", "20261120-120000"), SeedReport.runs("20261120-110000..", all));
        assertEquals("oldest first, whatever the order given, each once",
                List.of("20261120-100000", "20261120-120000"),
                SeedReport.runs("20261120-120000,20261120-100000,20261120-120000", all));
        for (String bad : List.of("20261120-130000", "20261120-100000,nope", "nope..")) {
            try {
                SeedReport.runs(bad, all);
                org.junit.Assert.fail(bad + " is refused");
            } catch (IllegalArgumentException e) {
                assertTrue(e.getMessage(), e.getMessage().contains("no run"));
            }
        }
        List<JsonNode> merged = SeedReport.latest(List.of(
                Json.parse("{\"run\": \"r1\", \"kind\": \"trade\", \"case\": \"SEED-TRADE-001\", \"status\": \"failed\"}"),
                Json.parse("{\"run\": \"r1\", \"kind\": \"trade\", \"case\": \"SEED-TRADE-002\", \"status\": \"booked\"}"),
                Json.parse("{\"run\": \"r2\", \"kind\": \"trade\", \"case\": \"SEED-TRADE-001\", \"status\": \"booked\"}")));
        assertEquals(2, merged.size());
        assertEquals("the rerun's line wins", "r2", merged.get(0).path("run").asText());
        assertEquals("booked", merged.get(0).path("status").asText());
    }

    @Test
    public void seedDatsListsTheNewTradesThenTheEventsAndStepInsTogether() throws java.io.IOException {
        List<SeedReport.CaseDat> dats = SeedReport.caseDats(
                com.example.module.oreo.testdata.ProjectPaths.projectRoot(),
                com.example.module.oreo.testdata.SeedData.catalog());
        List<String> kinds = dats.stream().map(SeedReport.CaseDat::kind).toList();
        int firstEvent = kinds.indexOf("event");
        assertTrue("trades first: " + kinds, firstEvent > 0 && kinds.subList(firstEvent, kinds.size()).stream()
                .allMatch("event"::equals));
        for (SeedReport.CaseDat d : dats) {
            assertEquals(d.caseId(), d.caseId().startsWith("SEED-TRADE-") ? "trade" : "event", d.kind());
        }
    }
}
