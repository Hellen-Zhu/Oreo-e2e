package com.example.module.oreo.glue.ui;

import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.testdata.Json;
import com.example.module.oreo.utils.TradeApiClient;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.Given;

import java.util.LinkedHashMap;
import java.util.Map;

public class LoginSteps {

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
        ctx.innerInput("login.email").fill(id);
        ctx.innerInput("login.password").fill(user.password());
        ctx.clickAndWaitForResponse("login.submit", TradeApiClient.BLOTTER_TRADES_PATH, "POST");
        ctx.write("Signed in as " + user.role() + " (" + id + ")");
    }

    /**
     * Signs in as a {@link TestUser} role without filling in the login page. The portal's legacy sign-in
     * ({@code fx-auth-mode=legacy}) is the user held in local storage, which belongs to the portal's address: it is
     * written once, on a blank page answered in the portal's place, then the portal opens signed in. Never by an init
     * script, which runs on every page load and would sign the user in again after a logout.
     * The preferences come from the server: a role that needs the defaults gets them before it signs in
     * ({@code atomic preferences of '<role>' are set to application defaults}).
     * For a scenario's first sign-in; the next user signs in after a logout, on the login page
     * ({@code login through the login page as '<role>'}).
     *
     * <pre>Given page login signs in as 'maker' through the browser storage</pre>
     */
    @Given("^page login signs in as '([^']*)' through the browser storage$")
    public void signInThroughBrowserStorage(String role) {
        TestUser user = TestUser.of(role);
        String id = user.id();
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("fx-auth-mode", "legacy");
        entries.put("fx-auth-session-version", "1");
        entries.put("fx-portal-user", Json.compact(Json.MAPPER.createObjectNode()
                .put("email", id).put("name", user.role())));
        Page page = ctx.service().getPage();
        page.route("**/*", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("")),
                new Page.RouteOptions().setTimes(1));
        ctx.navigateToPath("/");
        page.evaluate("entries => {"
                + " for (const key of Object.keys(entries)) window.localStorage.setItem(key, entries[key]); }", entries);
        ctx.navigateToPath("/");
        ctx.write("Signed in as " + user.role() + " (" + id + ") through the browser storage");
    }
}
