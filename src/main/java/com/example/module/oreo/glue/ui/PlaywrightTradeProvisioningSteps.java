package com.example.module.oreo.glue.ui;

import com.example.genie.module.rest.service.RequestResponseHelper;
import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import com.example.module.oreo.testdata.ProductDatFiles;
import com.example.module.oreo.testdata.TestData;
import com.example.module.oreo.utils.RestApiUtil;
import com.example.module.oreo.utils.TradeApiClient;
import com.example.module.oreo.utils.TradeApiClient.CreatedTrade;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.Given;

/**
 * The trade preconditions of UI scenarios, provisioned through the API ({@link TradeApiClient}'s
 * {@code provision...} methods, which the API steps share) and stored for the UI steps, with the requests that made
 * them: the trade's as {@code tradeRequest}, that of the amendment or withdrawal on it as {@code eventRequest}, their
 * values by path ({@code tradeRequest.basic.entity_CounterpartyLongName}). They neither log in nor navigate.
 */
public class PlaywrightTradeProvisioningSteps {

    private RequestResponseHelper helper;
    private PlaywrightServiceResolver.Context ctx;

    @Before({"@playwright"})
    public void beforeScenario(Scenario scenario) {
        this.ctx = PlaywrightServiceResolver.from(scenario);
        this.helper = RestApiUtil.helperFromScenario(scenario);
    }

    /** Saved by the maker, not submitted: a draft with no checker task. */
    @Given("^a saved Draft '([^']*)' trade exists in the blotter$")
    public void provisionDraftTrade(String product) throws Exception {
        ProductDatFiles p = composition(product);
        store("createdTradeId", "createdTaskId", TradeApiClient.provisionDraftTrade(helper,
                tradeRequest(p, newTrade(p)), datPath(p), "trade-create"));
    }

    /** Submitted by the maker: a trade pending the checker's approval. */
    @Given("^a Draft Pending Approval '([^']*)' trade exists in the blotter$")
    public void provisionPendingTrade(String product) throws Exception {
        ProductDatFiles p = composition(product);
        provisionPending(p, newTrade(p), "trade-create");
    }

    @Given("^a Draft Pending Approval '([^']*)' StepIn Full trade exists in the blotter$")
    public void provisionPendingStepInFullTrade(String product) throws Exception {
        ProductDatFiles p = composition(product);
        provisionPending(p, setupTrade(p, "trade-create-stepin-full"), "trade-create-stepin-full");
    }

    @Given("^a Draft Pending Approval '([^']*)' StepIn Partial trade exists in the blotter$")
    public void provisionPendingStepInPartialTrade(String product) throws Exception {
        ProductDatFiles p = composition(product);
        provisionPending(p, setupTrade(p, "trade-create-stepin-partial"), "trade-create-stepin-partial");
    }

    /** Submitted by the maker, approved by the checker. */
    @Given("^a Live '([^']*)' trade exists in the blotter$")
    public void provisionLiveTrade(String product) throws Exception {
        provisionLive(product, "createdTradeId", "createdTaskId");
    }

    /** A live trade whose withdrawal the maker submitted: pending the checker's approval. */
    @Given("^a '([^']*)' trade in Pending Approval status with a Withdrawal task exists in the blotter$")
    public void provisionPendingWithdrawal(String product) throws Exception {
        provisionPendingWithdrawal(product, "createdTradeId", "createdTaskId", caseWithdrawal());
    }

    /** Two of them, stored as createdTradeId1 / createdTaskId1 and createdTradeId2 / createdTaskId2. */
    @Given("^multiple '([^']*)' trades in Pending Approval status with Withdrawal tasks exist in the blotter$")
    public void provisionMultiplePendingWithdrawal(String product) throws Exception {
        provisionPendingWithdrawal(product, "createdTradeId1", "createdTaskId1", caseWithdrawal());
        provisionPendingWithdrawal(product, "createdTradeId2", "createdTaskId2", caseWithdrawal());
    }

    /**
     * A live trade whose amendment the maker submitted (setup trade-amendment): pending the checker's approval.
     * "an Amendment task" or "a Amendment task".
     */
    @Given("^a '([^']*)' trade in Pending Approval status with an? Amendment task exists in the blotter$")
    public void provisionPendingAmendment(String product) throws Exception {
        CreatedTrade live = provisionLive(product, "createdTradeId", "createdTaskId");
        store("createdTradeId", "createdTaskId", TradeApiClient.provisionPendingAmendment(helper, live.tradeId(),
                eventRequest(ctx.caseEventOr(setupEvent("trade-amendment"))), "trade-amendment"));
    }

