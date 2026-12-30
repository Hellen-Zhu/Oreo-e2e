package com.example.module.oreo.playwright;

import com.example.genie.module.playwright.core.PlaywrightService;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.function.LongSupplier;

/** Operates the elements that need more than a plain click or fill. */
final class ElementActions {

    /** What takes a component's value: its part "input"; a number input's has no part, only a {@code mode}. */
    private static final String INNER_INPUT =
            "input[part='input'], textarea[part='input'], input[mode='digit'], input[mode='number']";
    /** What holds the state of a switch, checkbox or radio component: its input, or an element with the ARIA role. */
    private static final String CHECKABLE =
            "input[type='checkbox'], input[type='radio'], [role='switch'], [role='checkbox'], [role='radio']";

    private final PlaywrightService service;
    private final LongSupplier timeoutMillis;

    ElementActions(PlaywrightService service, LongSupplier timeoutMillis) {
        this.service = service;
        this.timeoutMillis = timeoutMillis;
    }

    /** The input or textarea inside a UI component, which is what takes the value. */
    static Locator innerInput(Locator element) {
        return element.locator(INNER_INPUT);
    }

    void waitForVisible(Locator element) {
        element.waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE)
                .setTimeout(timeoutMillis.getAsLong()));
    }

    /**
     * Fills a React-controlled {@code <input type="date">} via {@code pressSequentially} and
     * a dispatched native {@code change} event, so React's synthetic onChange fires and any
     * {@code hasChanges} state becomes true. Use this instead of {@code locator.fill()} for
     * date inputs — {@code fill()} throws {@code Malformed value} at the Playwright layer
     * because Playwright validates the value format against the input type before writing it.
     *
     * @param elementKey element repository key of the date input
     * @param value      date string to type (format must match the input's expected format)
     */
    void fillDateInput(String elementKey, String value) {
        fillDateInput(service.getLocator(elementKey), value);
    }

    /** {@link #fillDateInput(String, String)} on {@code input}, a date input found otherwise (a row's, a tag's). */
    void fillDateInput(Locator input, String value) {
        waitForVisible(input);
        Boolean disabled = (Boolean) input.evaluate("el => !!el.disabled");
        if (Boolean.TRUE.equals(disabled)) {
            throw new IllegalStateException("Element is disabled (read-only state).");
        }
        input.evaluate(
                "(el, v) => {" +
                        "el.value = v;" +
                        "el.dispatchEvent(new CustomEvent('ui-change', {" +
                        "detail: { value: v }, bubbles: true, composed: true" +
                        "}));" +
                        "}",
                value
        );
    }

    /**
     * Picks {@code date} ({@code yyyy-MM-dd}) in the calendar {@code <field>_btn} opens: goes from the month it shows
     * ({@code <field>_shown_month}, {@code yyyy-MM}) to the date's with {@code <field>_previous_month_btn} or
     * {@code <field>_next_month_btn}, then clicks {@code day}, the date's button. A disabled day fails.
     */
    void pickDate(String field, String date, Locator day) {
        service.getLocator(field + "_btn").click();
        YearMonth shown = YearMonth.parse(text(service.getLocator(field + "_shown_month")));
        long months = shown.until(YearMonth.from(LocalDate.parse(date)), ChronoUnit.MONTHS);
        Locator monthButton = service.getLocator(field + (months < 0 ? "_previous_month_btn" : "_next_month_btn"));
        for (long i = Math.abs(months); i > 0; i--) {
            monthButton.click();
        }
        day.click();
    }

    /** Clicks the option whose visible text is exactly {@code name}. */
    void clickOption(String name) { clickOption(name, true); }

    /** Clicks the option whose visible text contains {@code text}, e.g. a marketer's ID after the name. */
    void clickOptionContaining(String text) { clickOption(text, false); }

    private void clickOption(String name, boolean exact) {
        // UI WebKit: ui-dropdown-input renders sl-menu-item elements inside its shadow DOM.
        // ui-dropdown-option elements exist in light DOM but have zero bounding rect and
        // cannot be clicked directly. We must traverse the shadow DOM to find sl-menu-item.
        // An option with a checkbox (a dropdown that takes several) has the role menuitemcheckbox.
        Page.GetByRoleOptions named = new Page.GetByRoleOptions().setName(name).setExact(exact);
        Locator option = service.getPage().getByRole(AriaRole.MENUITEM, named)
                .or(service.getPage().getByRole(AriaRole.MENUITEMCHECKBOX, named));

        waitForVisible(option);
        option.click();
    }

    /**
     * Turns the switch, checkbox or radio {@code elementKey} on ({@code checked}) or off (a radio only on): clicks it
     * when its state is the other one, then waits until the state is {@code checked}. The state is read from the
     * component's own input or {@code role} element ({@link #CHECKABLE}), else from the element itself; Playwright
     * fails when that has no checked state (not a checkbox, a radio or an element with such a role).
     */
    void setChecked(String elementKey, boolean checked) {
        Locator element = service.getLocator(elementKey);
        waitForVisible(element);
        Locator inner = element.locator(CHECKABLE);
        Locator state = inner.count() > 0 ? inner.first() : element;
        if (state.isChecked() != checked) {
            element.click();
        }
        PlaywrightAssertions.assertThat(state).isChecked(new LocatorAssertions.IsCheckedOptions()
                .setChecked(checked).setTimeout(timeoutMillis.getAsLong()));
    }

    /** The trimmed visible text of {@code element}. */
    String text(Locator element) {
        return element.innerText(new Locator.InnerTextOptions().setTimeout(timeoutMillis.getAsLong())).trim();
    }
}
