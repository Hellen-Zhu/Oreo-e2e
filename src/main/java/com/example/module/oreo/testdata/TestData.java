package com.example.module.oreo.testdata;

import java.time.Instant;
import java.util.List;

/**
 * Test data of a case and setup payloads, read from {@code data/} on the classpath.
 *
 * <ul>
 *   <li>{@code data/<api|ui>/common.json}: shared blocks, used by name ({@code "use"}); in {@code api/}, the
 *       {@code sharedSources} of the shared response parts;</li>
 *   <li>{@code data/<api|ui>/<event>.json}: {@code defaults}, {@code byProduct}, {@code cases} (rows);</li>
 *   <li>{@code data/setup/<name>.json}: one payload per file ({@code request} / {@code response}, {@code extends}).</li>
 * </ul>
 *
 * Layers of a case, each optional: defaults, byProduct[P], the case's row, the row's byProduct[P].
 */
public final class TestData {

    private static final TestDataRepository DEFAULT = new TestDataRepository("data/");

    private TestData() {}

    /** The merged data of a case; a case without a row runs on the defaults, a case without an event file has none. */
    public static CaseData forCase(String caseId) {
        return DEFAULT.forCase(caseId);
    }

    /** The events the shared response parts are taken from first ({@code sharedSources} of {@code api/common.json}). */
    public static List<String> sharedSources() {
        return DEFAULT.sharedSources("api");
    }

    /** The setup payload {@code data/setup/<name>.json}. */
    public static SetupData setup(String name) {
        return DEFAULT.setup(name);
    }

    /**
     * The trade a precondition books: setup {@code name} for composition {@code product}, the request of
     * {@code tradeSetup} for that product over it ({@link CaseData#tradeSetup()}; {@code null}: none).
     */
    public static SetupData trade(String name, String product, String tradeSetup) {
        SetupData trade = setup(name).forProduct(product);
        return tradeSetup == null ? trade : trade.with(setup(tradeSetup).forProduct(product));
    }

    /**
     * The text a request gives where the ID of the trade it is sent on goes ({@code "tradeId": "${tradeId}"}), alone
     * or in a longer text: the data cannot know the trade, so what sends the request fills it in
     * ({@link #withTradeId}).
     */
    public static final String TRADE_ID = DataPlaceholders.TRADE_ID;

    /**
     * {@code requestJson} with every {@link #TRADE_ID} replaced by {@code tradeId}, the trade it is sent on;
     * {@code requestJson} itself when it gives none.
     *
     * @throws IllegalArgumentException when it gives one and {@code tradeId} is blank
     */
    public static String withTradeId(String requestJson, String tradeId) {
        if (requestJson == null || !requestJson.contains(TRADE_ID)) return requestJson;
        if (tradeId == null || tradeId.isBlank()) {
            throw new IllegalArgumentException("[TestData] the request gives " + TRADE_ID + " and no trade ID was given");
        }
        return Json.compact(DataPlaceholders.withTradeId(Json.parse(requestJson), tradeId));
    }

    /**
     * Fixes the moment {@code T} stands for in the data's {@code ${date:...}} and {@code ${datetime:...}} until the
     * next call; {@code null}: the moment of each read. The scenario hook fixes the scenario's start, so every read of
     * its data, when a request is sent or when a response is compared with it, gives the same date and time.
     */
    public static void fixNow(Instant now) {
        DataPlaceholders.fixNow(now);
    }
}