    /** A live trade whose withdrawal the checker approved. */
    @Given("^a Dead '([^']*)' trade exists in the blotter$")
    public void provisionDeadTrade(String product) throws Exception {
        CreatedTrade trade = provisionPendingWithdrawal(product, "createdTradeId", "createdTaskId",
                setupEvent("trade-withdrawal"));
        TradeApiClient.approveUntilStatus(helper, trade, TradeApiClient.DEAD, "trade-withdrawal");
    }

    /**
     * A trade the checker rejected: the new trade itself (Creation), which is Rejected then, or the amendment or
     * withdrawal the maker submitted on it once live, which leaves it Live.
     */
    @Given("^a '([^']*)' trade with a rejected (Creation|Amendment|Withdrawal) exists in the blotter$")
    public void provisionRejectedTrade(String product, String rejected) throws Exception {
        switch (rejected) {
            case "Creation" -> provisionPendingTrade(product);
            case "Amendment" -> provisionPendingAmendment(product);
            default -> provisionPendingWithdrawal(product);
        }
        TradeApiClient.rejectTask(helper, ctx.get("createdTaskId"), TestUser.CHECKER);
    }

    private void provisionPending(ProductDatFiles p, String trade, String what) throws Exception {
        store("createdTradeId", "createdTaskId",
                TradeApiClient.provisionPendingTrade(helper, tradeRequest(p, trade), datPath(p), what));
    }

    private CreatedTrade provisionLive(String product, String tradeKey, String taskKey) throws Exception {
        ProductDatFiles p = composition(product);
        return TradeApiClient.provisionLiveTrade(helper, tradeRequest(p, setupTrade(p, "trade-create")), datPath(p),
                "trade-create", trade -> store(tradeKey, taskKey, trade));
    }

    private CreatedTrade provisionPendingWithdrawal(String product, String tradeKey, String taskKey, String event)
            throws Exception {
        CreatedTrade live = provisionLive(product, tradeKey, taskKey);
        return store(tradeKey, taskKey, TradeApiClient.provisionPendingEvent(helper, live.tradeId(),
                eventRequest(event), "trade-withdrawal"));
    }

    private String caseWithdrawal() {
        return ctx.caseEventOr(setupEvent("trade-withdrawal"));
    }

    private static String setupEvent(String setupName) {
        return TestData.setup(setupName).request();
    }

    /** {@code event} as submitted; stored as {@code eventRequest} for the steps that follow. */
    private String eventRequest(String event) {
        ctx.setRequest("eventRequest", event);
        return event;
    }

    /** A draft or pending trade: the case's own when its data gives one (ui/trade_creation.json), else the setup's. */
    private String newTrade(ProductDatFiles p) {
        return ctx.find("_tc.request.basic") != null ? ctx.get("_tc.request") : setupTrade(p, "trade-create");
    }

    private static String setupTrade(ProductDatFiles p, String setupName) {
        return TestData.setup(setupName).forProduct(p.name()).request();
    }

    /** {@code trade} as sent, its product ID set; stored as {@code tradeRequest} for the steps that follow. */
    private String tradeRequest(ProductDatFiles p, String trade) {
        String request = TradeApiClient.withProductId(trade, productId(p));
        ctx.setRequest("tradeRequest", request);
        return request;
    }

    private CreatedTrade store(String tradeKey, String taskKey, CreatedTrade trade) {
        ctx.set(tradeKey, trade.tradeId());
        ctx.set(taskKey, trade.taskId());
        ctx.write(String.format("[provisioned] %s = %s, %s = %s", tradeKey, trade.tradeId(), taskKey, trade.taskId()));
        return trade;
    }

    /** The registered composition, written to the report with the product ID the case sends. */
    private ProductDatFiles composition(String product) {
        ProductDatFiles composition = ProductDatFiles.of(product);
        ctx.write("[" + composition.describe(ctx.find("_tc.productId")) + "]");
        return composition;
    }

    /** The case's product ID (productId of its test data), else the composition's default one. */
    private String productId(ProductDatFiles composition) {
        return composition.productId(ctx.find("_tc.productId"));
    }

    /** The case's dat file (datFile of its test data), else the composition's default one. */
    private String datPath(ProductDatFiles composition) {
        return composition.path(ctx.find("_tc.datFile"));
    }
}
