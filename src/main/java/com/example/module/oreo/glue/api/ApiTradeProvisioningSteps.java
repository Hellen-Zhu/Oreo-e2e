package com.example.module.oreo.glue.api;

import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.testdata.ProductDatFiles;
import com.example.module.oreo.testdata.TestData;
import com.example.module.oreo.utils.TradeApiClient;
import com.example.module.oreo.utils.TradeApiClient.CreatedTrade;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.Given;

/**
 * The trade preconditions of API scenarios, provisioned through {@link TradeApiClient}'s {@code provision...} methods
 * (which the UI provisioning steps share) and stored for the steps that follow: the trade as {@code createdTradeId},
 * its latest checker task as {@code createdTaskId}, unless the step names other keys; the trade's request as
 * {@code tradeRequest}, that of the event on it (amendment, withdrawal, allocation) as {@code eventRequest}, their
 * values by path ({@code tradeRequest.basic.entity_CounterpartyLongName}); of several trades, the last one's.
 */
public class ApiTradeProvisioningSteps {

    private RestServiceResolver.Context ctx;

    @Before
    public void beforeScenario(Scenario scenario) {
        this.ctx = RestServiceResolver.from(scenario);
    }

    @Given("^a '([^']*)' trade is submitted to pending approval via api$")
    public void pendingTrade(String product) throws Exception {
        pendingTradeStoredAs(product, "createdTradeId", "createdTaskId");
    }

    @Given("^a '([^']*)' trade pending checker approval is created with trade stored as '([^']*)' and task stored as '([^']*)'$")
    public void pendingTradeStoredAs(String product, String tradeKey, String taskKey) throws Exception {
        ProductDatFiles p = product(product);
        store(tradeKey, taskKey,
                TradeApiClient.provisionPendingTrade(ctx.helper(), tradeRequest(p), datPath(p), "trade-create"));
    }

    @Given("^a live '([^']*)' trade is created via api$")
    public void liveTrade(String product) throws Exception {
        liveTradeStoredAs(product, "createdTradeId", "createdTaskId");
    }

    @Given("^a live '([^']*)' trade is created via api with trade stored as '([^']*)' and task stored as '([^']*)'$")
    public void liveTradeStoredAs(String product, String tradeKey, String taskKey) throws Exception {
        live(product, tradeKey, taskKey);
    }

    @Given("^a dead '([^']*)' trade is created via api$")
    public void deadTrade(String product) throws Exception {
        CreatedTrade trade = pendingWithdrawal(product, "createdTradeId", "createdTaskId",
                setupEvent("trade-withdrawal"));
        TradeApiClient.approveUntilStatus(ctx.helper(), trade, TradeApiClient.DEAD, "trade-withdrawal");
    }

    /**
     * A trade the checker rejected: the new trade itself (Creation), which is Rejected then, or the amendment or
     * withdrawal the maker submitted on it once live, which leaves it Live.
     */
    @Given("^a '([^']*)' trade with a rejected (Creation|Amendment|Withdrawal) is created via api$")
    public void rejectedTrade(String product, String rejected) throws Exception {
        switch (rejected) {
            case "Creation" -> pendingTrade(product);
            case "Amendment" -> pendingAmendment(product);
            default -> pendingWithdrawal(product);
        }
        TradeApiClient.rejectTask(ctx.helper(), ctx.get("createdTaskId"), TestUser.CHECKER);
    }

    @Given("^a live '([^']*)' trade with a pending Withdrawal is created via api$")
    public void pendingWithdrawal(String product) throws Exception {
        pendingWithdrawal(product, "createdTradeId", "createdTaskId", caseWithdrawal());
    }

    @Given("^multiple live '([^']*)' trades with a pending Withdrawal are created via api$")
    public void pendingWithdrawals(String product) throws Exception {
        pendingWithdrawal(product, "createdTradeId1", "createdTaskId1", caseWithdrawal());
        pendingWithdrawal(product, "createdTradeId2", "createdTaskId2", caseWithdrawal());
    }

    @Given("^a live '([^']*)' trade with a pending Amendment is created via api$")
    public void pendingAmendment(String product) throws Exception {
        CreatedTrade live = live(product, "createdTradeId", "createdTaskId");
        store("createdTradeId", "createdTaskId", TradeApiClient.provisionPendingAmendment(ctx.helper(), live.tradeId(),
                eventRequest(ctx.caseEventOr(setupEvent("trade-amendment"))), "trade-amendment"));
    }

    /**
     * A live FX_TRF trade allocated by setup allocation-create, the allocation approved: Dead. The allocated trade is
     * {@code allocatedParentTradeId}.
     */
    @Given("^a trade is allocated with 2-way equal split via api$")
    public void allocatedTrade() throws Exception {
        CreatedTrade live = live("FX_TRF", "createdTradeId", "createdTaskId");
        CreatedTrade allocated = store("allocatedParentTradeId", "createdTaskId",
                TradeApiClient.provisionPendingEvent(ctx.helper(), live.tradeId(),
                        eventRequest(setupEvent("allocation-create")), "allocation-create"));
        TradeApiClient.approveUntilStatus(ctx.helper(), allocated, TradeApiClient.DEAD, "allocation-create");
    }

    private CreatedTrade live(String product, String tradeKey, String taskKey) throws Exception {
        ProductDatFiles p = product(product);
        return TradeApiClient.provisionLiveTrade(ctx.helper(), tradeRequest(p), datPath(p), "trade-create",
                trade -> store(tradeKey, taskKey, trade));
    }

    private CreatedTrade pendingWithdrawal(String product, String tradeKey, String taskKey, String event)
            throws Exception {
        CreatedTrade live = live(product, tradeKey, taskKey);
        return store(tradeKey, taskKey, TradeApiClient.provisionPendingEvent(ctx.helper(), live.tradeId(),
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

    /** The registered composition, written to the report with the product ID the case sends. */
    private ProductDatFiles product(String product) {
        ProductDatFiles composition = ProductDatFiles.of(product);
        ctx.write("[" + composition.describe(ctx.find("_tc.productId")) + "]");
        return composition;
    }

    /** The case's product ID (productId of its test data), else the composition's default one. */
    private String productId(ProductDatFiles product) {
        return product.productId(ctx.find("_tc.productId"));
    }

    /** The case's dat file (datFile of its test data), else the composition's default one. */
    private String datPath(ProductDatFiles product) {
        return product.path(ctx.find("_tc.datFile"));
    }

    /** The product's trade of setup trade-create as sent; stored as {@code tradeRequest} for the steps that follow. */
    private String tradeRequest(ProductDatFiles product) {
        String request = TradeApiClient.withProductId(
                TestData.setup("trade-create").forProduct(product.name()).request(), productId(product));
        ctx.setRequest("tradeRequest", request);
        return request;
    }

    private CreatedTrade store(String tradeKey, String taskKey, CreatedTrade trade) {
        ctx.set(tradeKey, trade.tradeId());
        ctx.set(taskKey, trade.taskId());
        ctx.write(String.format("[provisioned] %s = %s, %s = %s", tradeKey, trade.tradeId(), taskKey, trade.taskId()));
        return trade;
    }
}
