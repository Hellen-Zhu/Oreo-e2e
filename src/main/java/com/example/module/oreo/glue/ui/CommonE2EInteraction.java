package com.example.module.oreo.glue.ui;

import com.example.module.oreo.utils.ProductApiClient;
import com.example.module.oreo.utils.TradeApiClient;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.And;
import cucumber.api.java.en.When;
import io.restassured.path.json.JsonPath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public class CommonE2EInteraction {

    private static final Logger log = LoggerFactory.getLogger(CommonE2EInteraction.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PlaywrightServiceResolver.Context ctx;

    @Before({"@playwright"})
    public void beforeScenario(Scenario scenario) { this.ctx = PlaywrightServiceResolver.from(scenario); }

    /**
     * Stores a literal value as a scenario variable.
     *
     * <pre>Given store literal value 'NON-EXISTENT' as 'nonExistentTradeId'</pre>
     */
    @When("^store e2e variable value '([^']*)' as '([^']*)'$")
    public void storeE2EVariableValue(String value, String varName) {
        ctx.set(varName, value);
        ctx.write("Stored E2E variable " + varName + " = " + value);
        log.info("[CommonE2EInteraction] stored '{}' = '{}'", varName, value);
    }

    @And("^click option '([^']*)'$")
    public void clickOption(String name) { ctx.clickOption(name); }

    @And("^click option from stored variable '([^']*)'$")
    public void clickOptionFromCtx(String ctxKey) {
        String option = ctx.get(ctxKey);
        ctx.write("Option from scenario context variable '" + ctxKey + "' is: " + option);
        ctx.clickOption(option);
    }

    @When("^store e2e response field '([^']*)' from stored variable '([^']*)' as '([^']*)'$")
    public void storeResponseFieldFromStoredVariable(String jsonPath, String responseCtxKey, String targetVarName) {
        String responseBody = ctx.get(responseCtxKey);
        try {
            MAPPER.readTree(responseBody);
        } catch (Exception e) {
            throw new AssertionError(
                    "Stored variable '" + responseCtxKey + "' is not valid JSON response content.",
                    e
            );
        }

        Object value = JsonPath.from(responseBody).get(jsonPath);
        if (value == null) {
            throw new AssertionError(
                    "JSONPath '" + jsonPath + "' returned null from stored variable '" + responseCtxKey + "'."
            );
        }

        String stringValue = String.valueOf(value);
        ctx.set(targetVarName, stringValue);
        ctx.write("[stored] " + targetVarName + " = " + stringValue);
        log.info("[CommonE2EInteraction] stored '{}' = '{}' from '{}.{}'", targetVarName, stringValue, responseCtxKey, jsonPath);
    }

    /**
     * Stores each item of the JSON array at {@code jsonPath} in the response of stored variable
     * {@code responseCtxKey} as {@code <prefix>1}, {@code <prefix>2}, ... and their number as
     * {@code <prefix>Count}. Fails when the field is not a non-empty array.
     *
     * <pre>And store e2e response list 'data.results[0].childTradeIds' from stored variable 'allocationResponse' as numbered 'allocatedTradeId'</pre>
     */
    @When("^store e2e response list '([^']*)' from stored variable '([^']*)' as numbered '([^']*)'$")
    public void storeResponseListFromStoredVariable(String jsonPath, String responseCtxKey, String prefix) {
        String responseBody = ctx.get(responseCtxKey);
        Object value;
        try {
            value = JsonPath.from(responseBody).get(jsonPath);
        } catch (RuntimeException e) {
            throw new AssertionError("Stored variable '" + responseCtxKey + "' is not valid JSON response content.", e);
        }
        if (!(value instanceof List<?> items) || items.isEmpty()) {
            throw new AssertionError("JSONPath '" + jsonPath + "' in stored variable '" + responseCtxKey
                    + "' is not a non-empty list: " + value);
        }
        for (int i = 0; i < items.size(); i++) {
            String item = String.valueOf(items.get(i));
            ctx.set(prefix + (i + 1), item);
            ctx.write("[stored] " + prefix + (i + 1) + " = " + item);
        }
        ctx.set(prefix + "Count", String.valueOf(items.size()));
        log.info("[CommonE2EInteraction] stored {} item(s) of '{}.{}' as '{}1..'",
                items.size(), responseCtxKey, jsonPath, prefix);
    }

    @When("^type value '([^']*)' into '([^']*)'$")
    public void typeValueIntoInnerInput(String input, String elementKey) {
        ctx.innerInput(elementKey).fill(input);
    }

    @When("^type '([^']*)' from stored variable into '([^']*)'$")
    public void typeStoredVariableInto(String ctxKey, String elementKey) {
        String value = ctx.get(ctxKey);
        ctx.write("Typing value from scenario context: " + value);
        ctx.service().getLocator(elementKey).fill(value);
    }

    @When("^type inner value '([^']*)' from stored variable into '([^']*)'$")
    public void typeInnerValueFromStoredVariable(String ctxKey, String elementKey) {
        String value = ctx.get(ctxKey);
        ctx.write("Typing inner value from stored variable request: " + value);
        ctx.innerInput(elementKey).fill(value);
    }

    /**
     * The step above when the stored variable has a value; otherwise nothing is typed and the report says so. For a
     * field that only some products' forms have: its value is in the case data of those products only
     * ({@code byProduct}), e.g. the novation remaining target amount.
     */
    @When("^type inner value '([^']*)' from stored variable into '([^']*)' if it is set$")
    public void typeInnerValueFromStoredVariableIfSet(String ctxKey, String elementKey) {
        if (!isSet(ctxKey, elementKey)) return;
        typeInnerValueFromStoredVariable(ctxKey, elementKey);
        ctx.addFilled(ctxKey);
    }

    /**
     * When stored variable {@code ctxKey} has a value: types it into the combobox {@code elementKey} and clicks the
     * option of the same text; otherwise nothing, as {@link #typeInnerValueFromStoredVariableIfSet}.
     */
    @When("^select option '([^']*)' from stored variable in '([^']*)' if it is set$")
    public void selectOptionFromStoredVariableIfSet(String ctxKey, String elementKey) {
        if (!isSet(ctxKey, elementKey)) return;
        typeInnerValueFromStoredVariable(ctxKey, elementKey);
        clickOptionFromCtx(ctxKey);
        ctx.addFilled(ctxKey);
    }

    /**
     * When stored variable {@code ctxKey} has a value: sets it, as it is, on the date or date-time field
     * {@code elementKey} ({@code ui-change}); otherwise nothing.
     */
    @When("^fill date '([^']*)' from stored variable into '([^']*)' if it is set$")
    public void fillDateFromStoredVariableIfSet(String ctxKey, String elementKey) {
        if (!isSet(ctxKey, elementKey)) return;
        String value = ctx.get(ctxKey);
        ctx.write("Filling date '" + elementKey + "' from stored variable '" + ctxKey + "': " + value);
        ctx.fillDateInput(elementKey, value);
        ctx.addFilled(ctxKey);
    }

    /**
     * When stored variable {@code ctxKey} has a value, {@code true} or {@code false}: turns the switch or checkbox
     * {@code elementKey} on or off, whatever it was; otherwise nothing.
     */
    @When("^set switch '([^']*)' from stored variable on '([^']*)' if it is set$")
    public void setSwitchFromStoredVariableIfSet(String ctxKey, String elementKey) {
        if (!isSet(ctxKey, elementKey)) return;
        String value = ctx.get(ctxKey);
        if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
            throw new IllegalStateException("Stored variable '" + ctxKey + "' is not true or false: '" + value + "'");
        }
        ctx.write("Switch '" + elementKey + "' from stored variable '" + ctxKey + "': " + value);
        ctx.setChecked(elementKey, Boolean.parseBoolean(value.toLowerCase()));
        ctx.addFilled(ctxKey);
    }

    /** {@link #clickElementWithDynamicValueFromCtx} when stored variable {@code ctxKey} has a value; otherwise nothing. */
    @When("^click element '([^']*)' with dynamic value from stored variable '([^']*)' if it is set$")
    public void clickElementWithDynamicValueFromCtxIfSet(String locatorName, String ctxKey) {
        if (!isSet(ctxKey, locatorName)) return;
        clickElementWithDynamicValueFromCtx(locatorName, ctxKey);
        ctx.addFilled(ctxKey);
    }

    @When("^type inner value '([^']*)' from stored variable into '([^']*)' with dynamic value from stored variable '([^']*)'$")
    public void typeInnerValueFromStoredVariableWithDynamicValue(String ctxKey, String elementKey, String dynamicCtxKey) {
        String value = ctx.get(ctxKey);
        ctx.write("Typing inner value from stored variable request: " + value);
        ctx.innerInput(ctx.getLocatorFromStoredVariable(elementKey, dynamicCtxKey)).fill(value);
    }

    @When("^click element '([^']*)' with dynamic value '([^']*)'$")
    public void clickElementWithDynamicValue(String locatorName, String value) {
        ctx.getLocatorWithParam(locatorName, value).click();
    }

    @When("^click element '([^']*)' with dynamic value from stored variable '([^']*)'$")
    public void clickElementWithDynamicValueFromCtx(String locatorName, String ctxKey) {
        ctx.getLocatorFromStoredVariable(locatorName, ctxKey).click();
    }

    @When("^hover element '([^']*)' with dynamic value from stored variable '([^']*)'$")
    public void hoverElementWithDynamicValueFromCtx(String locatorName, String ctxKey) {
        ctx.getLocatorFromStoredVariable(locatorName, ctxKey).hover();
    }

    @When("^click element '([^']*)' with dynamic value from stored variable '([^']*)' and wait for product page ready$")
    public void clickElementWithDynamicValueFromCtxAndWaitForResponse(
            String locatorName, String ctxKey) {
        String value = ctx.get(ctxKey);
        ctx.write("Dynamic value from scenario context variable '" + ctxKey + "' is: " + value);
        ctx.clickAndWaitForResponse(ctx.getLocatorWithParam(locatorName, value),
                ProductApiClient.byProductIdPath(value), "GET");
    }

    @When("^atomic refresh webpage and wait for page ready$")
    public void refreshWebpageAndWaitForTradesApi() {
        ctx.refreshAndWaitForResponse(TradeApiClient.BLOTTER_TRADES_PATH, "POST");
    }

    /**
     * Whether stored variable {@code ctxKey} has a value; the report says so when it has none. When it has one,
     * element {@code elementKey} must have its test ID ({@link PlaywrightServiceResolver.Context#requireTestId}).
     */
    private boolean isSet(String ctxKey, String elementKey) {
        Object value = ctx.find(ctxKey);
        if (value == null || value.toString().isBlank()) {
            ctx.write("Nothing done on '" + elementKey + "': stored variable '" + ctxKey + "' is not set");
            log.info("[CommonE2EInteraction] '{}' is not set, nothing done on '{}'", ctxKey, elementKey);
            return false;
        }
        ctx.requireTestId(elementKey);
        return true;
    }
}
