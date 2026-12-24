package com.example.module.oreo.glue.ui;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.KeyboardModifier;
import com.microsoft.playwright.options.MouseButton;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.Then;
import cucumber.api.java.en.When;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.example.module.oreo.utils.TradeApiClient;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The trade portal's blotters. A step names its blotter ({@code 'Validation'}, {@code 'Pending Approval'}, ...); the
 * trade is the row of that blotter's row element whose {@code id} cell shows exactly its ID.
 */
public class TradePortalSteps {

    private static final Logger log = LoggerFactory.getLogger(TradePortalSteps.class);

    /**
     * The blotters a trade is looked for in, by the name the steps give them, and their blotter IDs. A trade shows in
     * the blotters of its status (docs/standards/bdd-feature-implementation-standards.md, 3.1); a new blotter is one
     * entry here and one in {@link #ROW_ELEMENTS}.
     */
    private static final Map<String, String> BLOTTER_IDS = Map.of(
            "New Today", "BLT-DEFAULT-NEW-TODAY",
            "Validation", "BLT-DEFAULT-VALIDATION",
            "Pending Approval", "OREO-SYSTEM-PENDING-APPROVAL",
            "Draft", "OREO-SYSTEM-DRAFT");

    /**
     * The element of each blotter's trade rows ({@code elements/pages/trade_portal_page.json}): every blotter has its
     * own row test ID.
     */
    private static final Map<String, String> ROW_ELEMENTS = Map.of(
            "New Today", "trade_portal.all_trades_blotter_row",
            "Validation", "trade_portal.live_trades_blotter_row",
            "Pending Approval", "trade_portal.pending_approval_blotter_row",
            "Draft", "trade_portal.draft_blotter_row");

    private PlaywrightServiceResolver.Context ctx;

    @Before({"@playwright"})
    public void beforeScenario(Scenario scenario) { this.ctx = PlaywrightServiceResolver.from(scenario); }

    /** The ID of blotter {@code name} ({@code Validation} gives {@code BLT-DEFAULT-VALIDATION}). */
    static String blotterId(String name) {
        String id = BLOTTER_IDS.get(name);
        if (id == null) {
            throw new IllegalArgumentException("Unknown blotter '" + name + "'; known: " + new TreeSet<>(BLOTTER_IDS.keySet()));
        }
        return id;
    }

    @Then("^the trade row action menu for '([^']*)' in blotter '([^']*)' contains the event '([^']*)'$")
    public void assertTradeRowActionMenuContainsEvent(String ctxKey, String blotter, String eventName) {
        openActionMenu(ctxKey, blotter);

        // Resolve menu item from element repo — element name = trade_portal.row_action_{eventnamelowercase}
        String elementKey = "trade_portal.row_action_" + eventName.toLowerCase().replaceAll("\\s+", "");
        Locator menuItem = ctx.service().getLocator(elementKey);
        ctx.waitForVisible(menuItem);
        log.info("[TradePortalSteps] Action menu item '{}' (element='{}') confirmed visible for ctx['{}']='{}'.",
                eventName, elementKey, ctxKey, ctx.get(ctxKey));
    }

    /** Opens the trade detail page from the row's View Details action and waits for its trade and risk metrics. */
    @When("^navigate to trade detail and wait for page ready for stored variable '([^']*)'$")
    public void navigateToTradeDetail(String ctxKey) {
        ctx.clickUsingRiskEngineMode("trade_portal.row_action_view_details",
                TradeDetailSteps.openingCalls(ctx.get(ctxKey)));
    }

    /** Opens the trade detail page by double-clicking the trade's row and waits for its trade and risk metrics. */
    @When("^double click to navigate to trade detail and wait for page ready for stored variable '([^']*)' in blotter '([^']*)'$")
    public void doubleClickToViewTradeDetail(String ctxKey, String blotter) {
        String tradeId = ctx.get(ctxKey);
        ctx.doubleClickUsingRiskEngineMode(tradeRow(blotter, tradeId), TradeDetailSteps.openingCalls(tradeId));
    }

    /**
     * Refreshes and waits until blotter {@code blotter} ({@code Validation}, ...) shows the refreshed trades: the
     * request the click sent, its whole body, then its "Refreshing..." gone. The indicator alone could be checked
     * before it appears, the response alone ends before the blotter redraws.
     */
    @When("^refresh trade blotter and wait for blotter '([^']*)' to be ready$")
    public void refreshTradeBlotterAndWaitFor(String blotter) {
        ctx.clickAndWaitForResponse("trade_portal.refresh_btn", TradeApiClient.BLOTTER_TRADES_PATH, "POST");
        ctx.assertEventuallyHidden(ctx.getLocatorWithParam("trade_portal.blotter_view_refreshing_state",
                blotterId(blotter)));
    }

    /** Right-clicks the trade's row in blotter {@code blotter}: its action menu opens. */
    @When("^open action menu of trade stored as '([^']*)' in blotter '([^']*)'$")
    public void openActionMenu(String ctxKey, String blotter) {
        String tradeId = ctx.get(ctxKey);
        ctx.write("Opening the action menu of trade ctx['" + ctxKey + "'] = '" + tradeId + "' in the " + blotter
                + " blotter.");
        Locator row = tradeRow(blotter, tradeId);
        row.scrollIntoViewIfNeeded();
        ctx.waitForVisible(row);
        row.click(new Locator.ClickOptions().setButton(MouseButton.RIGHT));
    }

