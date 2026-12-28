package com.example.module.oreo.glue.ui;

import com.example.module.oreo.utils.DateUtil;
import com.example.module.oreo.playwright.PlaywrightServiceResolver;
import cucumber.api.Scenario;
import cucumber.api.java.Before;
import cucumber.api.java.en.Given;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CommonHelpers {

    private static final Logger log = LoggerFactory.getLogger(CommonHelpers.class);

    private PlaywrightServiceResolver.Context ctx;

    @Before({"@playwright"})
    public void beforeScenario(Scenario scenario) { this.ctx = PlaywrightServiceResolver.from(scenario); }

    @Given("^a dynamic timestamp with prefix '([^']*)' is generated and stored as '([^']*)'$")
    public void generatePrefixedTimestamp(String prefix, String key) {
        String ts = DateUtil.format(DateUtil.now(), "MMddHHmmss");
        String value = prefix + "-" + ts;
        ctx.set(key, value);

        ctx.write("Stored '" + key + "' as '" + value + "'.");
        log.info("[CommonHelpers] Stored ctx['{}']='{}' using prefix='{}' and pattern='MMddHHmmss'",
                key, value, prefix);
    }
}
