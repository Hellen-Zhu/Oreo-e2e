package com.example.module.oreo.config;

import com.example.genie.module.configuration.ConfigurationDescriptor;

import java.util.Locale;
import java.util.function.Function;

/**
 * The accounts the suite acts as. Features, snippets and Java name a role ({@code maker}) and never an account: the
 * API clients take a {@code TestUser}, and only the {@code X-User-Id} header ({@code RestApiUtil.setUserHeader}) and
 * the UI login read its {@link #id}. The account's format (a PSID, once an e-mail) is the environment's business.
 * <ul>
 *   <li>ID: {@code oreo.user.<role>.id} of {@link OreoModuleConfiguration}, loaded by Genie like
 *       {@code oreo.risk.engine.mode}: genie.properties holds the default, an environment file overrides it. A hook
 *       hands the configuration over before each scenario ({@link #configure})</li>
 *   <li>password: {@code -Doreo.user.<role>.password}, else {@code oreo.user.<role>.password} of the same
 *       configuration (genie.properties)</li>
 * </ul>
 */
public enum TestUser {
    MAKER(c -> c.MAKER_ID, c -> c.MAKER_PASSWORD),
    CHECKER(c -> c.CHECKER_ID, c -> c.CHECKER_PASSWORD),
    ADMIN(c -> c.ADMIN_ID, c -> c.ADMIN_PASSWORD),
    USER(c -> c.USER_ID, c -> c.USER_PASSWORD);

    private static volatile OreoModuleConfiguration configuration;

    /** The descriptors of this role, looked up in the configuration a hook hands over. */
    private final Function<OreoModuleConfiguration, ConfigurationDescriptor<String>> id;
    private final Function<OreoModuleConfiguration, ConfigurationDescriptor<String>> password;

    TestUser(Function<OreoModuleConfiguration, ConfigurationDescriptor<String>> id,
             Function<OreoModuleConfiguration, ConfigurationDescriptor<String>> password) {
        this.id = id;
        this.password = password;
    }

    /** Called before each scenario with the configuration Genie loaded for the run. */
    public static void configure(OreoModuleConfiguration loaded) {
        configuration = loaded;
    }

    public String role() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The account of this role in the run's environment, as given: its {@code X-User-Id} and UI login. */
    public String id() {
        String value = id.apply(loaded()).getValue();
        if (blank(value)) {
            throw new IllegalStateException("[TestUser] no ID for " + role() + ": set oreo.user." + role()
                    + ".id in genie.properties or the environment file");
        }
        return value.trim();
    }

    public String password() {
        String key = "oreo.user." + role() + ".password";
        String value = System.getProperty(key);
        if (blank(value)) value = password.apply(loaded()).getValue();
        if (blank(value)) {
            throw new IllegalStateException("[TestUser] no password for " + role() + ": set " + key
                    + " in genie.properties or pass -D" + key);
        }
        return value;
    }

    public static TestUser of(String role) {
        String name = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
        for (TestUser user : values()) {
            if (user.name().equals(name)) return user;
        }
        throw new IllegalArgumentException("[TestUser] unknown role '" + role + "'; expected maker, checker, admin"
                + " or user");
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static OreoModuleConfiguration loaded() {
        OreoModuleConfiguration loaded = configuration;
        if (loaded == null) {
            throw new IllegalStateException("[TestUser] no configuration yet: the users are read once a scenario"
                    + " has started");
        }
        return loaded;
    }
}
