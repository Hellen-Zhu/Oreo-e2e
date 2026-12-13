package com.example.module.oreo.tools;

import com.example.module.oreo.testdata.Json;
import com.example.module.oreo.testdata.ResponseSuggestions;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;

public class SuggestTest {

    private static final String EVENT = """
            {
              "_comment": "an event",
              "defaults": {
                "dynamicFields": {
                  "data.id": "type"
                }
              },
              "cases": [
                { "id": "TC-EV-<product_type>-API-001", "use": ["parts"] },
                { "id": "TC-EV-<product_type>-API-002", "use": ["rejected"] },
                { "id": "TC-EV-API-003", "dynamicFields": null }
              ]
            }
            """;

    private static ResponseSuggestions.Rule rule(String layer, String path, String rule, boolean fromRequest) {
        return new ResponseSuggestions.Rule(layer, path, rule, List.of(), "", fromRequest);
    }

    private static Map<String, String> rules(String... pathsAndRules) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < pathsAndRules.length; i += 2) out.put(pathsAndRules[i], pathsAndRules[i + 1]);
        return out;
    }

    @Test
    public void aNewProductBlockGoesBeforeTheCasesOneMemberPerLine() {
        String written = Suggest.withMembers(EVENT, List.of("byProduct", "FX_TRF", "dynamicFields"),
                rules("data.trade.cashflows[*].id", "type"));
        written = Suggest.withMembers(written, List.of("byProduct", "FX_CO", "dynamicFields"), rules("data.v", "type"));
        assertEquals("""
                {
                  "_comment": "an event",
                  "defaults": {
                    "dynamicFields": {
                      "data.id": "type"
                    }
                  },
                  "byProduct": {
                    "FX_TRF": {
                      "dynamicFields": {
                        "data.trade.cashflows[*].id": "type"
                      }
                    },
                    "FX_CO": {
                      "dynamicFields": {
                        "data.v": "type"
                      }
                    }
                  },
                  "cases": [
                    { "id": "TC-EV-<product_type>-API-001", "use": ["parts"] },
                    { "id": "TC-EV-<product_type>-API-002", "use": ["rejected"] },
                    { "id": "TC-EV-API-003", "dynamicFields": null }
                  ]
                }
                """, written);
    }

    @Test
    public void aRuleJoinsItsLayerAfterTheLastOneAndARowStaysOnOneLine() {
        String written = Suggest.withMembers(EVENT, List.of("defaults", "dynamicFields"),
                rules("msg", "regex:Submitted\\. TaskId: CHK-.*", "data.t", "type"));
        written = Suggest.withMembers(written, List.of("cases", 1, "byProduct", "FX_CO", "dynamicFields"),
                rules("data.t", null));
        assertEquals("""
                {
                  "_comment": "an event",
                  "defaults": {
                    "dynamicFields": {
                      "data.id": "type",
                      "msg": "regex:Submitted\\\\. TaskId: CHK-.*",
                      "data.t": "type"
                    }
                  },
                  "cases": [
                    { "id": "TC-EV-<product_type>-API-001", "use": ["parts"] },
                    { "id": "TC-EV-<product_type>-API-002", "use": ["rejected"], \
                "byProduct": { "FX_CO": { "dynamicFields": { "data.t": null } } } },
                    { "id": "TC-EV-API-003", "dynamicFields": null }
                  ]
                }
                """, written);
        assertEquals("regex:Submitted\\. TaskId: CHK-.*",
                Json.parse(written).at("/defaults/dynamicFields/msg").asText());
    }

    @Test
    public void editsGoInTheLayersAndNeverReplaceWhatIsThere() {
        JsonNode data = Json.parse(EVENT);
        Map<String, JsonNode> recorded = Map.of(
                "TC-EV-FX_TRF-API-001", Json.parse("{\"data\":{\"id\":\"T1\",\"t\":\"2026-01-01\"}}"),
                "TC-EV-FX_CO-API-001", Json.parse("{\"data\":{\"id\":\"T2\",\"t\":\"2026-01-02\",\"v\":\"V\"}}"),
                "TC-EV-FX_TRF-API-002", Json.parse("{\"error\":\"rejected\"}"),
                "TC-EV-FX_CO-API-002", Json.parse("{\"error\":\"rejected\"}"),
                "TC-EV-API-003", Json.parse("{\"error\":\"bad\"}"));
        Suggest.Edits edits = Suggest.edits(data, List.of(
                rule("defaults", "data.id", "type", false),
                rule("defaults", "data.t", "type", false),
                rule("byProduct.FX_TRF", "data.u", "type", true),
                rule("row TC-EV-FX_CO-API-001", "data.v", "type", false),
                rule("row TC-EV-FX_CO-API-004", "data.w", "type", false)), recorded);
        Map<String, String> placed = new LinkedHashMap<>();
        edits.members().forEach((at, members) -> placed.put(Suggest.name(data, at), Json.compact(
                Json.MAPPER.valueToTree(members))));
        assertEquals(Map.of(
                "defaults.dynamicFields", "{\"data.t\":\"type\"}",
                "cases[TC-EV-<product_type>-API-002].dynamicFields", "{\"data.t\":null}",
                "cases[TC-EV-<product_type>-API-001].byProduct.FX_CO.dynamicFields", "{\"data.v\":\"type\"}"),
                placed);
        assertEquals(List.of(
                "defaults: data.id: defaults.dynamicFields has it already, as \"type\"",
                "byProduct.FX_TRF: data.u: the request sends this value",
                "row TC-EV-FX_CO-API-004: data.w: the case has no row; write it by hand"), edits.left());

        String text = EVENT;
        for (Map.Entry<List<Object>, Map<String, String>> edit : edits.members().entrySet()) {
            text = Suggest.withMembers(text, edit.getKey(), edit.getValue());
        }
        JsonNode written = Json.parse(text);
        assertEquals("type", written.at("/defaults/dynamicFields/data.t").asText());
        assertEquals(true, written.at("/cases/1/dynamicFields/data.t").isNull());
        assertEquals("type", written.at("/cases/0/byProduct/FX_CO/dynamicFields/data.v").asText());
        assertEquals(true, written.at("/cases/2/dynamicFields").isNull());
    }
}
