package com.example.module.oreo.glue.ui;

import com.microsoft.playwright.Locator;
import com.example.genie.module.database.glue.DatabaseGlue;
import com.example.genie.module.rest.service.RequestResponseHelper;
import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import com.example.module.oreo.utils.CleanupTestDataUtil;
import com.example.module.oreo.utils.ProductApiClient;
import com.example.module.oreo.utils.RestApiUtil;
import cucumber.api.Scenario;
import cucumber.api.java.After;
import cucumber.api.java.Before;
import cucumber.api.java.en.Given;
import cucumber.api.java.en.When;

public class ComposeProductSteps {

    private PlaywrightServiceResolver.Context ctx;
    private DatabaseGlue databaseGlue;
    private RequestResponseHelper helper;

    @Before(value = "@playwright", order = 1)
    public void beforeScenario(Scenario scenario) {
        this.ctx = PlaywrightServiceResolver.from(scenario);
        this.helper = RestApiUtil.helperFromScenario(scenario);
        this.databaseGlue = new DatabaseGlue();
        this.databaseGlue.before(scenario);
    }

    @After(value = "@ADO#compose_product", order = 2)
    public void deleteProductAfterTest() {
        String compositionId = ctx == null ? null : ctx.find("createdCompositionId");
        CleanupTestDataUtil.cleanupTestProduct(databaseGlue, compositionId);
    }

    @When("^save product edit for metadata of product '([^']*)' and wait for page ready$")
    public void saveProductDetailPageForCatalogueBasic(String compositionIdKey) {
        String compositionId = ctx.get(compositionIdKey);
        ctx.clickAndWaitForResponse("product_edit.save_btn", ProductApiClient.metadataPath(compositionId), "PUT");
    }

    @When("^save product edit for product '([^']*)' and wait for page ready$")
    public void saveProductDetailPageForEventConfiguration(String entityIdKey) {
        String entityId = ctx.get(entityIdKey);
        ctx.set("CreatedProductEntityId", entityId);
        ctx.clickAndWaitForResponse("product_edit.save_btn", ProductApiClient.updatePath(entityId), "POST");
    }

    @When("^add event '([^']*)' into canvas$")
    public void addEventOntoCanvas(String element) {
        Locator toolboxItem = ctx.service().getLocator(element);
        Locator dropArea = ctx.service().getLocator("product_edit.canvas_drop_area");
        ctx.waitForVisible(toolboxItem);
        toolboxItem.dragTo(dropArea);
    }

    @When("^click element '([^']*)' with dynamic value from stored variable '([^']*)' and wait for product page ready$")
    public void clickElementWithDynamicValueFromCtxAndWaitForResponse(
            String locatorName, String ctxKey) {
        String value = ctx.get(ctxKey);
        ctx.write("Dynamic value from scenario context variable '" + ctxKey + "' is: " + value);
        ctx.clickAndWaitForResponse(ctx.getLocatorWithParam(locatorName, value),
                ProductApiClient.byCompositionIdPath(value), "GET");
    }

    @Given("^a product is provisioned via playwright api$")
    public void provisionProduct() {
        ProductApiClient.CreatedProduct product = ProductApiClient.createProduct(helper, TestUser.MAKER,
                compositionId -> ctx.set("createdCompositionId", compositionId));
        ctx.set("CreatedProductEntityId", product.entityId());
        ctx.set("createdCompositionId", product.compositionId());
        ctx.set("reformattedCompositionId", ProductApiClient.eventId(product.compositionId()));
        ctx.write("Created product with compositionId: " + product.compositionId() + ", entityId: "
                + product.entityId());
    }

    @When("^seed compose product with initial EarlyTermination event configuration$")
    public void seedComposeProductWithInitialEarlyTerminationEventConfiguration() {
        String compositionId = ctx.get("createdCompositionId");
        String entityId = ctx.get("CreatedProductEntityId");
        ProductApiClient.seedEventConfigurations(helper, compositionId, entityId, TestUser.MAKER);
        ctx.refreshAndWaitForResponse(ProductApiClient.byCompositionIdPath(compositionId), "GET");
    }
}
