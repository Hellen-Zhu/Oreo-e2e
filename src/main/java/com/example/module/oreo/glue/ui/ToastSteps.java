package com.example.module.oreo.glue.ui;

import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import com.example.module.oreo.playwright.ToastRecorder;
import com.microsoft.playwright.Locator;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.Then;
import cucumber.api.java.en.When;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

public class ToastSteps {

    private static final Logger log = LoggerFactory.getLogger(ToastSteps.class);
    private static final String JSON_UNIT_REGEX_PREFIX = "${json-unit.regex}";
    private static final long POLL_INTERVAL_MILLIS = 200L;
    /** Scenario variable: {@code true} when the trade was refreshed after the last approval, for want of an ACK. */
    private static final String STELLA_REFRESHED = "stella.refreshed";

    private PlaywrightServiceResolver.Context ctx;

    @Before({"@playwright"})
    public void beforeScenario(Scenario scenario) { this.ctx = PlaywrightServiceResolver.from(scenario); }

    /**
     * Starts recording toasts before the first step ({@link ToastRecorder}); order 20000 runs after the hooks with
     * the default order. Without a page yet, recording starts at the first toast assertion instead.
     */
    @Before(value = "@playwright", order = 20000)
    public void startRecordingToasts() {
        try {
            ctx.toastRecorder();
        } catch (RuntimeException e) {
            log.warn("[ToastSteps] toast recording not started before the first step: {}", e.toString());
            ctx.write("[toast] recording not started before the first step (" + e
                    + "); it starts at the first toast assertion");
        }
    }

    @Then("^assert toast notification with type '([^']*)' and message '([^']*)'$")
    public void assertToastNotificationWithTypeAndMessage(String expectedType, String expectedMessage) {
        assertToastField(expectedType, expectedMessage, ToastRecorder.Toast::description, "description");
    }

    @Then("^assert toast notification with type '([^']*)' and message from stored variable '([^']*)'$")
    public void assertToastNotificationWithTypeAndMessageFromStoredVariable(String expectedType, String messageVarName) {
        String expectedMessage = ctx.get(messageVarName);
        if (expectedMessage == null || expectedMessage.isBlank()) {
            throw new AssertionError(
                    "[ToastSteps] stored variable '" + messageVarName
                            + "' is null/blank — cannot assert toast notification description.");
        }
        assertToastField(expectedType, expectedMessage, ToastRecorder.Toast::description, "description");
    }

    @Then("^assert toast notification with type '([^']*)' and title as '([^']*)'$")
    public void assertToastNotificationWithTypeAndTitle(String expectedType, String expectedTitle) {
        assertToastField(expectedType, expectedTitle, ToastRecorder.Toast::title, "title");
    }

    @Then("^assert toast notification with type '([^']*)' and title from stored variable '([^']*)'$")
    public void assertToastNotificationWithTypeAndTitleFromStoredVariable(String expectedType, String titleVarName) {
        String expectedTitle = ctx.get(titleVarName);
        if (expectedTitle == null || expectedTitle.isBlank()) {
            throw new AssertionError(
                    "[ToastSteps] stored variable '" + titleVarName
                            + "' is null/blank — cannot assert toast notification title.");
        }
        assertToastField(expectedType, expectedTitle, ToastRecorder.Toast::title, "title");
    }

    /**
     * Waits up to the Playwright timeout for what the page says about an approval's booking in Stella:
     * <ul>
     *   <li>the success toast {@code Stella ACK}: left to {@link #assertStellaAcknowledgedUnlessRefreshed}</li>
     *   <li>the dialog {@code Stella status unconfirmed}: no ACK or NACK within the page's own time. Not an outcome
     *       to check: refreshes the trade once, by the dialog's link, and says so in the report. Once the trade's
     *       status changed, the page closes the dialog and shows the trade's details with it. The status, which the
     *       case asserts next, tells whether the approval took effect</li>
     *   <li>neither (a NACK, say): fails with the toasts shown</li>
     * </ul>
     */
    @When("^wait for the Stella acknowledgement, or refresh the trade if it stays unconfirmed$")
    public void waitForStellaAcknowledgement() {
        // Every stage of the dialog has the same test ID; only the unconfirmed one links to the Notification Center.
        Locator unconfirmed = ctx.service().getLocator("stella_progress.notification_center_btn");
        boolean acknowledged = awaitToast("success", "Stella ACK", ToastRecorder.Toast::title, "title", false,
                unconfirmed);
        ctx.set(STELLA_REFRESHED, String.valueOf(!acknowledged));
        if (!acknowledged) {
            ctx.write("[stella] no ACK or NACK within the page's time ('Stella status unconfirmed'): refreshing the trade");
            log.warn("[ToastSteps] Stella status unconfirmed: refreshing the trade");
            ctx.service().getLocator("stella_progress.refresh_trade_link").click();
            ctx.assertEventuallyHidden(unconfirmed);
        }
    }

