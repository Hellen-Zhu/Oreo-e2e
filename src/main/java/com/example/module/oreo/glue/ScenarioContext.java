package com.example.module.oreo.glue;

import com.example.genie.model.GenieScenario;
import com.example.module.oreo.testdata.CaseData;
import com.example.module.oreo.testdata.Json;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;


public abstract class ScenarioContext {

    /**
     * The stored variables a page took so far ({@link #addFilled}), in order: what the conditional steps
     * ({@code ... if it is set}) filled in. A stored variable with indexed or nested ones ({@code basic.udf}) covers
     * them ({@code basic.udf[0].value}).
     */
    public static final String FILLED = "_filled";

    private final GenieScenario genieScenario;

    protected ScenarioContext(GenieScenario genieScenario) {
        this.genieScenario = genieScenario;
    }


    public void write(String message) {
        genieScenario.write(message);
    }

    public void set(String key, String value) {
        genieScenario.setAttribute(key, value);
    }

    /**
     * Stores the request body {@code json} as {@code key} and each of its values by its path, as the hook does for the
     * case's own request: {@code <key>.basic.entity_CounterpartyLongName}, {@code <key>.basic.udf[0].value}.
     */
    public void setRequest(String key, String json) {
        set(key, json);
        CaseData.flatten(Json.parse(json)).forEach((path, value) -> set(key + "." + path, value));
    }

    /**
     * The event a precondition submits: the case's own, merged as every case's data, when it is the same event as the
     * setup's {@code event} (the same {@code eventType}; for an amendment, which has none, one with a {@code trade}),
     * else {@code event}.
     */
    public String caseEventOr(String event) {
        String own = find("_tc.request");
        if (own == null) return event;
        JsonNode type = Json.parse(event).get("eventType");
        JsonNode request = Json.parse(own);
        return (type == null ? request.has("trade") : type.equals(request.get("eventType"))) ? own : event;
    }

    /**
     * Retrieves a named value from the scenario attribute map, returning {@code null}
     * when the key is absent.
     */
    public <T> T find(String key) {
        return genieScenario.getAttribute(key);
    }

    /**
     * Retrieves a named value from the scenario attribute map, throwing if absent.
     *
     * @throws AssertionError if the key is not set
     */
    public <T> T get(String key) {
        T value = genieScenario.getAttribute(key);
        if (value == null) {
            throw new AssertionError("ctx key '" + key + "' is not set — ensure it is set before this step.");
        }
        return value;
    }

    /** Adds stored variable {@code ctxKey} to {@link #FILLED}. */
    public void addFilled(String ctxKey) {
        String filled = find(FILLED);
        set(FILLED, filled == null || filled.isEmpty() ? ctxKey : filled + "," + ctxKey);
    }

    /** {@link #FILLED}: the stored variables a page took, none before the first. */
    public List<String> filled() {
        String filled = find(FILLED);
        return filled == null || filled.isEmpty() ? List.of() : List.of(filled.split(","));
    }

}
