package com.example.module.oreo.glue.api;

import com.example.module.oreo.testdata.CaseId;
import com.example.module.oreo.testdata.ExpectedResponses;
import com.example.module.oreo.testdata.Json;
import com.example.module.oreo.testdata.ResponseMasker;
import com.example.module.oreo.testdata.TestData;
import com.example.module.oreo.utils.TradeApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.Then;
import io.restassured.path.json.JsonPath;
import net.javacrumbs.jsonunit.JsonAssert;
import org.hamcrest.Matchers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Framework-level API response assertions.
 */
public class ApiResponseAssertionSteps {

    private static final Logger log = LoggerFactory.getLogger(ApiResponseAssertionSteps.class);

    private RestServiceResolver.Context ctx;
    private Scenario scenario;

    @Before
    public void beforeScenario(Scenario scenario) {
        this.ctx = RestServiceResolver.from(scenario);
        this.scenario = scenario;
    }

    @Then("^response body contains a key '([^']*)' as '([^']*)'$")
    public void responseBodyContainsKeyAs(String jsonPath, String expectedLiteral) {
        assertResponseFieldEquals(jsonPath, expectedLiteral);
    }

    @Then("^response body contains a key '([^']*)' with stored variable '([^']*)'$")
    public void responseBodyContainsKeyWithStoredVariable(String jsonPath, String varName) {
        String expected = ctx.get(varName);
        assertResponseFieldEquals(jsonPath, expected);
    }

    @Then("^response body contains an element in '([^']*)' with key '([^']*)' with stored variable '([^']*)'$")
    public void responseBodyContainsElementInArrayWithKeyFromStoredVariable(String arrayPath, String key, String varName) {
        String expected = ctx.get(varName);
        assertResponseArrayContainsElementWithKey(arrayPath, key, expected);
    }

    /** Strict comparison with the {@code response} of setup file {@code data/setup/<key>.json}; never records. */
    @Then("^response matches expected from test data '([^']*)'$")
    public void responseMatchesExpectedFromTestData(String key) {
        assertResponseMatches(TestData.setup(key).response(), "setup data '" + key + "'");
    }

