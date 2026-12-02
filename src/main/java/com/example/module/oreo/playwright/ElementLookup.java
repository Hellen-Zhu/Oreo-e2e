package com.example.module.oreo.playwright;

import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.example.genie.module.playwright.core.PlaywrightElementRepository;
import com.example.genie.module.playwright.core.PlaywrightLocatorWrapper;
import com.example.genie.module.playwright.core.PlaywrightService;

import java.lang.reflect.Field;

/** Reads Genie's element repository, which has no public accessor: reflection on it stays in this class. */
final class ElementLookup {

    /** How the value of an element whose test ID is not known yet starts. */
    static final String PLACEHOLDER = "TODO ";

    private final PlaywrightService service;

    ElementLookup(PlaywrightService service) {
        this.service = service;
    }

    Locator getLocatorWithParam(String name, String value) {
        try {
            PlaywrightElementRepository repo = elementRepository();

            Field frameCtxField = PlaywrightService.class.getDeclaredField("pageFrameContexts");
            frameCtxField.setAccessible(true);
            // [shown in the photo as "/unchecked/"]
            java.util.Map<Page, Frame> pageFrameContexts = (java.util.Map<Page, Frame>) frameCtxField.get(service);

            Page currentPage = service.getPage();
            Frame currentFrame = pageFrameContexts.get(currentPage);

            PlaywrightLocatorWrapper wrapper = repo.lookup(name);
            PlaywrightLocatorWrapper resolved = new PlaywrightLocatorWrapper(
                    wrapper.getFindBy(), wrapper.getValue().replace("{0}", value));
            return resolved.getLocator(currentPage, currentFrame);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("getLocatorWithParam failed for: " + name, e);
        }
    }

    /**
     * Fails when element {@code name}'s locator is still a placeholder: a value starting with {@link #PLACEHOLDER}
     * ({@code TODO Risk Portfolio combobox}), an element added before its test ID was known.
     *
     * @throws IllegalStateException naming the element and its placeholder
     */
    void requireTestId(String name) {
        String value;
        try {
            value = elementRepository().lookup(name).getValue();
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Element lookup failed for: " + name, e);
        }
        if (value != null && value.startsWith(PLACEHOLDER)) {
            throw new IllegalStateException("Element '" + name + "' has no test ID yet: its value in the element"
                    + " repository (src/test/resources/elements) is the placeholder '" + value + "'");
        }
    }

    /** The CSS selector of an element found by test id: {@code [data-testid="<value>"]}. */
    String testIdSelector(String name) {
        PlaywrightLocatorWrapper element;
        try {
            element = elementRepository().lookup(name);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Element lookup failed for: " + name, e);
        }
        if (!String.valueOf(element.getFindBy()).replaceAll("[^A-Za-z]", "").equalsIgnoreCase("testId")) {
            throw new IllegalStateException(
                    "Element '" + name + "' must be found by testId, but is found by " + element.getFindBy());
        }
        return "[data-testid=\"" + element.getValue().replace("\\", "\\\\").replace("\"", "\\\"") + "\"]";
    }

    /**
     * The row of {@code rowKey} whose cell {@code cellKey} (with {@code {0}} = {@code column}) shows exactly
     * {@code text}: a trade by its full ID, not by its position. A suffixed ID ({@code ...-ALLOC-1}) does not
     * match; two matching rows fail when the row is used.
     */
    Locator rowWithCell(String rowKey, String cellKey, String column, String text) {
        Locator cell = getLocatorWithParam(cellKey, column)
                .getByText(text, new Locator.GetByTextOptions().setExact(true));
        return service.getLocator(rowKey).filter(new Locator.FilterOptions().setHas(cell));
    }

    /** The cell {@code cellKey} (with {@code {0}} = {@code column}) inside {@code row}. */
    Locator cellOf(Locator row, String cellKey, String column) {
        return row.locator(getLocatorWithParam(cellKey, column));
    }

    private PlaywrightElementRepository elementRepository() throws ReflectiveOperationException {
        Field repoField = PlaywrightService.class.getDeclaredField("playwrightElementRepository");
        repoField.setAccessible(true);
        return (PlaywrightElementRepository) repoField.get(service);
    }
}
