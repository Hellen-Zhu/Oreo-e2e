package com.example.module.oreo.utils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.example.genie.module.rest.service.RequestResponseHelper;
import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.testdata.TestData;
import com.example.module.oreo.testdata.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The trade endpoints as Java glue calls them, with those of the maker-checker flow around a trade (checker tasks,
 * the blotter's trades, notifications, lifecycle events): their paths, for the requests here and for the UI steps
 * that wait for a response; the requests that provision a trade from {@code data/setup/} (the {@code provision...}
 * methods, for the API and the UI provisioning steps alike); what their responses say, so that no step reads a
 * response path. It holds no scenario state: a method returns the IDs it created and the caller stores them. A path
 * is relative to {@code rest.base.url}; a UI step waits for a response whose URL contains it. API snippets use the
 * built-in REST steps, not this class.
 */
public final class TradeApiClient {

    private static final Logger log = LoggerFactory.getLogger(TradeApiClient.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    /** An amendment's response names its checker task only in its message: "... TaskId: <id>". */
    private static final Pattern TASK_ID_IN_MSG = Pattern.compile("TaskId:\\s*(\\S+)");
    /** {@link #TRADE_STATUS} of a trade whose creation was approved, as the API snippets assert it. */
    public static final String LIVE = "Live";
    /** {@link #TRADE_STATUS} of a trade an approved event closed (cancellation, allocation, ...). */
    public static final String DEAD = "Dead";
    /** {@link #TRADE_STATUS} of a submitted trade waiting for its checker, as trade_creation asserts it. */
    private static final String PENDING_APPROVAL = "Pending Approval Draft";
    /** Where a trade's answer gives its status. */
    private static final String TRADE_STATUS = "/data/trade/basic/physicalStatus";
    /**
     * How long a trade may take to read its status after an approval, which is processed asynchronously. A constant
     * while the wait is a workaround; a slower environment needs a longer one here.
     */
    private static final long APPROVAL_TIMEOUT_SECONDS = 60;
    /** How long the seed waits for Stella to accept a live trade's booking ({@link #waitForStellaAck}). */
    private static final long STELLA_TIMEOUT_SECONDS = 60;
    /** What a read of a trade the server does not find yet (404) is logged and reported as, beside its statuses. */
    private static final String NOT_FOUND = "(404 not found)";

    /** Creates a trade, with {@code ?tradeAction=SUBMIT} or {@code SAVE}: the new trade page sends one of them. */
    public static final String CREATE_TRADE_PATH = "/trades/create";
    public static final String SUBMIT_TRADE_PATH = CREATE_TRADE_PATH + "?tradeAction=SUBMIT";
    public static final String SAVE_TRADE_PATH = CREATE_TRADE_PATH + "?tradeAction=SAVE";
    /** The risk of the trade on the new trade page, before it exists. */
    public static final String CALCULATE_RISK_FOR_NEW_PATH = "/trades/calculate-risk-for-new";
    /** The trades of a blotter: the trade portal loads them after a sign-in, a refresh and a change to a trade. */
    public static final String BLOTTER_TRADES_PATH = "/blotter/trades";
    /** The start of every checker task action: approve or reject, one task or bulk. */
    public static final String CHECKER_TASKS_PATH = "/checker/tasks/";
    /** Triggers a lifecycle event (cancellation, allocation, novation, ...) on one or more trades. */
    public static final String TRIGGER_EVENT_PATH = "/trades/trigger-event";
    /**
     * The messages OREO sent Stella for a trade, {@code ?tradeId=<OREO's trade ID>}, each with Stella's
     * acknowledgements ({@code ack_history}), which name the trades Stella booked: {@link #stellaTrades}. The SIT seed
     * reads it ({@code SeedSteps}); the E2E cases do not.
     */
    public static final String STELLA_MESSAGES_PATH = "/stella/request-messages";
    /**
     * Stella's status of the messages OREO sent it under one tracking ID, {@code ?trackingId=<tracking ID>}: each
     * message's {@code status}, {@link #STELLA_ACK} once Stella accepted it ({@link #waitForStellaAck}). A new
     * booking's tracking ID is {@code BOOKING-} and its approved checker task ({@link #bookingTrackingId}); an
     * amendment's or a cancellation's starts {@code APPROVAL-} instead.
     */
    public static final String STELLA_STATUS_PATH = "/stella/request-messages/status";
    /** The status of a message Stella accepted ({@link #STELLA_STATUS_PATH}). */
    public static final String STELLA_ACK = "ACK";

    /**
     * A provisioned trade: its ID and the ID of its latest checker task, blank when it has none. After
     * {@link #submitTrade} or {@link #saveTrade} they are {@code data.trade.id} and {@code data.checkerContext.taskId}.
     */
    public record CreatedTrade(String tradeId, String taskId) {}

    /**
     * One result of a lifecycle event, in the response's order: the trade it ran on ({@code tradeId}), the checker
     * task it created ({@code checkerTaskId}, blank when it needs no approval) and the trades it created
     * ({@code childTradeIds}, empty when the response names none: they exist only once the event is approved).
     */
    public record EventResult(String tradeId, String checkerTaskId, List<String> childTradeIds) {}

    /**
     * A trade Stella booked for an OREO trade, as its acknowledgement names it: Stella's trade ID
     * ({@code trade_id}), the leg ({@code leg_classification}: {@code ReferenceLeg}, {@code BtbToRisk},
     * {@code RiskToBtb}) and the back-to-back package ({@code btb_package_id}); blank when the acknowledgement gives
     * none.
     */
    public record StellaTrade(String tradeId, String leg, String packageId) {}

    private TradeApiClient() {
        // Utility class
    }

    /** The trade, as the trade detail page loads it. */
    public static String tradePath(String tradeId) {
        return "/trades/" + tradeId;
    }

    public static String updatePath(String tradeId) {
        return tradePath(tradeId) + "/update";
    }

    /** {@link #updatePath} as the trade detail page books the change. */
    public static String submitUpdatePath(String tradeId) {
        return updatePath(tradeId) + "?tradeAction=SUBMIT";
    }

    /** {@link #updatePath} as the trade detail page saves the change as a draft. */
    public static String saveUpdatePath(String tradeId) {
        return updatePath(tradeId) + "?tradeAction=SAVE";
    }

    /** The risk metrics of the trade, which the trade detail page loads after the trade. */
    public static String riskMetricsPath(String tradeId) {
        return tradePath(tradeId) + "/risk-metrics";
    }

    public static String calculateRiskPath(String tradeId) {
        return tradePath(tradeId) + "/calculate-risk";
    }

    public static String calculatePartialRiskPath(String tradeId) {
        return tradePath(tradeId) + "/calculate-partial-novation-risk";
    }

    public static String calculateAllocationRiskPath(String tradeId) {
        return tradePath(tradeId) + "/calculate-allocation-risk";
    }

    public static String targetGainPath(String tradeId) {
        return tradePath(tradeId) + "/target-gain";
    }

    /**
     * The tracking ID ({@link #STELLA_STATUS_PATH}) of the new booking whose checker task {@code taskId} was approved:
     * {@code BOOKING-<taskId>}.
     */
    public static String bookingTrackingId(String taskId) {
        return "BOOKING-" + taskId;
    }

    /** {@link #STELLA_STATUS_PATH} of tracking ID {@code trackingId}. */
    public static String stellaStatusPath(String trackingId) {
        return STELLA_STATUS_PATH + "?trackingId=" + URLEncoder.encode(trackingId, StandardCharsets.UTF_8);
    }

    /** {@link #STELLA_MESSAGES_PATH} of OREO trade {@code tradeId}. */
    public static String stellaMessagesPath(String tradeId) {
        return STELLA_MESSAGES_PATH + "?tradeId=" + URLEncoder.encode(tradeId, StandardCharsets.UTF_8);
    }

    /**
     * Submits the setup body {@code testDataKey} of composition {@code composition} (its {@code byProduct} values
     * included) as a trade of product ID {@code productId}
     * ({@link com.example.module.oreo.testdata.ProductDatFiles#productId(String)}) with the dat file at classpath
     * {@code datPath}.
     */
    public static CreatedTrade submitTrade(RequestResponseHelper helper, TestUser user, String testDataKey,
                                           String composition, String productId, String datPath)
            throws URISyntaxException {
        return submittedTrade(createTrade(helper, SUBMIT_TRADE_PATH, user, testDataKey, composition, productId,
                datPath), testDataKey);
    }

    /**
     * Saves the setup body {@code testDataKey} of composition {@code composition} as a draft of product ID
     * {@code productId}.
     */
    public static CreatedTrade saveTrade(RequestResponseHelper helper, TestUser user, String testDataKey,
                                         String composition, String productId, String datPath)
            throws URISyntaxException {
        return createdTrade(createTrade(helper, SAVE_TRADE_PATH, user, testDataKey, composition, productId,
                datPath), testDataKey);
    }

    /** @throws AssertionError when the response names no trade */
    private static CreatedTrade createdTrade(JsonNode response, String testDataKey) {
        String tradeId = response.at("/data/trade/id").asText("");
        if (tradeId.isBlank()) {
            log.error("[TradeApiClient] createTrade failed: testDataKey='{}' created no trade, response: {}",
                    testDataKey, response);
            throw new AssertionError("[TradeApiClient] " + testDataKey + " created no trade: " + response);
        }
        String taskId = response.at("/data/checkerContext/taskId").asText("");
        // logged before any approval, so a trade whose approval fails can still be found
        log.info("[TradeApiClient] trade created: tradeId='{}', taskId='{}', body='{}'", tradeId, taskId, testDataKey);
        return new CreatedTrade(tradeId, taskId);
    }

    /**
     * {@link #createdTrade} of a submission, which must also have left the trade Pending Approval Draft with a checker
     * task: the trade creation succeeded before anything approves it.
     *
     * @throws AssertionError when the response names no trade, no task, or another status
     */
    private static CreatedTrade submittedTrade(JsonNode response, String testDataKey) {
        CreatedTrade trade = createdTrade(response, testDataKey);
        String status = response.at(TRADE_STATUS).asText("");
        if (trade.taskId().isBlank() || !PENDING_APPROVAL.equals(status)) {
            log.error("[TradeApiClient] submit of '{}' did not reach {}: status '{}', taskId '{}', response: {}",
                    testDataKey, PENDING_APPROVAL, status, trade.taskId(), response);
            throw new AssertionError("[TradeApiClient] " + testDataKey + " was submitted but is not " + PENDING_APPROVAL
                    + " with a checker task (status '" + status + "', taskId '" + trade.taskId() + "'): " + response);
        }
        return trade;
    }

    private static JsonNode createTrade(RequestResponseHelper helper, String path, TestUser user, String testDataKey,
                                        String composition, String productId, String datPath)
            throws URISyntaxException {
        return createTradeWithBody(helper, path, user, TestData.setup(testDataKey).forProduct(composition).request(),
                productId, datPath, testDataKey);
    }

    private static JsonNode createTradeWithBody(RequestResponseHelper helper, String path, TestUser user,
                                                String requestJson, String productId, String datPath,
                                                String testDataKey) throws URISyntaxException {
        // The body carries no product: the step resolves the product ID from the registry and the case
        String tradeJson = withProductId(requestJson, productId);
        URL resource = TradeApiClient.class.getClassLoader().getResource(datPath);
        if (resource == null) {
            throw new AssertionError("[TradeApiClient] dat file '" + datPath + "' not found on classpath.");
        }
        log.info("[TradeApiClient] createTrade: path='{}', user='{}', testDataKey='{}', datFile='{}'",
                path, user, testDataKey, datPath);
        try {
            return RestApiUtil.postMultipart(helper, path, user, "trade", tradeJson, "datFile",
                    Paths.get(resource.toURI()));
        } catch (AssertionError | RuntimeException e) {
            // a failed answer (non-2xx: its status and the server's response), no answer or one that is not JSON
            log.error("[TradeApiClient] createTrade failed: path='{}', user='{}', testDataKey='{}', datFile='{}'\n{}",
                    path, user, testDataKey, datPath, e.getMessage());
            throw e;
        }
    }

    /**
     * {@code requestJson} with {@code basic.productId} set to {@code productId} ({@code basic} is created when
     * absent): a trade request in the data never names its product, the step sets it. Numbers are kept exactly as
     * written.
     *
     * @throws AssertionError when the request or its {@code basic} is not a JSON object
     */
    public static String withProductId(String requestJson, String productId) {
        JsonNode root;
        try {
            root = Json.parse(requestJson);
        } catch (IllegalStateException e) {
            throw new AssertionError("[TradeApiClient] Failed to inject basic.productId: " + e.getMessage(), e);
        }
        if (!(root instanceof ObjectNode rootObject)) {
            throw new AssertionError("[TradeApiClient] request must be a JSON object.");
        }
        JsonNode basic = rootObject.get("basic");
        ObjectNode basicObject;
        if (basic == null || basic.isNull()) {
            basicObject = rootObject.putObject("basic");
        } else if (basic instanceof ObjectNode object) {
            basicObject = object;
        } else {
            throw new AssertionError("[TradeApiClient] request.basic must be a JSON object.");
        }
        basicObject.put("productId", productId);
        return Json.compact(rootObject);
    }

    public static JsonNode updateTrade(RequestResponseHelper helper, String tradeId, TestUser user, String testDataKey) {
        return updateTradeWithBody(helper, tradeId, user, TestData.setup(testDataKey).request(), testDataKey);
    }

    /**
     * Posts {@code requestJson} to the trade's update path as {@code user}, its {@code ${tradeId}} the trade's ID
     * ({@link TestData#withTradeId}); {@code what} names the body in the log.
     */
    public static JsonNode updateTradeWithBody(RequestResponseHelper helper, String tradeId, TestUser user,
                                               String requestJson, String what) {
        log.info("[TradeApiClient] updateTrade: tradeId='{}', user='{}', body='{}'", tradeId, user, what);
        return RestApiUtil.post(helper, updatePath(tradeId), user, TestData.withTradeId(requestJson, tradeId));
    }

    // ── Lifecycle events ─────────────────────────────────────────────────

    /**
     * Triggers the event of the setup body {@code testDataKey} on {@code tradeIds} as {@code user}.
     *
     * @throws AssertionError when the response has no result
     */
    public static List<EventResult> triggerEvent(RequestResponseHelper helper, List<String> tradeIds, TestUser user,
                                                 String testDataKey) throws JsonProcessingException {
        return triggerEventWithBody(helper, tradeIds, user, TestData.setup(testDataKey).request(), testDataKey);
    }

    /**
     * Triggers the event of {@code requestJson} on {@code tradeIds} as {@code user}: its {@code tradeIds} replaced;
     * {@code what} names the body in the log and the error.
     *
     * @throws AssertionError when the response has no result
     */
    public static List<EventResult> triggerEventWithBody(RequestResponseHelper helper, List<String> tradeIds,
                                                         TestUser user, String requestJson, String what)
            throws JsonProcessingException {
        ObjectNode body = (ObjectNode) OBJECT_MAPPER.readTree(requestJson);
        ArrayNode ids = OBJECT_MAPPER.createArrayNode();
        tradeIds.forEach(ids::add);
        body.set("tradeIds", ids);
        log.info("[TradeApiClient] triggerEvent: tradeIds='{}', user='{}', body='{}'", tradeIds, user, what);
        JsonNode response = RestApiUtil.post(helper, TRIGGER_EVENT_PATH, user, OBJECT_MAPPER.writeValueAsString(body));
        return eventResults(response, what + " on " + tradeIds);
    }

    /**
     * The results of a lifecycle event's response, in its order; {@code what} names the event in the error.
     *
     * @throws AssertionError when the response has no result
     */
    public static List<EventResult> eventResults(JsonNode response, String what) {
        JsonNode results = response.at("/data/results");
        if (!results.isArray() || results.isEmpty()) {
            throw new AssertionError("[TradeApiClient] " + what + " has no results: " + response);
        }
        List<EventResult> out = new ArrayList<>();
        for (JsonNode result : results) {
            List<String> children = new ArrayList<>();
            result.path("childTradeIds").forEach(child -> children.add(child.asText()));
            out.add(new EventResult(result.path("tradeId").asText(""), result.path("checkerTaskId").asText(""),
                    List.copyOf(children)));
        }
        return out;
    }

    // ── Provisioning: maker submits, checker decides ─────────────────────

    /**
     * The setup body {@code testDataKey} of composition {@code composition} and product ID {@code productId}
     * submitted by the maker: pending approval.
     */
    public static CreatedTrade provisionPendingTrade(RequestResponseHelper helper, String testDataKey,
                                                     String composition, String productId, String datPath)
            throws URISyntaxException {
        return submitTrade(helper, TestUser.MAKER, testDataKey, composition, productId, datPath);
    }

    /**
     * {@link #provisionPendingTrade} with the trade body {@code requestJson} instead of a setup body; {@code what}
     * names the body in the log and the error.
     */
    public static CreatedTrade provisionPendingTradeWithBody(RequestResponseHelper helper, String requestJson,
                                                             String productId, String datPath, String what)
            throws URISyntaxException {
        return submittedTrade(createTradeWithBody(helper, SUBMIT_TRADE_PATH, TestUser.MAKER, requestJson, productId,
                datPath, what), what);
    }

    /**
     * The setup body {@code testDataKey} of composition {@code composition} and product ID {@code productId} saved
     * by the maker: a draft.
     */
    public static CreatedTrade provisionDraftTrade(RequestResponseHelper helper, String testDataKey,
                                                   String composition, String productId, String datPath)
            throws URISyntaxException {
        return saveTrade(helper, TestUser.MAKER, testDataKey, composition, productId, datPath);
    }

    /** {@link #provisionPendingTrade} approved by the checker: a live trade; its task is the approved one. */
    public static CreatedTrade provisionLiveTrade(RequestResponseHelper helper, String testDataKey,
                                                  String composition, String productId, String datPath)
            throws URISyntaxException {
        CreatedTrade trade = provisionPendingTrade(helper, testDataKey, composition, productId, datPath);
        approveUntilStatus(helper, trade, LIVE, testDataKey);
        log.info("[TradeApiClient] live trade provisioned: tradeId='{}'", trade.tradeId());
        return trade;
    }

    /**
     * {@link #provisionLiveTrade} with the trade body {@code requestJson} instead of a setup body; {@code what} names
     * the body in the log and the error. {@code submitted} gets the trade as soon as it is submitted, before its
     * approval: a caller keeps its ID even when the approval fails.
     */
    public static CreatedTrade provisionLiveTradeWithBody(RequestResponseHelper helper, String requestJson,
                                                          String productId, String datPath, String what,
                                                          Consumer<CreatedTrade> submitted)
            throws URISyntaxException {
        return approveSubmissionUntilLive(helper, createTradeWithBody(helper, SUBMIT_TRADE_PATH,
                TestUser.MAKER, requestJson, productId, datPath, what), what, submitted);
    }

    /**
     * The trade a submission created, {@code response} its answer (the API's, or the booking page's Book), approved
     * by the checker until it is live. {@code submitted} gets the trade before its approval, as in
     * {@link #provisionLiveTradeWithBody}; {@code what} names the trade in the log and the error.
     *
     * @throws AssertionError when the answer names no trade, no task or another status than Pending Approval Draft,
     *                        or the trade is not live in time
     */
    public static CreatedTrade approveSubmissionUntilLive(RequestResponseHelper helper, JsonNode response, String what,
                                                          Consumer<CreatedTrade> submitted) {
        CreatedTrade trade = submittedTrade(response, what);
        submitted.accept(trade);
        approveUntilStatus(helper, trade, LIVE, what);
        log.info("[TradeApiClient] live trade provisioned: tradeId='{}'", trade.tradeId());
        return trade;
    }

    /**
     * The checker approves the task of {@code trade}, then the maker reads the trade until its
     * {@code data.trade.basic.physicalStatus} is {@code status}: an approval is processed asynchronously, so its 2xx
     * answer comes before the trade changes (a submit and a rejection are synchronous); while it is processed, the
     * trade may not be found (404), which counts as not yet. A workaround while the suite books its own trades (no pool
     * of booked ones): each read follows the answer to the last, with no pause between them (no {@code Thread.sleep}),
     * for {@link #APPROVAL_TIMEOUT_SECONDS} at most ({@link #waitForStatus}). The approval's answer goes to the log.
     * {@code what} names the body in the log and the error.
     *
     * @throws AssertionError when the trade does not read {@code status} in time; it names the statuses the reads saw,
     *                        in order
     */
    public static void approveUntilStatus(RequestResponseHelper helper, CreatedTrade trade, String status,
                                          String what) {
        JsonNode approval = approveTask(helper, trade.taskId(), TestUser.CHECKER);
        log.info("[TradeApiClient] {}: task '{}' of trade '{}' approved; the approval answered: {}", what,
                trade.taskId(), trade.tradeId(), approval);
        waitForStatus(helper, trade.tradeId(), status, what);
    }

    /**
     * Right after an approval: the maker reads trade {@code tradeId} until its {@code data.trade.basic.physicalStatus}
     * is {@code status}, a 404 counting as not yet (the trade is found once the downstream booking is back), for
     * {@link #APPROVAL_TIMEOUT_SECONDS} at most, each read following the answer to the last (no {@code Thread.sleep}).
     * Every read goes to the log with the time since the call. The last read stays {@code helper}'s response: a case
     * compares it with its recording. {@code what} names the trade in the log and the error.
     *
     * @throws AssertionError when the trade does not read {@code status} in time; it names the statuses the reads saw,
     *                        in order
     */
    public static void waitForStatus(RequestResponseHelper helper, String tradeId, String status, String what) {
        long start = System.nanoTime();
        log.info("[TradeApiClient] {}: waiting up to {} s for trade '{}' to be {}", what, APPROVAL_TIMEOUT_SECONDS,
                tradeId, status);
        long deadline = start + TimeUnit.SECONDS.toNanos(APPROVAL_TIMEOUT_SECONDS);
        List<String> seen = new ArrayList<>();
        for (int reads = 1; ; reads++) {
            JsonNode answer = RestApiUtil.getUnlessNotFound(helper, tradePath(tradeId), TestUser.MAKER);
            String read = answer == null ? NOT_FOUND : answer.at(TRADE_STATUS).asText("");
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            log.info("[TradeApiClient] {}: trade '{}' read {} at +{} ms: status '{}', waiting for '{}'",
                    what, tradeId, reads, elapsed, read, status);
            if (status.equals(read)) {
                log.info("[TradeApiClient] {}: trade '{}' is {} {} ms after its approval, after {} read(s);"
                        + " statuses before: {}", what, tradeId, status, elapsed, reads, seen);
                return;
            }
            if (seen.isEmpty() || !seen.get(seen.size() - 1).equals(read)) {
                seen.add(read);
            }
            if (System.nanoTime() - deadline >= 0) {
                throw new AssertionError("[TradeApiClient] " + what + ": trade " + tradeId + " is not " + status
                        + " " + elapsed + " ms after its approval (" + reads + " reads), its statuses: " + seen);
            }
        }
    }

    /**
     * The event of the setup body {@code testDataKey} triggered by the maker on trade {@code tradeId}, pending the
     * checker: the trade with the event's checker task.
     *
     * @throws AssertionError when the event created no checker task
     */
    public static CreatedTrade provisionPendingEvent(RequestResponseHelper helper, String tradeId, String testDataKey)
            throws JsonProcessingException {
        String taskId = triggerEvent(helper, List.of(tradeId), TestUser.MAKER,
                testDataKey).get(0).checkerTaskId();
        if (taskId.isBlank()) {
            throw new AssertionError("[TradeApiClient] setup " + testDataKey + " on " + tradeId
                    + " created no checker task");
        }
        return new CreatedTrade(tradeId, taskId);
    }

    /**
     * The amendment of the setup body {@code testDataKey} submitted by the maker on trade {@code tradeId}, pending the
     * checker: the trade with the amendment's checker task, read from the response's {@code msg}.
     *
     * @throws AssertionError when the message names no task
     */
    public static CreatedTrade provisionPendingAmendment(RequestResponseHelper helper, String tradeId,
                                                         String testDataKey) {
        return provisionPendingAmendmentWithBody(helper, tradeId, TestData.setup(testDataKey).request(),
                "setup " + testDataKey);
    }

    /**
     * The amendment {@code requestJson} submitted by the maker on trade {@code tradeId}, pending the checker: the
     * trade with the amendment's checker task, read from the response's {@code msg}; {@code what} names the body.
     *
     * @throws AssertionError when the message names no task
     */
    public static CreatedTrade provisionPendingAmendmentWithBody(RequestResponseHelper helper, String tradeId,
                                                                 String requestJson, String what) {
        JsonNode response = updateTradeWithBody(helper, tradeId, TestUser.MAKER, requestJson, what);
        String msg = response.path("msg").asText(response.at("/data/msg").asText(""));
        Matcher taskId = TASK_ID_IN_MSG.matcher(msg);
        if (!taskId.find()) {
            throw new AssertionError("[TradeApiClient] " + what + " on " + tradeId
                    + " names no checker task in msg: " + response);
        }
        return new CreatedTrade(tradeId, taskId.group(1).replaceAll("\\.$", ""));
    }

    // ── Stella: the trades it booked for an OREO trade (the seed's) ──────

    /**
     * The trades Stella booked for OREO trade {@code tradeId}, read once as {@code user}
     * ({@link #stellaTrades(JsonNode)}): none while Stella has not acknowledged it. Only the SIT seed reads them
     * ({@code SeedSteps}), once Stella accepted the trade's booking ({@link #waitForStellaAck}). They go to the log,
     * not the answer (it holds the whole message sent).
     *
     * @throws AssertionError when the read fails ({@link RestApiUtil#get})
     */
    public static List<StellaTrade> stellaTrades(RequestResponseHelper helper, String tradeId,
                                                 TestUser user) {
        List<StellaTrade> trades = stellaTrades(RestApiUtil.get(helper, stellaMessagesPath(tradeId), user));
        log.info("[TradeApiClient] trade '{}' in Stella: {}", tradeId,
                trades.isEmpty() ? "not acknowledged yet" : trades);
        return trades;
    }

    /**
     * Reads Stella's status of the messages tracked as {@code trackingId} ({@link #STELLA_STATUS_PATH}) as {@code user}
     * until there is one and every one is {@link #STELLA_ACK}, for {@link #STELLA_TIMEOUT_SECONDS} at most, each read
     * following the answer to the last (no {@code Thread.sleep}), as {@link #waitForStatus}: Stella accepts a booking
     * some time after the trade is live. A read that fails counts as not yet. Only the SIT seed waits, before it reads
     * the trades Stella booked ({@link #stellaTrades}). {@code what} names the booking in the log and the error.
     *
     * @throws AssertionError when the messages are not all {@link #STELLA_ACK} in time; it names the statuses the
     *                        reads saw, in order, and the last read's failure
     */
    public static void waitForStellaAck(RequestResponseHelper helper, String trackingId, TestUser user, String what) {
        long start = System.nanoTime();
        log.info("[TradeApiClient] {}: waiting up to {} s for Stella to {} '{}'", what, STELLA_TIMEOUT_SECONDS,
                STELLA_ACK, trackingId);
        long deadline = start + TimeUnit.SECONDS.toNanos(STELLA_TIMEOUT_SECONDS);
        List<String> seen = new ArrayList<>();
        String failure = null;
        for (int reads = 1; ; reads++) {
            List<String> statuses = null;
            try {
                statuses = stellaStatuses(RestApiUtil.get(helper, stellaStatusPath(trackingId), user));
                failure = null;
            } catch (RuntimeException | AssertionError e) {
                failure = String.valueOf(e.getMessage());
            }
            String read = statuses == null ? "read failed" : statuses.isEmpty() ? "no message" : statuses.toString();
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            log.info("[TradeApiClient] {}: Stella status of '{}' read {} at +{} ms: {}", what, trackingId, reads,
                    elapsed, read);
            if (statuses != null && !statuses.isEmpty() && statuses.stream().allMatch(STELLA_ACK::equals)) {
                log.info("[TradeApiClient] {}: Stella {} '{}' {} ms after the trade went live, after {} read(s);"
                        + " statuses before: {}", what, STELLA_ACK, trackingId, elapsed, reads, seen);
                return;
            }
            if (seen.isEmpty() || !seen.get(seen.size() - 1).equals(read)) {
                seen.add(read);
            }
            if (System.nanoTime() - deadline >= 0) {
                throw new AssertionError("[TradeApiClient] " + what + ": Stella did not " + STELLA_ACK + " "
                        + trackingId + " " + elapsed + " ms after the trade went live (" + reads + " reads), its"
                        + " statuses: " + seen + (failure == null ? "" : "; the last read failed: " + failure));
            }
        }
    }

    /** The {@code status} of each message of a {@link #STELLA_STATUS_PATH} answer, in its order. */
    static List<String> stellaStatuses(JsonNode response) {
        List<String> out = new ArrayList<>();
        response.path("data").forEach(message -> out.add(message.path("status").asText("")));
        return out;
    }

    /**
     * The trades the acknowledgements of a {@link #STELLA_MESSAGES_PATH} answer name, in its order, each once (by
     * Stella's trade ID): every {@code data[].ack_history[].payload.identifiers[]} with a {@code trade_id}, but one
     * whose {@code success} is {@code false}, which goes to the log.
     */
    public static List<StellaTrade> stellaTrades(JsonNode response) {
        List<StellaTrade> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (JsonNode message : response.path("data")) {
            for (JsonNode ack : message.path("ack_history")) {
                for (JsonNode id : ack.path("payload").path("identifiers")) {
                    String stellaId = id.path("trade_id").asText("");
                    if (stellaId.isBlank()) continue;
                    if (!id.path("success").asBoolean(true)) {
                        log.warn("[TradeApiClient] Stella did not book {} ({}): {}", stellaId,
                                id.path("leg_classification").asText(""), id);
                    } else if (seen.add(stellaId)) {
                        out.add(new StellaTrade(stellaId, id.path("leg_classification").asText(""),
                                id.path("btb_package_id").asText("")));
                    }
                }
            }
        }
        return out;
    }

    public static JsonNode approveTask(RequestResponseHelper helper, String taskId, TestUser user) {
        log.info("[TradeApiClient] approveTask: taskId='{}', user='{}'", taskId, user);
        return RestApiUtil.post(helper, CHECKER_TASKS_PATH + taskId + "/approve", user);
    }

    public static JsonNode rejectTask(RequestResponseHelper helper, String taskId, TestUser user) {
        log.info("[TradeApiClient] rejectTask: taskId='{}', user='{}'", taskId, user);
        return RestApiUtil.post(helper, CHECKER_TASKS_PATH + taskId + "/reject", user);
    }
}
