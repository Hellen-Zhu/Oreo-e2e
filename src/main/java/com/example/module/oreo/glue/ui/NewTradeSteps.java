package com.example.module.oreo.glue.ui;

import com.example.module.oreo.testdata.ProductDatFiles;
import com.example.module.oreo.utils.TradeApiClient;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import com.microsoft.playwright.Locator;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.When;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Paths;
import java.util.List;

public class NewTradeSteps {

    private PlaywrightServiceResolver.Context ctx;
    private static final Logger log = LoggerFactory.getLogger(NewTradeSteps.class);

    @Before({"@playwright"})
    public void beforeScenario(Scenario scenario) { this.ctx = PlaywrightServiceResolver.from(scenario); }

    // ── File upload ─────────────────────────────────────────────────

    /** The case's dat file ({@code datFile} of its test data), else the composition's default one. */
    @When("^upload '([^']*)' dat file$")
    public void uploadDatFile(String productType) {
        ProductDatFiles composition = ProductDatFiles.of(productType);
        ctx.write("[" + composition.describe(ctx.find("_tc.productId")) + "]");
        uploadDatFileByPath(composition.path(ctx.find("_tc.datFile")));
    }

    /** The dat file at the classpath path stored as {@code ctxKey} (a seed case's, {@code seed.dat}). */
    @When("^upload the dat file of stored variable '([^']*)'$")
    public void uploadDatFileOfStoredVariable(String ctxKey) {
        uploadDatFileByPath(ctx.get(ctxKey));
    }

    /** The case's product ID (productId of its test data), else the composition's default one, for the product list. */
    @When("^store the product ID of '([^']*)' as '([^']*)'$")
    public void storeProductId(String composition, String key) {
        ctx.set(key, ProductDatFiles.of(composition).productId(ctx.find("_tc.productId")));
    }

    @When("^click save using configured risk engine mode for new trade creation$")
    public void clickSaveUsingConfiguredRiskEngineModeForNewTrade() {
        ctx.clickUsingRiskEngineMode("new_trade.save_btn", TradeApiClient.CALCULATE_RISK_FOR_NEW_PATH,
                "risk-calc-success-mock");
    }

    @When("^click book using configured risk engine mode for new trade creation$")
    public void clickBookUsingConfiguredRiskEngineModeForNewTrade() {
        ctx.clickUsingRiskEngineMode("new_trade.book_btn", TradeApiClient.CALCULATE_RISK_FOR_NEW_PATH,
                "risk-calc-success-mock");
    }

    @When("^confirm new trade and wait for page ready$")
    public void waitForNewTradeCreatedReady() {
        ctx.clickAndWaitForResponse("trade_change_confirmation.confirm_btn", TradeApiClient.BLOTTER_TRADES_PATH,
                "POST");
    }

    @When("^confirm new trade creation and capture response as '([^']*)'$")
    public void captureNewTradeCreationResponse(String responseCtxKey) {
        log.info("[NewTradeSteps] Confirming trade change confirmation; capturing /trades/create response as '{}'", responseCtxKey);
        String responseBody = ctx.clickAndCaptureResponse(
                "trade_change_confirmation.confirm_btn",
                TradeApiClient.CREATE_TRADE_PATH,
                "POST"
        );
        ctx.set(responseCtxKey, responseBody);
    }

    // ── Marketers and Advanced UDF ──────────────────────────────────

