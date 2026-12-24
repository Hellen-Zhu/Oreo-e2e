package com.example.module.oreo.testdata;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Merging of data layers: objects merge deeply, arrays and scalars replace, {@code null} deletes the key. One array
 * merges: {@code udf}, a trade's tags ({@code {"key", "value", "type"}}), tag by tag. A tag replaces the one of the
 * same {@code key} and is added after the others when there is none: a StepIn's tags and its product's are both sent.
 */
public final class JsonLayers {

    public static final String COMMENT = "_comment";
    private static final String TAGS = "udf";
    private static final String TAG_KEY = "key";

    private JsonLayers() {}

    /** A new object: {@code patch} applied over {@code base}. Neither input is changed. */
    public static ObjectNode merge(ObjectNode base, ObjectNode patch) {
        ObjectNode result = base.deepCopy();
        mergeInto(result, patch);
        return result;
    }

    /**
     * One patch doing {@code first} then {@code then}, both patches as {@link #merge} applies them: their objects
     * merge deeply, any other value of {@code then} ({@code null} included) replaces. A {@code null} of {@code first}
     * followed by an object of {@code then} becomes that object, merged into the base rather than replacing it; tags
     * likewise. Neither input is changed.
     */
    public static ObjectNode compose(ObjectNode first, ObjectNode then) {
        ObjectNode result = first.deepCopy();
        for (Map.Entry<String, JsonNode> field : then.properties()) {
            JsonNode existing = result.get(field.getKey());
            if (field.getValue().isObject() && existing instanceof ObjectNode object) {
                result.set(field.getKey(), compose(object, (ObjectNode) field.getValue()));
            } else {
                result.set(field.getKey(), over(field.getKey(), existing, field.getValue()));
            }
        }
        return result;
    }

    /** A copy of {@code node} without {@code _comment} fields, at every depth. */
    public static JsonNode withoutComments(JsonNode node) {
        if (node.isObject()) {
            ObjectNode copy = Json.MAPPER.createObjectNode();
            for (Map.Entry<String, JsonNode> field : node.properties()) {
                if (!field.getKey().equals(COMMENT)) {
                    copy.set(field.getKey(), withoutComments(field.getValue()));
                }
            }
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = Json.MAPPER.createArrayNode();
            node.forEach(element -> copy.add(withoutComments(element)));
            return copy;
        }
        return node.deepCopy();
    }

    private static void mergeInto(ObjectNode target, ObjectNode patch) {
        for (Map.Entry<String, JsonNode> field : patch.properties()) {
            String key = field.getKey();
            JsonNode value = field.getValue();
            if (value.isNull()) {
                target.remove(key);
            } else if (value.isObject()) {
                JsonNode existing = target.get(key);
                ObjectNode child = existing instanceof ObjectNode object ? object : target.putObject(key);
                mergeInto(child, (ObjectNode) value);
            } else {
                target.set(key, over(key, target.get(key), value));
            }
        }
    }

    /** What field {@code name} becomes when {@code value}, no object, goes over {@code base} ({@code null}: none). */
    private static JsonNode over(String name, JsonNode base, JsonNode value) {
        if (!name.equals(TAGS) || !isTags(base) || !isTags(value)) return value.deepCopy();
        Map<String, JsonNode> tags = new LinkedHashMap<>();
        base.forEach(tag -> tags.put(tag.get(TAG_KEY).asText(), tag));
        value.forEach(tag -> tags.put(tag.get(TAG_KEY).asText(), tag));
        ArrayNode merged = Json.MAPPER.createArrayNode();
        tags.values().forEach(tag -> merged.add(tag.deepCopy()));
        return merged;
    }

    /** A list of tags, at least one: an empty {@code udf} replaces, as any other array does. */
    private static boolean isTags(JsonNode node) {
        if (node == null || !node.isArray() || node.isEmpty()) return false;
        for (JsonNode tag : node) {
            if (!tag.path(TAG_KEY).isTextual()) return false;
        }
        return true;
    }
}