    /** Ctrl-clicks the trade's row in blotter {@code blotter}; stores its ID as {@code lastBulkSelectedTradeId}. */
    @When("^select trade stored as '([^']*)' in blotter '([^']*)' for bulk action$")
    public void selectTradeForBulkAction(String ctxKey, String blotter) {
        String tradeId = ctx.get(ctxKey);
        Locator row = tradeRow(blotter, tradeId);
        ctx.waitForVisible(row);
        row.scrollIntoViewIfNeeded();
        row.click(new Locator.ClickOptions().setModifiers(List.of(KeyboardModifier.CONTROL)));
        ctx.set("lastBulkSelectedTradeId", tradeId);
    }

    /**
     * Filters blotter {@code blotter} by the trade's ID, in its own Trade ID column, and waits until it shows the row:
     * the steps after it find the row by that ID. Not the portal's search box, which filters no blotter: it shows the
     * trade of exactly that ID in a blotter of its own.
     */
    @When("^search for trade stored as '([^']*)' in blotter '([^']*)'$")
    public void searchForTradeInBlotter(String ctxKey, String blotter) {
        String tradeId = ctx.get(ctxKey);
        ctx.write("Searching for trade ctx['" + ctxKey + "'] = '" + tradeId + "' in the " + blotter + " blotter.");
        ctx.getLocatorWithParam("trade_portal.custom_blotter_container", blotterId(blotter))
                .locator(ctx.service().getLocator("trade_portal.id_filter_btn")).click();
        ctx.innerInput("trade_portal.id_filter_input").fill(tradeId);
        ctx.waitForVisible(tradeRow(blotter, tradeId));
    }

    /**
     * Asserts that cell {@code column} ({@code data-col}: {@code trade.basic.status}, ...) of the trade's row in
     * blotter {@code blotter} eventually shows exactly {@code expected}: a blotter still reloading after an action
     * shows the new value once it has redrawn.
     */
    @Then("^trade stored as '([^']*)' in blotter '([^']*)' has column '([^']*)' as '([^']*)'$")
    public void assertTradeCellText(String ctxKey, String blotter, String column, String expected) {
        assertTradeCell(ctxKey, blotter, column, expected);
    }

    /** As the text step, with the expected value from stored variable {@code expectedCtxKey}. */
    @Then("^trade stored as '([^']*)' in blotter '([^']*)' has column '([^']*)' as stored variable '([^']*)'$")
    public void assertTradeCellTextFromStoredVariable(String ctxKey, String blotter, String column,
                                                      String expectedCtxKey) {
        assertTradeCell(ctxKey, blotter, column, ctx.get(expectedCtxKey));
    }

    /**
     * Asserts that blotter {@code blotterElementName} (with {@code {0}} = stored variable {@code dynamicCtxKey}) shows
     * exactly one header of column {@code colName} ({@code data-col}), waiting for the blotter to draw it.
     */
    @Then("^blotter '([^']*)' with dynamic value from stored variable '([^']*)' contains column '([^']*)'$")
    public void assertBlotterContainsColumn(String blotterElementName, String dynamicCtxKey, String colName) {
        Locator blotter = ctx.getLocatorFromStoredVariable(blotterElementName, dynamicCtxKey);
        log.info("[TradePortalSteps] Asserting Blotter '{}' contains column '{}'", blotter, colName);
        ctx.write(String.format("Blotter '%s' contains column '%s'.", blotterElementName, colName));
        ctx.assertEventuallyCount(ctx.cellOf(blotter, "trade_portal.blotter_header_cell", colName), 1);
    }

    // ── Private helpers ─────────────────────────────────────────────

    /**
     * The row of trade {@code tradeId} in blotter {@code blotter}: the blotter's row whose {@code id} cell shows exactly
     * the ID. Two such rows fail when the row is used.
     */
    private Locator tradeRow(String blotter, String tradeId) {
        return ctx.rowWithCell(rowElement(blotter), "trade_portal.blotter_cell", "id", tradeId);
    }

    private static String rowElement(String blotter) {
        blotterId(blotter);
        String element = ROW_ELEMENTS.get(blotter);
        if (element == null) {
            throw new IllegalArgumentException("The rows of blotter '" + blotter + "' have no element yet: add its row"
                    + " test ID to elements/pages/trade_portal_page.json and to TradePortalSteps.ROW_ELEMENTS");
        }
        return element;
    }

    private void assertTradeCell(String ctxKey, String blotter, String column, String expected) {
        String tradeId = ctx.get(ctxKey);
        ctx.write(String.format("%s blotter, trade '%s': column '%s' is expected to show '%s'", blotter, tradeId,
                column, expected));
        ctx.assertEventuallyText(ctx.cellOf(tradeRow(blotter, tradeId), "trade_portal.blotter_cell", column), expected);
    }
}