    /**
     * One marketer row for each of the stored marketers {@code <prefix>[0]}, {@code <prefix>[1]}, ... (a booking's
     * {@code basic.marketers}): the row added with the add button, then its marketer ({@code marketerId}), type
     * ({@code marketerType}) and share ({@code revenueShare}), those that are set; nothing when
     * {@code <prefix>[0].marketerId} is not set. Row {@code n}'s elements are found with {@code {0}} = {@code n}.
     */
    @When("^fill in the new trade's marketer rows from stored variable '([^']*)' if it is set$")
    public void fillMarketerRows(String prefix) {
        if (!isSet(prefix + "[0].marketerId")) {
            ctx.write("No marketer row added: stored variable '" + prefix + "[0].marketerId' is not set");
            return;
        }
        for (String element : List.of(MARKETER_ADD, MARKETER_ID, MARKETER_TYPE, MARKETER_SHARE)) {
            ctx.requireTestId(element);
        }
        int rows = 0;
        for (; isSet(prefix + "[" + rows + "].marketerId"); rows++) {
            String marketer = prefix + "[" + rows + "]";
            String row = String.valueOf(rows);
            ctx.service().getLocator(MARKETER_ADD).click();
            select(ctx.getLocatorWithParam(MARKETER_ID, row), ctx.get(marketer + ".marketerId"));
            if (isSet(marketer + ".marketerType")) {
                select(ctx.getLocatorWithParam(MARKETER_TYPE, row), ctx.get(marketer + ".marketerType"));
            }
            if (isSet(marketer + ".revenueShare")) {
                ctx.innerInput(ctx.getLocatorWithParam(MARKETER_SHARE, row)).fill(ctx.get(marketer + ".revenueShare"));
            }
        }
        ctx.write("[marketers] " + rows + " row(s) from stored variable '" + prefix + "'");
        ctx.addFilled(prefix);
    }

    /**
     * The stored Advanced UDF tags {@code <prefix>[0]}, {@code <prefix>[1]}, ... (a booking's {@code basic.udf},
     * {@code {key, value, type}}) on the Advanced UDF tab: each tag's {@code value} into the input of its
     * {@code key} ({@code {0}} = the key), a {@code Date} one as a date; nothing, and the tab not opened, when
     * {@code <prefix>[0].key} is not set.
     */
    @When("^fill in the new trade's Advanced UDF tags from stored variable '([^']*)' if it is set$")
    public void fillAdvancedUdfTags(String prefix) {
        if (!isSet(prefix + "[0].key")) {
            ctx.write("No Advanced UDF tag filled in: stored variable '" + prefix + "[0].key' is not set");
            return;
        }
        ctx.requireTestId(UDF_TAB);
        ctx.requireTestId(UDF_INPUT);
        ctx.service().getLocator(UDF_TAB).click();
        int tags = 0;
        for (; isSet(prefix + "[" + tags + "].key"); tags++) {
            String tag = prefix + "[" + tags + "]";
            String key = ctx.get(tag + ".key");
            String value = isSet(tag + ".value") ? ctx.get(tag + ".value") : "";
            Locator input = ctx.getLocatorWithParam(UDF_INPUT, key);
            if ("Date".equals(ctx.find(tag + ".type"))) {
                ctx.fillDateInput(input, value);
            } else {
                ctx.innerInput(input).fill(value);
            }
        }
        ctx.write("[advanced udf] " + tags + " tag(s) from stored variable '" + prefix + "'");
        ctx.addFilled(prefix);
    }

    // ── Private helpers ─────────────────────────────────────────────

    private static final String MARKETER_ADD = "new_trade.marketer_add_btn";
    private static final String MARKETER_ID = "new_trade.marketer_id_select";
    private static final String MARKETER_TYPE = "new_trade.marketer_type_select";
    private static final String MARKETER_SHARE = "new_trade.marketer_share_input";
    private static final String UDF_TAB = "new_trade.advanced_udf_tab";
    private static final String UDF_INPUT = "new_trade.udf_input";

    private boolean isSet(String ctxKey) {
        Object value = ctx.find(ctxKey);
        return value != null && !value.toString().isBlank();
    }

    /** Types {@code option} into the combobox {@code combobox} and clicks the option of that text. */
    private void select(Locator combobox, String option) {
        ctx.innerInput(combobox).fill(option);
        ctx.clickOption(option);
    }

    private void uploadDatFileByPath(String relativeFilePath) {
        URL resource = getClass().getClassLoader().getResource(relativeFilePath);
        if (resource == null) {
            throw new AssertionError(
                    "[NewTradeSteps] Cannot find resource '" + relativeFilePath + "' on classpath.");
        }
        try {
            ctx.service().getLocator("new_trade.file_input")
                    .setInputFiles(Paths.get(resource.toURI()));
            ctx.write("[dat file] " + relativeFilePath);
        } catch (URISyntaxException e) {
            throw new AssertionError(
                    "[NewTradeSteps] Invalid URI for resource '" + relativeFilePath + "': " + e.getMessage());
        }
    }
}
