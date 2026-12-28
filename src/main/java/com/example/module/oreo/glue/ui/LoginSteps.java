package com.example.module.oreo.glue.ui;

import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.utils.TradeApiClient;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import com.microsoft.playwright.Page;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.Given;

import java.util.EnumMap;
import java.util.Map;

public class LoginSteps {

    /** The local storage each role's first login left, for its later sign-ins in this JVM. */
    private static final Map<TestUser, Object> SESSIONS = new EnumMap<>(TestUser.class);

    private PlaywrightServiceResolver.Context ctx;

    @Before({"@playwright"})
    public void beforeScenario(Scenario scenario) { this.ctx = PlaywrightServiceResolver.from(scenario); }

    /**
     * Signs in on the open login page as a {@link TestUser} role. Java, not a snippet, so that the password comes from
     * the configuration and never appears in a step, the report or the log.
     *
     * <pre>And page login signs in as 'checker'</pre>
     */
    @Given("^page login signs in as '([^']*)'$")
    public void signInAs(String role) {
        TestUser user = TestUser.of(role);
        String id = user.id();
        ctx.innerInput("login.psid").fill(id);
        ctx.innerInput("login.password").fill(user.password());
        ctx.clickAndWaitForResponse("login.submit", TradeApiClient.BLOTTER_TRADES_PATH, "POST");
        ctx.write("Signed in as " + user.role() + " (" + id + ")");
    }

    /**
     * Signs in as a {@link TestUser} role from the open login page. The first time in this JVM (Genie runs each feature
     * in its own) it is a real login, and the local storage it leaves is kept: the portal holds the signed-in user
     * there. The role's later sign-ins write that storage once and open the trades page signed in. Never by an init
     * script, which runs on every page load and would sign the user in again after a logout.
     * The login page is open already: at the start of a scenario Genie has opened the portal with the browser, and a
     * logout ends there. The storage belongs to the portal's address, so it is written on that page.
     * The preferences come from the server: a role that needs the defaults gets them before it signs in
     * ({@code atomic preferences of '<role>' are set to application defaults}).
     *
     * <pre>Given page login signs in as 'maker' or reuses the session of an earlier login</pre>
     */
    @Given("^page login signs in as '([^']*)' or reuses the session of an earlier login$")
    public void signInOrReuseSession(String role) {
        TestUser user = TestUser.of(role);
        Page page = ctx.service().getPage();
        ctx.waitForVisible(ctx.service().getLocator("login.psid"));
        Object session = SESSIONS.get(user);
        if (session == null) {
            signInAs(role);
            SESSIONS.put(user, page.evaluate("() => Object.entries(window.localStorage)"));
            return;
        }
        page.evaluate("entries => { for (const [key, value] of entries) window.localStorage.setItem(key, value); }",
                session);
        ctx.navigateToPath("/trades");
        ctx.write("Signed in as " + user.role() + " (" + user.id() + ") with the session of an earlier login");
    }
}