    /**
     * Strict comparison with the recorded response of the case, {@code data/api/expected/<event>/<caseId>.json}
     * (a patch file is applied to its base first). A missing file is recorded (the actual response with the case's
     * {@code dynamicFields} masked, in full) and the scenario fails once, so the recording is reviewed; with
     * {@code OREO_EXPECTED=update} (or {@code -Doreo.expected=update}) the file is rewritten without being read and
     * the step passes. A {@code ${var:<name>}} value of the file is the scenario variable of that name, a
     * {@code ${request:<path>}} value the run's request at that path ({@link #variable}). Fails in a
     * case tagged {@link ExpectedResponses#NONE_TAG}, which has no expected file by design.
     */
    @Then("^response matches current scenario$")
    public void responseMatchesCurrentScenario() {
        String tcKey = ctx.find("_tc.key");
        if (tcKey == null) {
            throw new AssertionError("[ApiResponseAssertionSteps] No [TC-...] case ID in the scenario name");
        }
        if (scenario.getSourceTagNames().contains(ExpectedResponses.NONE_TAG)) {
            throw new AssertionError("[ApiResponseAssertionSteps] " + tcKey + " is tagged "
                    + ExpectedResponses.NONE_TAG + " but compares its response with a recording: take the tag off,"
                    + " or use a step that does not end in 'response matches current scenario'");
        }
        CaseId id = CaseId.parse(tcKey);
        ExpectedResponses expectedResponses = ExpectedResponses.standard();
        Path file = expectedResponses.fileFor(id);
        String actual = ctx.helper().response().extract().asString();
        ctx.write("[response:actual] " + tcKey + "\n" + actual);
        log.info("[ApiResponseAssertionSteps] actual response of {}: {}", tcKey, actual);
        boolean update = ExpectedResponses.updateMode();
        Optional<ExpectedResponses.Resolved> recorded = update ? Optional.empty() : expectedResponses.resolve(id);

        if (update || recorded.isEmpty()) {
            String masked = ResponseMasker.mask(actual, TestData.forCase(tcKey).dynamicFields(), this::variable,
                    tcKey);
            expectedResponses.write(id, masked);
            if (recorded.isEmpty() && !update) {
                ctx.write("[expected:recorded] " + file + "\n" + masked);
                throw new AssertionError("Expected response recorded to " + file
                        + ": review it against the requirement, commit it, run again.");
            }
            ctx.write("[expected:updated] " + file + "\n" + masked);
            log.info("[ApiResponseAssertionSteps] expected response of {} updated: {}", tcKey, file);
            return;
        }

        ExpectedResponses.Resolved expected = recorded.get();
        log.info("[ApiResponseAssertionSteps] comparing the response of {} with {}", tcKey, expected.describe());
        // the arrays a sort: rule orders, in the order the recording has them
        String compared = ResponseMasker.order(actual, TestData.forCase(tcKey).dynamicFields(), tcKey);
        try {
            JsonAssert.assertJsonEquals(ResponseMasker.fillVariables(expected.json(), compared, this::variable, tcKey),
                    compared);
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + "\nExpected file: " + expected.describe()
                    + "\nIf the change is intended, run again with OREO_EXPECTED=update, compact with"
                    + " TestDataTool compact " + id.eventFile()
                    + " (.claude/skills/maintaining-e2e-test-data), and review the diff.", e);
        }
    }

    // ── Approval outcome ─────────────────────────────────────────────────

    /**
     * Right after an approval: the maker reads the trade stored as {@code tradeKey} until its status is
     * {@code status} ({@link TradeApiClient#waitForStatus}: the trade is found once the downstream booking is back).
     * The last read stays the response, for the comparison with the case's recording that follows.
     */
    @Then("^maker reads the trade for stored variable '([^']*)' until it is '([^']*)'$")
    public void makerReadsTheTradeUntilItIs(String tradeKey, String status) {
        String tradeId = ctx.get(tradeKey);
        TradeApiClient.waitForStatus(ctx.helper(), tradeId, status, "the approved trade");
        ctx.write("[approval] trade " + tradeId + " is " + status);
    }

    // ── Lifecycle event outcome ──────────────────────────────────────────

    /**
     * The maker's event {@code event} waits for the checker: the response of {@code POST /trades/trigger-event} is
     * 200, its {@code status} SUCCESS, and its first result names a checker task, stored as {@code createdTaskId} for
     * the checker's decision.
     */
    @Then("^the '([^']*)' event is submitted for checker approval$")
    public void eventIsSubmittedForCheckerApproval(String event) {
        JsonNode response = Json.parse(ctx.helper().response().statusCode(200).extract().asString());
        if (!"SUCCESS".equals(response.path("status").asText())) {
            throw new AssertionError("[ApiResponseAssertionSteps] the " + event + " event is not SUCCESS: " + response);
        }
        TradeApiClient.EventResult result = TradeApiClient.eventResults(response, "the " + event + " event").get(0);
        if (result.checkerTaskId().isBlank()) {
            throw new AssertionError("[ApiResponseAssertionSteps] the " + event + " event has no checker task: "
                    + response);
        }
        ctx.set("createdTaskId", result.checkerTaskId());
        ctx.write("[event] createdTaskId = " + result.checkerTaskId());
    }

    /**
     * Right after the checker approved an event that creates trades (allocation, novation): they are created by the
     * approval, whose response names them as {@code data.results[0].childTradeIds}. Stores them as
     * {@code childTradeId1..n}, with their number as {@code childTradeCount}, for the steps that read them.
     */
    @Then("^the new trades of the event are created$")
    public void newTradesOfTheEventAreCreated() {
        JsonNode response = Json.parse(ctx.helper().response().statusCode(200).extract().asString());
        List<String> children = TradeApiClient.eventResults(response, "the event's approval").get(0).childTradeIds();
        if (children.isEmpty()) {
            throw new AssertionError("[ApiResponseAssertionSteps] the event's approval created no trade: " + response);
        }
        ctx.set("childTradeCount", String.valueOf(children.size()));
        for (int i = 0; i < children.size(); i++) {
            ctx.set("childTradeId" + (i + 1), children.get(i));
        }
        ctx.write("[event] childTradeIds = " + children);
    }

    /**
     * Reads every trade the event created ({@code childTradeId1..n}) as the maker until it is Live, as it is once the
     * event is approved and booked downstream, and compares the values at {@code responsePath} with the JSON array of
     * the case request's {@code data} entry {@code dataKey}, in any order (the response does not say which created
     * trade is which entry); numbers compare by value.
     */
    @Then("^the new trades of the event have '([^']*)' as in the request's '([^']*)'$")
    public void newTradesOfTheEventHaveValuesFromRequest(String responsePath, String dataKey) {
        List<String> expected = sortedValues(requestDataArray(dataKey));
        int count = Integer.parseInt(ctx.get("childTradeCount"));
        List<JsonNode> actualNodes = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            String tradeId = ctx.get("childTradeId" + i);
            TradeApiClient.waitForStatus(ctx.helper(), tradeId, TradeApiClient.LIVE, "the event's new trade " + i);
            JsonNode trade = Json.parse(ctx.helper().response().extract().asString());
            JsonNode value = trade.at("/" + responsePath.replace('.', '/'));
            if (value.isMissingNode()) {
                throw new AssertionError("[ApiResponseAssertionSteps] new trade " + tradeId + " has no "
                        + responsePath + ": " + trade);
            }
            actualNodes.add(value);
        }
        List<String> actual = sortedValues(actualNodes);
        if (!expected.equals(actual)) {
            throw new AssertionError("[ApiResponseAssertionSteps] the new trades' " + responsePath + " are " + actual
                    + ", the request's " + dataKey + " are " + expected);
        }
        ctx.write("[event] new trades' " + responsePath + " = " + actual + " as in the request's " + dataKey);
    }

    /** The values of the sent request's {@code data} entry {@code key}: its {@code value} is a JSON array as text. */
    private List<JsonNode> requestDataArray(String key) {
        // what was sent (shares of the notional resolved to amounts), else the case data
        String sent = ctx.find("_tc.sentRequest");
        JsonNode request = Json.parse(sent != null ? sent : TestData.forCase(ctx.find("_tc.key")).request());
        for (JsonNode entry : request.path("data")) {
            if (key.equals(entry.path("key").asText())) {
                JsonNode values = Json.parse(entry.path("value").asText());
                List<JsonNode> out = new ArrayList<>();
                values.forEach(out::add);
                return out;
            }
        }
        throw new AssertionError("[ApiResponseAssertionSteps] the case request has no data entry '" + key + "': "
                + request);
    }

    /** Each value as text, a number in its plain form without trailing zeros (35000 = 35000.0), sorted. */
    private static List<String> sortedValues(List<JsonNode> values) {
        List<String> out = new ArrayList<>();
        for (JsonNode value : values) {
            String text = value.asText();
            try {
                out.add(new BigDecimal(text).stripTrailingZeros().toPlainString());
            } catch (NumberFormatException e) {
                out.add(text);
            }
        }
        out.sort(null);
        return out;
    }

    private void assertResponseMatches(String expected, String sourceLabel) {
        String actual = ctx.helper().response().extract().asString();
        log.info("[ApiResponseAssertionSteps] comparing response snapshot for {}", sourceLabel);
        JsonAssert.assertJsonEquals(ResponseMasker.fillVariables(expected, actual, this::variable, sourceLabel),
                actual);
    }

    /**
     * The scenario variable {@code name} as text, {@code null} when the scenario has not stored it; for
     * {@code request:<path>}, the value at that path of the request the run sent (amounts and dates as sent), else of
     * the case's request, {@code null} when it has none.
     */
    private String variable(String name) {
        if (name.startsWith(ResponseMasker.REQUEST_PREFIX)) {
            String tcKey = ctx.find("_tc.key");
            String sent = ctx.find("_tc.sentRequest");
            String request = sent != null ? sent : tcKey == null ? null : TestData.forCase(tcKey).request();
            return request == null ? null
                    : ResponseMasker.requestValue(request, name.substring(ResponseMasker.REQUEST_PREFIX.length()), tcKey);
        }
        Object value = ctx.find(name);
        return value == null ? null : String.valueOf(value);
    }

    private void assertResponseFieldEquals(String jsonPath, String expected) {
        ctx.helper().response().body(jsonPath, Matchers.hasToString(expected));
        log.info("[ApiResponseAssertionSteps] asserted '{}' = '{}'", jsonPath, expected);
    }

    private void assertResponseArrayContainsElementWithKey(String arrayPath, String key, String expected) {
        String actualBody = ctx.helper().response().extract().asString();
        Object extracted = JsonPath.from(actualBody).get(arrayPath);

        if (!(extracted instanceof List<?> elements)) {
            throw new AssertionError(
                    "Expected JSONPath '" + arrayPath + "' to resolve to a list, but got: "
                            + (extracted == null ? "null" : extracted.getClass().getSimpleName())
            );
        }

        boolean matchFound = elements.stream()
                .filter(Map.class::isInstance)
                .map(Map.class::cast)
                .map(element -> element.get(key))
                .anyMatch(value -> value != null && expected.equals(String.valueOf(value)));

        if (!matchFound) {
            throw new AssertionError(
                    "Expected array '" + arrayPath + "' to contain an element with key '" + key
                            + "' = '" + expected + "', but none was found. Response body: " + actualBody
            );
        }

        log.info("[ApiResponseAssertionSteps] asserted array '{}' contains key '{}' = '{}'", arrayPath, key, expected);
    }
}
