package com.example.module.oreo.config;

import com.example.genie.model.GenieScenario;
import com.example.genie.module.configuration.ConfigurationDescriptor;
import com.example.module.oreo.OreoModule;
import cucumber.api.Scenario;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

/**
 * The configured modes of a scenario: the {@link OreoModuleConfiguration} value and what overrides it. A bad risk
 * engine mode fails the scenario; a bad trace mode only warns, as tracing must not affect the test result.
 */
public final class OreoConfigurationResolver {

    private static final Logger log = LoggerFactory.getLogger(OreoConfigurationResolver.class);
    private static final String RISK_ENGINE_MODE_ATTRIBUTE = "risk.engine.mode";
    private static final String TRACE_MODE_PROPERTY = "playwright.trace.mode";
    private static final String TRACE_ENABLED_PROPERTY = "playwright.trace.enabled";

    private OreoConfigurationResolver() {
    }

    /**
     * The risk engine mode of {@code call}, the last part of a risk call's path ({@code calculate-risk}): the first
     * one set of the case's data for this call ({@code risk.engine.mode.<call>}) and for all its calls
     * ({@code risk.engine.mode}), then the configuration's for this call and for all calls.
     */
    public static OreoModuleConfiguration.RiskEngineMode riskEngineMode(GenieScenario scenario, String call) {
        OreoModuleConfiguration configuration = configuration(scenario);
        ConfigurationDescriptor<String> configuredForCall = configuration.RISK_CALL_MODES.get(call);
        String mode = scenario.getAttribute(RISK_ENGINE_MODE_ATTRIBUTE + "." + call);
        if (blank(mode)) mode = scenario.getAttribute(RISK_ENGINE_MODE_ATTRIBUTE);
        if (blank(mode) && configuredForCall != null) mode = configuredForCall.getValue();
        if (blank(mode)) return configuration.RISK_ENGINE_MODE.getValue();
        try {
            return OreoModuleConfiguration.RiskEngineMode.valueOf(mode.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unsupported " + RISK_ENGINE_MODE_ATTRIBUTE + " value '" + mode
                    + "' for " + call + ". Expected one of: MOCK, REAL.", e);
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    /** The configuration Genie loaded for the run: genie.properties, overridden by the environment file. */
    public static OreoModuleConfiguration configuration(GenieScenario scenario) {
        OreoModule module = scenario.getRuntime().getModule(OreoModule.class);
        if (module == null) {
            throw new IllegalStateException("OreoModule is not active in the current Genie runtime");
        }
        return module.getConfiguration();
    }

    /**
     * The trace mode: the JVM property {@code playwright.trace.mode}, else {@code playwright.trace.enabled}, else the
     * configured one, else retain-on-failure.
     */
    public static OreoModuleConfiguration.TraceMode traceMode(Scenario scenario) {
        String modeOverride = System.getProperty(TRACE_MODE_PROPERTY);
        if (modeOverride != null && !modeOverride.isBlank()) {
            try {
                return OreoModuleConfiguration.TraceMode.valueOf(
                        modeOverride.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
            } catch (IllegalArgumentException e) {
                log.warn("[OreoConfigurationResolver] Invalid {}='{}'. Using retain-on-failure.",
                        TRACE_MODE_PROPERTY, modeOverride);
                return OreoModuleConfiguration.TraceMode.RETAIN_ON_FAILURE;
            }
        }

        String enabledOverride = System.getProperty(TRACE_ENABLED_PROPERTY);
        if (enabledOverride != null && !enabledOverride.isBlank()) {
            return Boolean.parseBoolean(enabledOverride)
                    ? OreoModuleConfiguration.TraceMode.ON
                    : OreoModuleConfiguration.TraceMode.OFF;
        }

        try {
            OreoModule module = ((GenieScenario) scenario).getRuntime().getModule(OreoModule.class);
            if (module != null) {
                OreoModuleConfiguration.TraceMode configuredMode =
                        module.getConfiguration().PLAYWRIGHT_TRACE_MODE.getValue();
                if (configuredMode != null) {
                    return configuredMode;
                }
            }
        } catch (RuntimeException e) {
            log.warn("[OreoConfigurationResolver] Could not read oreo.playwright.trace.mode: {}",
                    e.getMessage());
        }
        return OreoModuleConfiguration.TraceMode.RETAIN_ON_FAILURE;
    }
}
