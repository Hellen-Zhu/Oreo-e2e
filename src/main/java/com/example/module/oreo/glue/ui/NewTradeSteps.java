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

import java.math.BigDecimal;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Map;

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

    /**
     * When stored variables {@code ctxKey} and {@code amountCtxKey}, the premium's amount, have a value (an amount of
     * 0 is none): selects the option of {@code ctxKey} in Premium Pay / Receive, which the page writes otherwise than
     * the request ({@link #PREMIUM_DIRECTION_OPTIONS}); otherwise nothing.
     */
    @When("^select premium direction from stored variable '([^']*)' if it and '([^']*)' are set$")
    public void selectPremiumDirectionIfSet(String ctxKey, String amountCtxKey) {
        if (!isSet(ctxKey) || !hasAmount(amountCtxKey)) return;
        String value = ctx.get(ctxKey);
        String option = PREMIUM_DIRECTION_OPTIONS.getOrDefault(value, value);
        ctx.write("Premium direction '" + value + "' from stored variable '" + ctxKey + "': option '" + option + "'");
        ctx.innerInput("new_trade.premium_direction_input").fill(option);
        ctx.clickOption(option);
        ctx.addFilled(ctxKey);
    }

    /**
     * When stored variable {@code ctxKey} has a value: selects it in the currency dropdown {@code elementKey};
     * otherwise nothing. Typed key by key, as a person does: filled in at once, the list stays unfiltered and shows
     * its first currencies only.
     */
    @When("^select currency '([^']*)' from stored variable in '([^']*)' if it is set$")
    public void selectCurrencyIfSet(String ctxKey, String elementKey) {
        if (!isSet(ctxKey)) return;
        String currency = ctx.get(ctxKey);
        ctx.write("Selecting currency '" + currency + "' of stored variable '" + ctxKey + "' in '" + elementKey + "'");
        Locator input = ctx.innerInput(elementKey);
        input.click();
        input.clear();
        input.pressSequentially(currency, new Locator.PressSequentiallyOptions().setDelay(100));
        ctx.clickOption(currency);
        ctx.addFilled(ctxKey);
    }

    /** The step above when stored variable {@code amountCtxKey}, the currency's amount, has a value too, not 0. */
    @When("^select currency '([^']*)' from stored variable in '([^']*)' if it and '([^']*)' are set$")
    public void selectCurrencyIfAmountSet(String ctxKey, String elementKey, String amountCtxKey) {
        if (hasAmount(amountCtxKey)) selectCurrencyIfSet(ctxKey, elementKey);
    }

    /**
     * When stored variable {@code ctxKey} has a value, a date {@code yyyy-MM-dd}: picks it in the calendar
     * {@code <field>_btn} opens, month by month from the one it shows; otherwise nothing. The calendar offers the
     * business days of the premium's CCY only: another day is disabled there and fails the step.
     *
     * <pre>And pick date 'basic.tradeDate' from stored variable in the calendar of 'new_trade.trade_date' if it is set</pre>
     */
    @When("^pick date '([^']*)' from stored variable in the calendar of '([^']*)' if it is set$")
    public void pickDateIfSet(String ctxKey, String field) {
        if (!isSet(ctxKey)) return;
        String date = ctx.get(ctxKey);
        ctx.write("Picking date '" + date + "' of stored variable '" + ctxKey + "' in the calendar of '" + field + "'");
        ctx.service().getLocator(field + "_btn").click();
        YearMonth shown = YearMonth.parse(ctx.text(ctx.service().getLocator(field + "_shown_month")));
        long months = shown.until(YearMonth.from(LocalDate.parse(date)), ChronoUnit.MONTHS);
        String monthButton = field + (months < 0 ? "_previous_month_btn" : "_next_month_btn");
        for (long i = Math.abs(months); i > 0; i--) {
            ctx.service().getLocator(monthButton).click();
        }
        ctx.getLocatorWithParam(field + "_day_btn", date).click();
        ctx.addFilled(ctxKey);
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

    // ── Advanced UDF ────────────────────────────────────────────────

    /**
     * The stored Advanced UDF tags {@code <prefix>[0]}, {@code <prefix>[1]}, ... (a booking's {@code basic.udf},
     * {@code {key, value, type}}) on the Advanced UDF card, open with the page: each tag's {@code value} into the
     * input of its {@code key} ({@code {0}} = the key), a {@code Date} one as a date; nothing when
     * {@code <prefix>[0].key} is not set.
     */
    @When("^fill in the new trade's Advanced UDF tags from stored variable '([^']*)' if it is set$")
    public void fillAdvancedUdfTags(String prefix) {
        if (!isSet(prefix + "[0].key")) {
            ctx.write("No Advanced UDF tag filled in: stored variable '" + prefix + "[0].key' is not set");
            return;
        }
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

    private static final String UDF_INPUT = "new_trade.udf_input";
    /** The page's option of each premium direction, by the request's value. */
    private static final Map<String, String> PREMIUM_DIRECTION_OPTIONS = Map.of("REC", "Rec", "PAY", "Pay");

    private boolean isSet(String ctxKey) {
        Object value = ctx.find(ctxKey);
        return value != null && !value.toString().isBlank();
    }

    private boolean hasAmount(String ctxKey) {
        return isSet(ctxKey) && new BigDecimal(ctx.find(ctxKey).toString()).signum() != 0;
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
