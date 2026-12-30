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
import com.example.module.oreo.playwright.PlaywrightServiceResolver;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The trade portal's search and blotters. A step names its blotter ({@code 'Search Results'}, {@code 'Validation'}, ...);
 * the trade is the row of that blotter's row element whose {@code id} cell shows exactly its ID.
 */
public class TradePortalSteps {

    private static final Logger log = LoggerFactory.getLogger(TradePortalSteps.class);

    /**
     * The blotters a step names and their blotter IDs. A trade is looked for in the {@link #SEARCH_RESULTS}, whatever
     * blotter shows it (docs/standards/bdd-feature-implementation-standards.md, 3.1); these are for a step about a
     * blotter itself. A new one is one entry here and one in {@link #ROW_ELEMENTS}.
     */
    private static final Map<String, String> BLOTTER_IDS = Map.of(
            "New Today", "BLT-DEFAULT-NEW-TODAY",
            "Validation", "BLT-DEFAULT-VALIDATION",
            "Pending Approval", "OREO-SYSTEM-PENDING-APPROVAL",
            "Draft", "OREO-SYSTEM-DRAFT");

    /** The blotter in which the portal's search shows the trade it found; it has no fixed blotter ID. */
    private static final String SEARCH_RESULTS = "Search Results";

    /**
     * The element of each blotter's trade rows ({@code elements/pages/trade_portal_page.json}): every blotter has its
     * own row test ID.
     */
    private static final Map<String, String> ROW_ELEMENTS = Map.of(
            SEARCH_RESULTS, "trade_portal.search_results_row",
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
     * Searches the trade by its exact ID in the portal's search box and waits for its row in the Search Results blotter.
     * Emptied first: the same ID searched again, after an action, is a new search.
     */
    @When("^search for trade stored as '([^']*)'$")
    public void searchForTrade(String ctxKey) {
        String tradeId = ctx.get(ctxKey);
        ctx.write("Searching for trade ctx['" + ctxKey + "'] = '" + tradeId + "'.");
        Locator input = ctx.innerInput("trade_portal.search_input");
        input.clear();
        input.fill(tradeId);
        input.press("Enter");
        ctx.waitForVisible(tradeRow(SEARCH_RESULTS, tradeId));
    }

    /**
     * Filters blotter {@code blotter} by the trade's exact ID, as a user does: opens the filter of its Trade ID column,
     * types the ID and picks it from the list. The list holds the trades the blotter has loaded, so its rows are awaited
     * first. Waits until the blotter shows this trade alone.
     */
    @When("^filter blotter '([^']*)' by trade stored as '([^']*)'$")
    public void filterBlotterByTrade(String blotter, String ctxKey) {
        String tradeId = ctx.get(ctxKey);
        ctx.write("Filtering the " + blotter + " blotter by trade ctx['" + ctxKey + "'] = '" + tradeId + "'.");
        Locator rows = ctx.service().getLocator(rowElement(blotter));
        ctx.waitForVisible(rows.first());
        ctx.getLocatorWithParam("trade_portal.custom_blotter_container", blotterId(blotter))
                .locator(ctx.getLocatorWithParam("trade_portal.blotter_column_filter_btn", "id")).click();
        ctx.innerInput(ctx.getLocatorWithParam("trade_portal.blotter_column_filter_select", "id")).fill(tradeId);
        ctx.clickOption(tradeId);
        ctx.assertEventuallyCount(rows, 1);
        ctx.waitForVisible(tradeRow(blotter, tradeId));
    }

    /** Asserts that blotter {@code blotter} eventually has no row of the trade: once it reloaded after an action. */
    @Then("^trade stored as '([^']*)' is not in blotter '([^']*)'$")
    public void assertTradeNotInBlotter(String ctxKey, String blotter) {
        String tradeId = ctx.get(ctxKey);
        ctx.write(blotter + " blotter: no row of trade '" + tradeId + "' is expected");
        ctx.assertEventuallyCount(tradeRow(blotter, tradeId), 0);
    }

    /**
     * Asserts that cell {@code column} ({@code data-col}: {@code trade.basic.physicalStatus}, ...) of the trade's row
     * in blotter {@code blotter} eventually shows exactly {@code expected}: a blotter still reloading after an action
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
