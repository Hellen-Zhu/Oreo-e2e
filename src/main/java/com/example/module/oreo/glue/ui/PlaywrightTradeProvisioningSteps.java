package com.example.module.oreo.glue.ui;

import com.example.genie.module.rest.service.RequestResponseHelper;
import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import com.example.module.oreo.testdata.Json;
import com.example.module.oreo.testdata.JsonLayers;
import com.example.module.oreo.testdata.ProductDatFiles;
import com.example.module.oreo.testdata.TestData;
import com.example.module.oreo.utils.RestApiUtil;
import com.example.module.oreo.utils.TradeApiClient;
import com.example.module.oreo.utils.TradeApiClient.CreatedTrade;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
        storeTradeRequest(p, TestData.setup("trade-create").forProduct(p.name()).request());
        store("createdTradeId", "createdTaskId",
                TradeApiClient.provisionDraftTrade(helper, "trade-create", p.name(), productId(p), datPath(p)));
    }

    /** Submitted by the maker: a trade pending the checker's approval. */
    @Given("^a Draft Pending Approval '([^']*)' trade exists in the blotter$")
    public void provisionPendingTrade(String product) throws Exception {
        provisionPending(product, "trade-create");
    }

    @Given("^a Draft Pending Approval '([^']*)' StepIn Full trade exists in the blotter$")
    public void provisionPendingStepInFullTrade(String product) throws Exception {
        provisionPending(product, "trade-create-stepin-full");
    }

    @Given("^a Draft Pending Approval '([^']*)' StepIn Partial trade exists in the blotter$")
    public void provisionPendingStepInPartialTrade(String product) throws Exception {
        provisionPending(product, "trade-create-stepin-partial");
    }

    /** Submitted by the maker, approved by the checker. */
    @Given("^a Live '([^']*)' trade exists in the blotter$")
    public void provisionLiveTrade(String product) throws Exception {
        provisionLive(product, "createdTradeId", "createdTaskId");
    }

    /** A live trade whose withdrawal the maker submitted: pending the checker's approval. */
    @Given("^a '([^']*)' trade in Pending Approval status with a Withdrawal task exists in the blotter$")
    public void provisionPendingWithdrawal(String product) throws Exception {
        provisionPendingWithdrawal(product, "createdTradeId", "createdTaskId");
    }

    /** Two of them, stored as createdTradeId1 / createdTaskId1 and createdTradeId2 / createdTaskId2. */
    @Given("^multiple '([^']*)' trades in Pending Approval status with Withdrawal tasks exist in the blotter$")
    public void provisionMultiplePendingWithdrawal(String product) throws Exception {
        provisionPendingWithdrawal(product, "createdTradeId1", "createdTaskId1");
        provisionPendingWithdrawal(product, "createdTradeId2", "createdTaskId2");
    }

    /**
     * A live trade whose amendment the maker submitted (setup trade-amendment): pending the checker's approval.
     * "an Amendment task" or "a Amendment task".
     */
    @Given("^a '([^']*)' trade in Pending Approval status with an? Amendment task exists in the blotter$")
    public void provisionPendingAmendment(String product) throws Exception {
        CreatedTrade live = provisionLive(product, "createdTradeId", "createdTaskId");
        ctx.setRequest("eventRequest", TestData.setup("trade-amendment").request());
        store("createdTradeId", "createdTaskId",
                TradeApiClient.provisionPendingAmendment(helper, live.tradeId(), "trade-amendment"));
    }

    /** A live trade whose withdrawal the checker approved. */
    @Given("^a Dead '([^']*)' trade exists in the blotter$")
    public void provisionDeadTrade(String product) throws Exception {
        CreatedTrade trade = provisionPendingWithdrawal(product, "createdTradeId", "createdTaskId");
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

    /** The product's trade of setup {@code setupName}, with the case's own {@code basic} values, if any, over it. */
    private void provisionPending(String product, String setupName) throws Exception {
        ProductDatFiles p = composition(product);
        ObjectNode trade = (ObjectNode) Json.parse(TestData.setup(setupName).forProduct(p.name()).request());
        ObjectNode ownBasic = ctx.find("_tc.request.basic");
        if (ownBasic != null) {
            trade = JsonLayers.merge(trade, Json.MAPPER.createObjectNode().set("basic", ownBasic));
        }
        storeTradeRequest(p, Json.compact(trade));
        store("createdTradeId", "createdTaskId", TradeApiClient.provisionPendingTradeWithBody(helper,
                Json.compact(trade), productId(p), datPath(p), setupName));
    }

    private CreatedTrade provisionLive(String product, String tradeKey, String taskKey) throws Exception {
        ProductDatFiles p = composition(product);
        storeTradeRequest(p, TestData.setup("trade-create").forProduct(p.name()).request());
        return store(tradeKey, taskKey,
                TradeApiClient.provisionLiveTrade(helper, "trade-create", p.name(), productId(p), datPath(p)));
    }

    private CreatedTrade provisionPendingWithdrawal(String product, String tradeKey, String taskKey)
            throws Exception {
        CreatedTrade live = provisionLive(product, tradeKey, taskKey);
        ctx.setRequest("eventRequest", TestData.setup("trade-withdrawal").request());
        return store(tradeKey, taskKey,
                TradeApiClient.provisionPendingEvent(helper, live.tradeId(), "trade-withdrawal"));
    }

    /** The trade's request as sent, for the steps that follow. */
    private void storeTradeRequest(ProductDatFiles p, String request) {
        ctx.setRequest("tradeRequest", TradeApiClient.withProductId(request, productId(p)));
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