    /**
     * Asserts the success toast {@code Stella ACK}. Checks nothing when {@link #waitForStellaAcknowledgement} refreshed
     * the trade instead, and says so in the report: the trade's status, which the case asserts next, decides.
     */
    @Then("^assert that Stella acknowledged the approval, unless the trade was refreshed instead$")
    public void assertStellaAcknowledgedUnlessRefreshed() {
        if ("true".equals(ctx.find(STELLA_REFRESHED))) {
            ctx.write("[stella] no ACK to check: the trade was refreshed instead, its status decides");
            return;
        }
        assertToastField("success", "Stella ACK", ToastRecorder.Toast::title, "title");
    }

    /**
     * Passes when a toast with that type and field was shown in this scenario, before or during this step, and no
     * earlier assertion took it ({@link ToastRecorder}): the toast need not be on screen any more. Waits up to the
     * Playwright timeout for it. A toast with the expected field but another type fails at once.
     */
    private void assertToastField(String expectedType, String expectedValue,
                                  Function<ToastRecorder.Toast, String> field, String fieldName) {
        awaitToast(expectedType, expectedValue, field, fieldName, true, null);
    }

    /**
     * Waits up to the Playwright timeout for a toast with that type and field that no assertion took yet.
     * {@code take}: the toast answers this step and no later one ({@link ToastRecorder#take}); otherwise it stays for
     * the assertion that checks it ({@link ToastRecorder#find}). Returns true with the toast, false when
     * {@code instead} (null: nothing) is visible first.
     */
    private boolean awaitToast(String expectedType, String expectedValue, Function<ToastRecorder.Toast, String> field,
                               String fieldName, boolean take, Locator instead) {
        ToastRecorder recorder = ctx.toastRecorder();
        Predicate<ToastRecorder.Toast> fieldMatches =
                toast -> messageMatches(normalizeWhitespace(field.apply(toast)), expectedValue);
        Predicate<ToastRecorder.Toast> toastMatches = fieldMatches.and(toast -> toast.type().contains(expectedType));
        String expected = "type='" + expectedType + "' and " + fieldName + " containing '" + expectedValue + "'";

        long start = System.currentTimeMillis();
        long deadline = start + ctx.timeoutMillis();
        while (true) {
            Optional<ToastRecorder.Toast> matched = take ? recorder.take(toastMatches) : recorder.find(toastMatches);
            if (matched.isPresent()) {
                ctx.write("[toast] " + (take ? "matched" : "shown") + " toast: " + matched.get());
                log.info("[ToastSteps] {} toast with {} after {} ms: {}", take ? "matched" : "shown", expected,
                        System.currentTimeMillis() - start, matched.get());
                return true;
            }
            if (instead != null && instead.isVisible()) {
                return false;
            }

            // Not just fieldMatches: the expected toast may have come since the look above, while isVisible ran
            Optional<ToastRecorder.Toast> otherType = recorder.find(fieldMatches.and(toastMatches.negate()));
            if (otherType.isPresent()) {
                throw new AssertionError(
                        "[ToastSteps] Found toast containing expected " + fieldName + ", but type mismatch."
                                + " expectedType='" + expectedType + "', actualType='" + otherType.get().type()
                                + "', toast: " + otherType.get());
            }

            if (System.currentTimeMillis() >= deadline) {
                break;
            }
            // Not Thread.sleep: Playwright delivers the recorder's reports only while a Playwright call runs
            ctx.service().getPage().waitForTimeout(POLL_INTERVAL_MILLIS);
        }

        throw new AssertionError(
                "[ToastSteps] No toast with " + expected + " was shown in this scenario (waited from "
                        + ToastRecorder.time(start) + " to " + ToastRecorder.time(System.currentTimeMillis())
                        + "). Toasts recorded in this scenario: " + recorder.describe());
    }

    private boolean messageMatches(String actualMessage, String expectedMessage) {
        if (expectedMessage.startsWith(JSON_UNIT_REGEX_PREFIX)) {
            String regex = normalizeWhitespace(expectedMessage.substring(JSON_UNIT_REGEX_PREFIX.length()));
            return Pattern.compile(regex).matcher(actualMessage).find();
        }

        String normalizedExpected = normalizeWhitespace(expectedMessage);
        return actualMessage.contains(normalizedExpected);
    }

    private String normalizeWhitespace(String value) {
        return value == null ? null : value.replaceAll("\\s+", " ").trim();
    }
}
