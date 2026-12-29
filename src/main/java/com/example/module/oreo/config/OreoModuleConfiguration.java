package com.example.module.oreo.config;

import com.example.genie.module.GenieModule;
import com.example.genie.module.configuration.BaseGenieModuleConfiguration;
import com.example.genie.module.configuration.ConfigurationDescriptor;
import com.example.genie.module.configuration.DefaultConfigurationDescriptor;
import com.example.genie.type.ValueConverter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class OreoModuleConfiguration extends BaseGenieModuleConfiguration {

    /** The risk calls of the UI, each named by the last part of its path: what {@link #RISK_CALL_MODES} configures. */
    private static final List<String> RISK_CALLS = List.of("calculate-risk-for-new", "calculate-risk",
            "calculate-partial-novation-risk", "calculate-allocation-risk", "target-gain", "risk-metrics");

    public final ConfigurationDescriptor<RiskEngineMode> RISK_ENGINE_MODE = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "risk.engine.mode",
            RiskEngineMode.REAL,
            "Risk engine mode. Use MOCK to call mock APIs.",
            ValueConverter.createEnum(RiskEngineMode.class)
    );

    /** By risk call, its own mode ({@code risk.engine.mode.<call>}); empty: {@link #RISK_ENGINE_MODE}. */
    public final Map<String, ConfigurationDescriptor<String>> RISK_CALL_MODES = new LinkedHashMap<>();

    public final ConfigurationDescriptor<TraceMode> PLAYWRIGHT_TRACE_MODE = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "playwright.trace.mode",
            TraceMode.RETAIN_ON_FAILURE,
            "Playwright trace mode. Use ON, OFF, or RETAIN_ON_FAILURE.",
            ValueConverter.createEnum(TraceMode.class)
    );

    public final ConfigurationDescriptor<String> MAKER_ID = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "user.maker.id",
            "",
            "Account of the maker test user (as OREO knows it): its X-User-Id and UI login.",
            ValueConverter.STRING
    );

    public final ConfigurationDescriptor<String> CHECKER_ID = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "user.checker.id",
            "",
            "Account of the checker test user (as OREO knows it): its X-User-Id and UI login.",
            ValueConverter.STRING
    );

    public final ConfigurationDescriptor<String> ADMIN_ID = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "user.admin.id",
            "",
            "Account of the admin test user (as OREO knows it): its X-User-Id and UI login.",
            ValueConverter.STRING
    );

    public final ConfigurationDescriptor<String> USER_ID = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "user.user.id",
            "",
            "Account of the user test user (as OREO knows it): its X-User-Id and UI login.",
            ValueConverter.STRING
    );

    public final ConfigurationDescriptor<String> MAKER_PASSWORD = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "user.maker.password",
            "",
            "Password of the maker test user: its UI login. -Doreo.user.maker.password overrides it.",
            ValueConverter.STRING
    );

    public final ConfigurationDescriptor<String> CHECKER_PASSWORD = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "user.checker.password",
            "",
            "Password of the checker test user: its UI login. -Doreo.user.checker.password overrides it.",
            ValueConverter.STRING
    );

    public final ConfigurationDescriptor<String> ADMIN_PASSWORD = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "user.admin.password",
            "",
            "Password of the admin test user: its UI login. -Doreo.user.admin.password overrides it.",
            ValueConverter.STRING
    );

    public final ConfigurationDescriptor<String> USER_PASSWORD = new DefaultConfigurationDescriptor<>(
            getGenieModule(),
            "user.user.password",
            "",
            "Password of the user test user: its UI login. -Doreo.user.user.password overrides it.",
            ValueConverter.STRING
    );

    public OreoModuleConfiguration(GenieModule genieModule) {
        super(genieModule);
        addDescriptor(RISK_ENGINE_MODE);
        for (String call : RISK_CALLS) {
            ConfigurationDescriptor<String> mode = new DefaultConfigurationDescriptor<>(
                    getGenieModule(),
                    "risk.engine.mode." + call,
                    "",
                    "Risk engine mode of the call " + call + " alone: MOCK or REAL. Empty: risk.engine.mode.",
                    ValueConverter.STRING
            );
            RISK_CALL_MODES.put(call, mode);
            addDescriptor(mode);
        }
        addDescriptor(PLAYWRIGHT_TRACE_MODE);
        addDescriptor(MAKER_ID);
        addDescriptor(CHECKER_ID);
        addDescriptor(ADMIN_ID);
        addDescriptor(USER_ID);
        addDescriptor(MAKER_PASSWORD);
        addDescriptor(CHECKER_PASSWORD);
        addDescriptor(ADMIN_PASSWORD);
        addDescriptor(USER_PASSWORD);
    }

    public enum RiskEngineMode {
        MOCK,
        REAL
    }

    public enum TraceMode {
        OFF,
        ON,
        RETAIN_ON_FAILURE
    }
}
