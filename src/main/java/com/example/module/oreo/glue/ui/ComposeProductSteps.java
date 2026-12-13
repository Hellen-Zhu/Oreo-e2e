package com.example.module.oreo.glue.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.microsoft.playwright.Locator;
import com.example.genie.module.database.glue.DatabaseGlue;
import com.example.genie.module.rest.service.RequestResponseHelper;
import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import com.example.module.oreo.testdata.TestData;
import com.example.module.oreo.utils.CleanupTestDataUtil;
import com.example.module.oreo.utils.RestApiUtil;
import cucumber.api.Scenario;
import cucumber.api.java.After;
import cucumber.api.java.Before;
import cucumber.api.java.en.Given;
import cucumber.api.java.en.When;

public class ComposeProductSteps {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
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
        ctx.clickAndWaitForResponse("product_edit.save_btn", "/api/v1/products/" + compositionId + "/metadata", "PUT");
    }

    @When("^save product edit for product '([^']*)' and wait for page ready$")
    public void saveProductDetailPageForEventConfiguration(String entityIdKey) {
        String entityId = ctx.get(entityIdKey);
        ctx.set("CreatedProductEntityId", entityId);
        ctx.clickAndWaitForResponse("product_edit.save_btn", "/api/v1/products/" + entityId + "/update", "POST");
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
        ctx.clickAndWaitForResponse(ctx.getLocatorWithParam(locatorName, value), "/api/v1/products/compositionId/" + value, "GET");
    }

    @Given("^a product is provisioned via playwright api$")
    public void provisionProduct() {
        JsonNode response = createProduct("product-create", TestUser.MAKER);
        String compositionId = requiredIdentifier(response, "/data/compositionId");
        JsonNode product = RestApiUtil.get(helper, "/products/compositionId/" + compositionId, TestUser.MAKER);
        String entityId = requiredIdentifier(product, "/data/id");
        ctx.set("CreatedProductEntityId", entityId);
        ctx.set("createdCompositionId", compositionId);
        ctx.set("reformattedCompositionId", reformatCompositionIdForEventId(compositionId));
        ctx.write("Created product with compositionId: " + compositionId + ", entityId: " + entityId);
    }

    private JsonNode createProduct(String testDataKey, TestUser user) {
        String raw = TestData.setup(testDataKey).request();
        try {
            String currentSysSeconds = String.valueOf(System.currentTimeMillis() / 1000);
            String renderedRaw = raw.replace("{currentSysSeconds}", currentSysSeconds);
            ObjectNode body = (ObjectNode) OBJECT_MAPPER.readTree(renderedRaw);
            String compositionId = requiredIdentifier(body, "/compositionId");
            ctx.set("createdCompositionId", compositionId);
            return RestApiUtil.post(helper, "/products/" + compositionId + "/schema/commit", user,
                    OBJECT_MAPPER.writeValueAsString(body));
        } catch (Exception exception) {
            throw new AssertionError("Failed to build product payload: " + exception.getMessage(), exception);
        }
    }

    @When("^seed compose product with initial EarlyTermination event configuration$")
    public void seedComposeProductWithInitialEarlyTerminationEventConfiguration() {
        String compositionId = ctx.get("createdCompositionId");
        String entityId = ctx.get("CreatedProductEntityId");
        JsonNode response = RestApiUtil.get(helper, "/products/compositionId/" + compositionId, TestUser.MAKER);
        JsonNode product = response.path("data");
        if (!product.isObject()) {
            throw new AssertionError("Failed to load product data for compositionId: " + compositionId);
        }
        String template = TestData.setup("product-event-configure").request()
                .replace("{compositionId}", reformatCompositionIdForEventId(compositionId));
        try {
            JsonNode configurations = OBJECT_MAPPER.readTree(template).path("productEventConfigurations");
            if (!configurations.isArray() || configurations.isEmpty()) {
                throw new AssertionError("No productEventConfigurations found in product-event-configure test data.");
            }
            ObjectNode update = product.deepCopy();
            update.put("id", entityId);
            update.put("compositionId", compositionId);
            update.set("productEventConfigurations", configurations.deepCopy());
            RestApiUtil.post(helper, "/products/" + entityId + "/update", TestUser.MAKER,
                    OBJECT_MAPPER.writeValueAsString(update));
            ctx.refreshAndWaitForResponse("/api/v1/products/compositionId/" + compositionId, "GET");
        } catch (Exception exception) {
            throw new AssertionError("Failed to seed initial EarlyTermination event configuration: "
                    + exception.getMessage(), exception);
        }
    }

    private static String requiredIdentifier(JsonNode response, String pointer) {
        JsonNode value = response.at(pointer);
        if (!value.isTextual() || value.asText().isBlank()) {
            throw new AssertionError("Missing required " + pointer + " in: " + response);
        }
        return value.asText();
    }

    private static String reformatCompositionIdForEventId(String compositionId) {
        return compositionId.trim().replace('_', '-');
    }
}
