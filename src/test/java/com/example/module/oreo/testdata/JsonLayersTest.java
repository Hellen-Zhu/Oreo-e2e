package com.example.module.oreo.testdata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class JsonLayersTest {

    private static ObjectNode object(String json) {
        return (ObjectNode) Json.parse(json);
    }

    @Test
    public void deepMergesObjects() {
        ObjectNode merged = JsonLayers.merge(object("{\"basic\":{\"a\":1,\"b\":2}}"), object("{\"basic\":{\"b\":3}}"));
        assertEquals(Json.parse("{\"basic\":{\"a\":1,\"b\":3}}"), merged);
    }

    @Test
    public void nullDeletesKey() {
        ObjectNode merged = JsonLayers.merge(
                object("{\"basic\":{\"premiumAmount\":10000,\"x\":1}}"),
                object("{\"basic\":{\"premiumAmount\":null}}"));
        assertEquals(Json.parse("{\"basic\":{\"x\":1}}"), merged);
    }

    @Test
    public void arraysReplaceWhole() {
        ObjectNode merged = JsonLayers.merge(object("{\"ids\":[1,2]}"), object("{\"ids\":[3]}"));
        assertEquals(Json.parse("{\"ids\":[3]}"), merged);
        // keyed elements too: only a trade's tags, udf, merge
        merged = JsonLayers.merge(object("{\"data\":[{\"key\":\"a\"}]}"), object("{\"data\":[{\"key\":\"b\"}]}"));
        assertEquals(Json.parse("{\"data\":[{\"key\":\"b\"}]}"), merged);
    }

    @Test
    public void udfMergesTagByTag() {
        ObjectNode product = object("""
                {"basic": {"udf": [{"key": "UTI", "value": "u"}, {"key": "MIC", "value": "m"}]}}""");
        ObjectNode stepIn = object("""
                {"basic": {"udf": [{"key": "stepInType", "value": "StepInFull"}, {"key": "MIC", "value": "n"}]}}""");
        // the product's stay, in their place; a tag of the same key is the later layer's
        assertEquals(Json.parse("""
                {"basic": {"udf": [{"key": "UTI", "value": "u"}, {"key": "MIC", "value": "n"},
                                   {"key": "stepInType", "value": "StepInFull"}]}}"""),
                JsonLayers.merge(product, stepIn));
        // whichever goes over the other: no StepIn tag is lost under the product's
        assertEquals(Json.parse("""
                {"basic": {"udf": [{"key": "stepInType", "value": "StepInFull"}, {"key": "MIC", "value": "m"},
                                   {"key": "UTI", "value": "u"}]}}"""),
                JsonLayers.merge(stepIn, product));
        assertEquals("null removes them all", Json.parse("{\"basic\":{}}"),
                JsonLayers.merge(product, object("{\"basic\":{\"udf\":null}}")));
        assertEquals("an empty list replaces", Json.parse("{\"basic\":{\"udf\":[]}}"),
                JsonLayers.merge(product, object("{\"basic\":{\"udf\":[]}}")));
        ObjectNode base = object("{\"basic\":{\"udf\":[{\"key\":\"MIC\",\"value\":\"0\"}]}}");
        assertEquals("composed or in turn", JsonLayers.merge(JsonLayers.merge(base, product), stepIn),
                JsonLayers.merge(base, JsonLayers.compose(product, stepIn)));
    }

    @Test
    public void doesNotMutateInputs() {
        ObjectNode base = object("{\"basic\":{\"a\":1,\"b\":2}}");
        ObjectNode patch = object("{\"basic\":{\"b\":null,\"c\":{\"d\":4}}}");
        JsonNode baseBefore = base.deepCopy();
        JsonNode patchBefore = patch.deepCopy();

        ObjectNode merged = JsonLayers.merge(base, patch);
        ((ObjectNode) merged.get("basic").get("c")).put("d", 5);

        assertEquals(baseBefore, base);
        assertEquals(patchBefore, patch);
    }

    @Test
    public void aComposedPatchDoesBothInTurn() {
        ObjectNode base = object("{\"basic\":{\"a\":1,\"b\":2,\"c\":3,\"m\":[1]},\"x\":{\"y\":1}}");
        ObjectNode first = object("{\"basic\":{\"a\":10,\"b\":null,\"m\":[2]},\"x\":{\"z\":2}}");
        ObjectNode then = object("{\"basic\":{\"a\":11,\"c\":null,\"m\":[3]},\"x\":{\"y\":null}}");
        JsonNode firstBefore = first.deepCopy();
        ObjectNode composed = JsonLayers.compose(first, then);
        assertEquals("its nulls kept, to delete from the base", Json.parse(
                "{\"basic\":{\"a\":11,\"b\":null,\"m\":[3],\"c\":null},\"x\":{\"z\":2,\"y\":null}}"), composed);
        assertEquals(JsonLayers.merge(JsonLayers.merge(base, first), then), JsonLayers.merge(base, composed));
        assertEquals(firstBefore, first);
    }

    @Test
    public void dropsCommentsAtEveryDepth() {
        JsonNode cleaned = JsonLayers.withoutComments(
                Json.parse("{\"_comment\":\"x\",\"a\":{\"_comment\":\"y\",\"b\":[{\"_comment\":\"z\",\"c\":1}]}}"));
        assertEquals(Json.parse("{\"a\":{\"b\":[{\"c\":1}]}}"), cleaned);
    }
}
