package com.example.module.oreo.glue.api;

import com.example.genie.model.GenieScenario;
import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.glue.ScenarioContext;
import com.example.module.oreo.testdata.CaseData;
import com.example.module.oreo.testdata.Json;
import com.example.module.oreo.testdata.SeedData;
import com.example.module.oreo.testdata.TestData;
import com.example.module.oreo.utils.DateUtil;
import com.example.module.oreo.utils.TradeApiClient;
import com.example.module.oreo.utils.TradeApiClient.CreatedTrade;
import com.example.module.oreo.utils.TradeApiClient.EventResult;
import com.example.module.oreo.utils.TradeApiClient.StellaTrade;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import cucumber.api.Scenario;
import cucumber.api.java.After;
import cucumber.api.java.Before;
import cucumber.api.java.en.Given;
import cucumber.api.java.en.Then;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The steps of the SIT seed ({@code SeedTest}, {@code docs/sit-seed.md}): book the trades and events of
 * {@link SeedData#catalog()} and write each trade, as soon as it is submitted, then each booking, or its failure, to the
 * run's manifest. They check only that a booking
 * happened (a trade ID, an approved task), never the response: the seed makes data, the E2E cases test it. A case
 * booked from the booking page ({@code via ui}, {@code seed_trade.snippet}) is stored for it
 * ({@link #storeForBookingPage}), filled in and booked by the UI steps, then approved here
 * ({@link #approveBookedFromPage}); each manifest line names its {@code channel}, {@code api} or {@code ui}. Once a
 * trade is live, the trades Stella booked for it go to its entry ({@link #putStellaTrades}).
 */
public class SeedSteps {

    private static final Logger log = LoggerFactory.getLogger(SeedSteps.class);
    private static final int MAX_ERROR = 500;

    /**
     * The manifest entry of a booking from the booking page, as JSON, from its first step until it is written: empty
     * once written; a scenario that ends with it set ended before its booking did ({@link #recordUnfinishedBooking}).
     */
    private static final String PAGE_ENTRY = "seed.entry";
    /** Where the booking page's Book step stores the answer of the trade's creation ({@code new_trade_page.snippet}). */
    private static final String PAGE_ANSWER = "tradeCreateResponse";

    private RestServiceResolver.Context ctx;

    @Before
    public void beforeScenario(Scenario scenario) {
        this.ctx = RestServiceResolver.from(scenario);
    }

    /**
     * Seed case {@code caseId}: a live trade of {@code composition} under {@code productId}, approved by the checker;
     * {@code taxonomy} (the ISDA taxonomy after its asset class) labels the booking.
     */
    @Given("^seed case '([^']*)' books a live trade of composition '([^']*)' and product ID '([^']*)' with taxonomy '([^']*)' via api$")
    public void bookCase(String caseId, String composition, String productId, String taxonomy) throws Exception {
        book(SeedData.catalog().forCase(caseId, composition, productId, taxonomy), "trade");
    }

    /**
     * Seed case {@code caseId}: a live trade of {@code composition} under {@code productId}, as {@link #bookCase},
     * with the body of the catalog's variant {@code variant} (stepin-full, ...) and the case's dat file and
     * portfolios.
     */
    @Given("^seed case '([^']*)' books a live '([^']*)' trade of composition '([^']*)' and product ID '([^']*)' via api$")
    public void bookVariant(String caseId, String variant, String composition, String productId) throws Exception {
        book(SeedData.catalog().forVariant(caseId, variant, composition, productId), "event");
    }

    /**
     * Seed case {@code caseId} ({@link #bookCase}) for the booking page: every value of its file
     * ({@link SeedData.Trade#caseRequest()}), its catalog entry's under it, stored by its dot path
     * ({@code basic.entity_CounterpartyLongName}, {@code basic.udf[0].key}) for the page to take; its product ID as
     * {@code productId} and its dat file's classpath path as {@code seed.dat}. Its manifest entry waits in
     * {@link #PAGE_ENTRY}. Nothing is stored when the case's own file is missing or lacks its portfolios
     * ({@link SeedData#requireOwnValues}).
     */
    @Given("^seed case '([^']*)' of composition '([^']*)', product ID '([^']*)' and taxonomy '([^']*)' is stored for the booking page$")
    public void storeForBookingPage(String caseId, String composition, String productId, String taxonomy) {
        SeedData.Trade trade = SeedData.catalog().forCase(caseId, composition, productId, taxonomy);
        SeedData.catalog().requireOwnValues(trade);
        ObjectNode entry = entry("trade", trade).put("channel", "ui");
        putPortfolios(entry, trade.caseRequest().path("basic"));
        // what the page is given, for the report: the case's values and the dat file
        entry.set("request", trade.caseRequest().deepCopy());
        entry.put("dat", trade.dat());
        Map<String, String> values = CaseData.flatten(trade.caseRequest());
        values.forEach(ctx::set);
        ctx.set("productId", trade.productId());
        ctx.set("seed.dat", trade.dat());
        ctx.set(PAGE_ENTRY, Json.compact(entry));
        ctx.write("[seed] " + values.size() + " value(s) of " + caseId + " stored for the booking page: "
                + values.keySet());
    }

    /**
     * The trade the booking page's Book submitted ({@link #PAGE_ANSWER}) approved by the checker until it is live, as
     * {@link #bookCase} does, with the trades Stella booked for it ({@link #putStellaTrades}), and its manifest entry
     * written: {@code submitted} before the approval, then {@code booked} or {@code failed}. The entry's
     * {@code notFilled} lists the case's values the page took no step for or never filled in
     * ({@link ScenarioContext#FILLED}).
     */
    @Then("^the seed trade booked from the booking page is approved by the checker and live$")
    public void approveBookedFromPage() {
        ObjectNode entry = (ObjectNode) Json.parse(ctx.get(PAGE_ENTRY));
        String caseId = entry.path("case").asText();
        try {
            CreatedTrade live = TradeApiClient.approveSubmissionUntilLive(ctx.helper(),
                    Json.parse(ctx.get(PAGE_ANSWER)), caseId, submitted -> submitted(entry, submitted));
            ctx.set("createdTradeId", live.tradeId());
            putStellaTrades(entry, live.tradeId(), caseId);
            notFilled(entry);
            done(entry);
        } catch (Exception | AssertionError e) {
            notFilled(entry);
            fail(entry, e);
            throw e;
        } finally {
            ctx.set(PAGE_ENTRY, "");
        }
    }

    /**
     * A booking from the booking page that ended before its last step (the login, a field, Book failed) goes to the
     * manifest as {@code failed}, with the scenario's error and, when Book answered, its trade and task IDs.
     */
    @After
    public void recordUnfinishedBooking(Scenario scenario) {
        String pending = ctx.find(PAGE_ENTRY);
        if (pending == null || pending.isEmpty()) return;
        ObjectNode entry = (ObjectNode) Json.parse(pending);
        String answer = ctx.find(PAGE_ANSWER);
        if (answer != null && !answer.isBlank()) {
            JsonNode created = Json.parse(answer);
            entry.put("tradeId", created.at("/data/trade/id").asText(""))
                    .put("taskId", created.at("/data/checkerContext/taskId").asText(""));
        }
        notFilled(entry);
        Throwable error = ((GenieScenario) scenario).getError();
        fail(entry, error != null ? error
                : new AssertionError("the scenario ended before its trade was approved (status " + scenario.getStatus()
                        + ")"));
        ctx.set(PAGE_ENTRY, "");
    }

    /**
     * Puts in {@code entry} the case's values ({@code entry.request}, by dot path) that no step filled in so far: none
     * of {@link ScenarioContext#filled()} is the value or one that covers it ({@code basic.udf} covers
     * {@code basic.udf[0].key}).
     */
    private void notFilled(ObjectNode entry) {
        List<String> filled = ctx.filled();
        var missing = entry.putArray("notFilled");
        for (String key : CaseData.flatten(entry.path("request")).keySet()) {
            boolean taken = filled.stream().anyMatch(f -> key.equals(f) || key.startsWith(f + "[")
                    || key.startsWith(f + "."));
            if (!taken) missing.add(key);
        }
    }

    /**
     * The booking's portfolio and risk portfolio, from its body's {@code basic} ({@link SeedData#PORTFOLIO},
     * {@link SeedData#RISK_PORTFOLIO}), as {@code entry}'s {@code portfolioId} and {@code riskPortfolio}: the
     * manifest's and the report's names, whatever the API calls them.
     */
    private static void putPortfolios(ObjectNode entry, JsonNode basic) {
        if (basic.hasNonNull(SeedData.PORTFOLIO)) entry.put("portfolioId", basic.get(SeedData.PORTFOLIO).asText());
        if (basic.hasNonNull(SeedData.RISK_PORTFOLIO)) {
            entry.put("riskPortfolio", basic.get(SeedData.RISK_PORTFOLIO).asText());
        }
    }

    /** Books {@code trade} live; {@code kind} files it in the manifest ({@code trade}, or {@code event} for a step-in). */
    private void book(SeedData.Trade trade, String kind) throws Exception {
        ObjectNode entry = entry(kind, trade);
        try {
            live(trade, entry);
            done(entry);
        } catch (Exception | AssertionError e) {
            fail(entry, e);
            throw e;
        }
    }

    /**
     * Seed case {@code caseId}: the catalog's lifecycle event {@code event} on a new live trade of {@code composition}
     * under {@code productId}, booked with the case's fields ({@code cases}), the event triggered by the maker with its
     * E2E case's request and the seed case's {@code eventRequest} over it (its {@code ${tradeId}} the new trade's ID,
     * {@link TestData#withTradeId}; its {@code tradeLinkIdsBySourceTradeId}, when the request gives one, the trade's
     * reference leg in Stella when the trade is back-to-back, none when it is single-leg,
     * {@link SeedData#withTradeLink}, Stella read again until it says which, {@link SeedData#linkDecided}) and, when it
     * made a checker task, approved by the checker.
     */
    @Given("^seed case '([^']*)' books event '([^']*)' on a new live trade of composition '([^']*)' and product ID '([^']*)' via api$")
    public void bookEvent(String caseId, String event, String composition, String productId) throws Exception {
        SeedData.Trade trade = SeedData.catalog().forEvent(caseId, event, composition, productId);
        SeedData.Event e = SeedData.catalog().event(event);
        ObjectNode entry = entry("event", trade).put("event", e.name()).put("eventCase", e.caseId());
        try {
            String request = SeedData.eventRequest(e, trade);
            CreatedTrade live = live(trade, entry);
            request = TestData.withTradeId(withAmounts(request, live.tradeId(), trade), live.tradeId());
            if (SeedData.asksForLink(request) && !SeedData.linkDecided(entry.path("stellaTrades"))) {
                putStellaTrades(entry, live.tradeId(), caseId, SeedData::linkDecided);
            }
            request = SeedData.withTradeLink(request, live.tradeId(), entry);
            entry.set("eventRequest", sentEvent(request, live.tradeId()));
            showSent(caseId + ": event " + e.name() + " on trade " + live.tradeId() + ", triggered",
                    entry.get("eventRequest"));
            EventResult result = TradeApiClient.triggerEventWithBody(ctx.helper(), List.of(live.tradeId()),
                    TestUser.MAKER, request, e.caseId()).get(0);
            result.childTradeIds().forEach(entry.putArray("childTradeIds")::add);
            approved(entry, result.checkerTaskId());
        } catch (Exception | AssertionError ex) {
            fail(entry, ex);
            throw ex;
        }
    }

    /**
     * Seed case {@code caseId}: the catalog's amendment ({@link SeedData#amendment()}), not a lifecycle event, on a new
     * live trade of {@code composition} under {@code productId}, booked with the case's fields ({@code cases}): the
     * trade's update sent by the maker with the amendment's E2E case's request and the seed case's
     * {@code eventRequest} over it (its {@code ${tradeId}} the new trade's ID, {@link TestData#withTradeId}), its task
     * approved by the checker. Its manifest line is an event's, named {@code amendment}: the report lists it with the
     * events.
     */
    @Given("^seed case '([^']*)' books an amendment on a new live trade of composition '([^']*)' and product ID '([^']*)' via api$")
    public void bookAmendment(String caseId, String composition, String productId) throws Exception {
        SeedData.Trade trade = SeedData.catalog().forAmendment(caseId, composition, productId);
        SeedData.Event amendment = SeedData.catalog().amendment();
        ObjectNode entry = entry("event", trade).put("event", amendment.name()).put("eventCase", amendment.caseId());
        try {
            String request = SeedData.eventRequest(amendment, trade);
            CreatedTrade live = live(trade, entry);
            request = TestData.withTradeId(request, live.tradeId());
            entry.set("eventRequest", Json.parse(request));
            showSent(caseId + ": the amendment of trade " + live.tradeId() + ", sent as the trade's update",
                    entry.get("eventRequest"));
            approved(entry, TradeApiClient.provisionPendingAmendmentWithBody(ctx.helper(), live.tradeId(), request,
                    amendment.caseId()).taskId());
        } catch (Exception | AssertionError ex) {
            fail(entry, ex);
            throw ex;
        }
    }

    /**
     * The task {@code taskId} an event or amendment made, as {@code entry}'s {@code eventTaskId}, approved by the
     * checker when there is one; {@code entry} then written as booked.
     */
    private void approved(ObjectNode entry, String taskId) {
        entry.put("eventTaskId", taskId);
        if (!taskId.isBlank()) {
            TradeApiClient.approveTask(ctx.helper(), taskId, TestUser.CHECKER);
        }
        done(entry);
    }

    /**
     * {@code request} with its shares of the notional ({@code [50%, 50%]}) replaced by the amounts of the notional of
     * trade {@code tradeId}, as the E2E event step sends them; {@code request} itself when it gives none.
     */
    private String withAmounts(String request, String tradeId, SeedData.Trade trade) throws Exception {
        JsonNode body = Json.parse(request);
        if (!ApiRequestSteps.hasShares(body)) return request;
        ObjectNode withAmounts = (ObjectNode) body;
        ApiRequestSteps.putAmounts(withAmounts, ApiRequestSteps.notionalOf(ctx.helper(), tradeId, trade.caseId()));
        return Json.MAPPER.writeValueAsString(withAmounts);
    }

    /**
     * The event body as sent, for the manifest: {@code request} with its {@code tradeIds} replaced by the trade's, as
     * {@link TradeApiClient#triggerEventWithBody} does.
     */
    private static JsonNode sentEvent(String request, String tradeId) {
        JsonNode body = Json.parse(request);
        if (body instanceof ObjectNode object) object.putArray("tradeIds").add(tradeId);
        return body;
    }

    /**
     * A live trade of {@code trade}: its body ({@link SeedData#bookingRequest}, its times as the case gives them;
     * {@code TestDataTool seed-payload} prints the same) and dat file,
     * the body shown before it is sent ({@link #showSent}). The body's portfolio and risk portfolio go to
     * {@code entry}, and so do the body as sent and the dat path; its trade and task IDs as soon as it is submitted,
     * when {@code entry} goes to the manifest as {@code submitted} ({@link #submitted}). Nothing is sent when the
     * case's own file is missing or lacks its portfolios ({@link SeedData#requireOwnValues}).
     */
    private CreatedTrade live(SeedData.Trade trade, ObjectNode entry) throws Exception {
        SeedData.catalog().requireOwnValues(trade);
        String what = trade.caseId() != null ? trade.caseId() : trade.setup();
        String request = SeedData.bookingRequest(trade);
        putPortfolios(entry, Json.parse(request).path("basic"));
        // what is sent, for the report: the trade part of the request (its product ID set) and the dat file
        entry.set("request", Json.parse(request));
        entry.put("dat", trade.dat());
        showSent(what + ": the trade part of the create request, sent with dat file " + trade.dat(),
                entry.get("request"));
        CreatedTrade live = TradeApiClient.provisionLiveTradeWithBody(ctx.helper(), request, trade.productId(),
                trade.dat(), what, submitted -> submitted(entry, submitted));
        ctx.set("createdTradeId", live.tradeId());
        putStellaTrades(entry, live.tradeId(), what);
        return live;
    }

    /**
     * The trades Stella booked for live trade {@code tradeId} ({@link TradeApiClient#stellaTrades}), as
     * {@code entry}'s {@code stellaTrades} ({@code tradeId}, {@code leg}, {@code packageId} each; empty while Stella
     * has not acknowledged the trade), in the scenario log and the run's log; {@code what} names the booking. Read
     * once: Stella may not have acknowledged a trade that just went live. A read that fails goes to
     * {@code stellaError} and fails no trade: the booking is OREO's. A triggered event on the trade whose request gives
     * a link needs them ({@link SeedData#withTradeLink}): a back-to-back trade's links to its reference leg, a
     * single-leg one's sends no link; it reads them again until they say which ({@link #bookEvent}), and without them
     * the event is not sent. An event whose request gives none never asks.
     */
    private void putStellaTrades(ObjectNode entry, String tradeId, String what) {
        putStellaTrades(entry, tradeId, what, null);
    }

    /**
     * As {@link #putStellaTrades(ObjectNode, String, String)}, Stella read again until {@code until} accepts its
     * trades (as {@code entry}'s {@code stellaTrades}), when it is not {@code null}, for
     * {@link TradeApiClient#waitForStellaTrades} at most; a read that succeeds clears an earlier {@code stellaError}.
     */
    private void putStellaTrades(ObjectNode entry, String tradeId, String what, Predicate<JsonNode> until) {
        String message;
        try {
            List<StellaTrade> trades = until == null
                    ? TradeApiClient.stellaTrades(ctx.helper(), tradeId, TestUser.MAKER)
                    : TradeApiClient.waitForStellaTrades(ctx.helper(), tradeId, TestUser.MAKER,
                            read -> until.test(stellaTrades(read)), what);
            entry.remove("stellaError");
            entry.set("stellaTrades", stellaTrades(trades));
            message = "[seed] " + what + ": trade " + tradeId
                    + (trades.isEmpty() ? " not acknowledged by Stella yet" : " is Stella's " + described(trades));
        } catch (Exception | AssertionError e) {
            entry.put("stellaError", shortened(String.valueOf(e.getMessage())));
            message = "[seed] " + what + ": the trades Stella booked for trade " + tradeId + " could not be read: "
                    + entry.get("stellaError").asText();
        }
        log.info("{}", message);
        ctx.write(message);
    }

    /** {@code trades} as a manifest line's {@code stellaTrades}: {@code tradeId}, {@code leg}, {@code packageId}. */
    private static ArrayNode stellaTrades(List<StellaTrade> trades) {
        ArrayNode out = Json.MAPPER.createArrayNode();
        trades.forEach(t -> out.addObject().put("tradeId", t.tradeId()).put("leg", t.leg())
                .put("packageId", t.packageId()));
        return out;
    }

    /** {@code trades}, at least one, for the logs: {@code S1 (ReferenceLeg), S2 (BtbToRisk), package P1}. */
    private static String described(List<StellaTrade> trades) {
        String legs = String.join(", ", trades.stream()
                .map(t -> t.tradeId() + (t.leg().isEmpty() ? "" : " (" + t.leg() + ")")).toList());
        String packageId = trades.get(0).packageId();
        return packageId.isEmpty() ? legs : legs + ", package " + packageId;
    }

    /**
     * Writes {@code entry} to the manifest as {@code submitted}, with the IDs of {@code trade}, just submitted, before
     * its approval: a booking that ends in no line of its own (the run killed, timed out) still names its trade, and
     * its {@code booked} or {@code failed} line, later, keeps them.
     */
    private static void submitted(ObjectNode entry, CreatedTrade trade) {
        entry.put("tradeId", trade.tradeId()).put("taskId", trade.taskId()).put("status", "submitted");
        SeedData.record(entry);
    }

    private static ObjectNode entry(String kind, SeedData.Trade trade) {
        ObjectNode entry = Json.MAPPER.createObjectNode();
        entry.put("at", DateUtil.format(DateUtil.now()));
        String env = System.getenv("OREO_SEED_ENV");
        if (env != null && !env.isBlank()) entry.put("env", env.trim());
        entry.put("run", SeedData.runId());
        if (trade.caseId() != null) entry.put("case", trade.caseId());
        entry.put("kind", kind).put("channel", "api")
                .put("itradeableType", trade.itradeableType()).put("composition", trade.composition())
                .put("productId", trade.productId())
                .put("setup", trade.setup());
        if (trade.taxonomy() != null) entry.put("taxonomy", trade.taxonomy());
        if (trade.variant() != null) entry.put("variant", trade.variant());
        return entry;
    }

    private void done(ObjectNode entry) {
        entry.put("status", "booked");
        SeedData.record(entry);
        ctx.write("[seed] " + summary(entry));
    }

    private void fail(ObjectNode entry, Throwable e) {
        entry.put("status", "failed").put("error", shortened(String.valueOf(e.getMessage())));
        SeedData.record(entry);
        ctx.write("[seed] " + summary(entry));
    }

    /** {@code message} cut to {@link #MAX_ERROR} characters, for the manifest. */
    private static String shortened(String message) {
        return message.length() > MAX_ERROR ? message.substring(0, MAX_ERROR) + "..." : message;
    }

    /**
     * Shows {@code body}, about to be sent, as {@code what}: pretty, in the scenario log (the step's output in the
     * report) and the run's log, before the request, so a request that fails shows it too.
     */
    private void showSent(String what, JsonNode body) {
        String message = "[seed] " + what + ":\n" + Json.pretty(body);
        log.info("{}", message);
        ctx.write(message);
    }

    /** {@code entry} without the bodies it sent, for its line in the scenario log: {@link #showSent} showed them. */
    private static String summary(ObjectNode entry) {
        ObjectNode copy = entry.deepCopy();
        copy.remove(List.of("request", "eventRequest"));
        return Json.compact(copy);
    }
}
