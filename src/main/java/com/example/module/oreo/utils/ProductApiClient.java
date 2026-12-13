package com.example.module.oreo.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.example.genie.module.rest.service.RequestResponseHelper;
import com.example.module.oreo.config.TestUser;
import com.example.module.oreo.testdata.Json;
import com.example.module.oreo.testdata.TestData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.function.Consumer;

/**
 * The product endpoints as Java glue calls them, and what the product steps send: the paths, for the requests here and
 * for the UI steps that wait for a response; the requests that provision a product from {@code data/setup/}
 * ({@code product-create}, {@code product-event-configure}); the schema files to upload. A product is named by its
 * composition ID; its entity ID ({@code data.id}) names it in an update. A path is relative to {@code rest.base.url};
 * a UI step waits for a response whose URL contains it. {@value #CURRENT_SECONDS} in a product request or a schema
 * file becomes a second of the run, so that each run creates a product of its own; {@code {compositionId}} in an
 * event configuration becomes the product's event ID ({@link #eventId}).
 */
public final class ProductApiClient {

    private static final Logger log = LoggerFactory.getLogger(ProductApiClient.class);

    /** The schema preview of the schema upload page. */
    public static final String SCHEMA_PARSE_PATH = "/products/schema/parse";

    /** Replaced by a second of the run in a product request or a schema file. */
    public static final String CURRENT_SECONDS = "{currentSysSeconds}";
    private static final String COMPOSITION_ID = "{compositionId}";
    private static final String EVENT_CONFIGURATIONS = "productEventConfigurations";

    /** A product made by {@link #createProduct}: its composition ID and its entity ID. */
    public record CreatedProduct(String compositionId, String entityId) {}

    private ProductApiClient() {
        // Utility class
    }

    /** The product by its composition ID, as {@link #getProduct} reads it and a product page loads it. */
    public static String byCompositionIdPath(String compositionId) {
        return "/products/compositionId/" + compositionId;
    }

    public static String metadataPath(String compositionId) {
        return "/products/" + compositionId + "/metadata";
    }

    /** {@code entityId} is the product's entity ID ({@code data.id}), not its composition ID. */
    public static String updatePath(String entityId) {
        return "/products/" + entityId + "/update";
    }

    private static String schemaCommitPath(String compositionId) {
        return "/products/" + compositionId + "/schema/commit";
    }

    /** The ID of the product in event IDs: {@code compositionId} trimmed, every {@code _} a {@code -}. */
    public static String eventId(String compositionId) {
        return compositionId.trim().replace('_', '-');
    }

    /**
     * Commits the schema of setup {@code product-create}, its {@value #CURRENT_SECONDS} filled in with this second,
     * and reads the product back for its entity ID. {@code requested} gets the request's composition ID before the
     * commit is sent, so that a cleanup can find a product whose commit failed.
     */
    public static CreatedProduct createProduct(RequestResponseHelper helper, TestUser user,
                                               Consumer<String> requested) {
        String request = withCurrentSeconds(TestData.setup("product-create").request(),
                DateUtil.now().getEpochSecond());
        String requestedId = requiredIdentifier(parse(request, "Failed to build product payload"), "/compositionId");
        requested.accept(requestedId);
        log.info("[ProductApiClient] createProduct: compositionId='{}', user='{}'", requestedId, user);
        JsonNode created = RestApiUtil.post(helper, schemaCommitPath(requestedId), user, request);
        String compositionId = requiredIdentifier(created, "/data/compositionId");
        String entityId = requiredIdentifier(getProduct(helper, compositionId, user), "/data/id");
        return new CreatedProduct(compositionId, entityId);
    }

    /** The product with composition ID {@code compositionId}; its fields are under {@code data}. */
    public static JsonNode getProduct(RequestResponseHelper helper, String compositionId, TestUser user) {
        return RestApiUtil.get(helper, byCompositionIdPath(compositionId), user);
    }

    /**
     * Replaces the event configurations of the product with the {@code productEventConfigurations} of setup
     * {@code product-event-configure}, its {@code {compositionId}} filled in; the product's other fields are sent back
     * as the API returns them, with {@code id} {@code entityId} and {@code compositionId} {@code compositionId}.
     */
    public static JsonNode seedEventConfigurations(RequestResponseHelper helper, String compositionId, String entityId,
                                                   TestUser user) {
        JsonNode product = getProduct(helper, compositionId, user).path("data");
        if (!(product instanceof ObjectNode productObject)) {
            throw new AssertionError("Failed to load product data for compositionId: " + compositionId);
        }
        String template = TestData.setup("product-event-configure").request()
                .replace(COMPOSITION_ID, eventId(compositionId));
        JsonNode configurations = parse(template, "Failed to seed initial EarlyTermination event configuration")
                .path(EVENT_CONFIGURATIONS);
        if (!configurations.isArray() || configurations.isEmpty()) {
            throw new AssertionError("No productEventConfigurations found in product-event-configure test data.");
        }
        ObjectNode update = productObject.deepCopy();
        update.put("id", entityId);
        update.put("compositionId", compositionId);
        update.set(EVENT_CONFIGURATIONS, configurations.deepCopy());
        log.info("[ProductApiClient] seedEventConfigurations: compositionId='{}', entityId='{}', user='{}'",
                compositionId, entityId, user);
        return RestApiUtil.post(helper, updatePath(entityId), user, Json.compact(update));
    }

    /**
     * The schema file to upload for the classpath resource {@code classpathFile}: the file itself, or a temporary copy,
     * deleted when the JVM exits, with {@value #CURRENT_SECONDS} replaced by {@code epochSeconds}.
     *
     * @throws AssertionError when the resource does not exist or cannot be read
     */
    public static Path schemaFile(String classpathFile, long epochSeconds) {
        URL resource = ProductApiClient.class.getClassLoader().getResource(classpathFile);
        if (resource == null) {
            throw new AssertionError("[ProductApiClient] no classpath resource '" + classpathFile + "'");
        }
        try {
            Path file = Paths.get(resource.toURI());
            String content = Files.readString(file, StandardCharsets.UTF_8);
            if (!content.contains(CURRENT_SECONDS)) {
                return file;
            }
            Path copy = Files.createTempFile("schema-upload-", ".json");
            Files.writeString(copy, withCurrentSeconds(content, epochSeconds), StandardCharsets.UTF_8);
            copy.toFile().deleteOnExit();
            return copy;
        } catch (URISyntaxException | IOException e) {
            throw new AssertionError("[ProductApiClient] cannot read the schema file '" + classpathFile + "': "
                    + e.getMessage(), e);
        }
    }

    private static String withCurrentSeconds(String text, long epochSeconds) {
        return text.replace(CURRENT_SECONDS, String.valueOf(epochSeconds));
    }

    private static String requiredIdentifier(JsonNode response, String pointer) {
        JsonNode value = response.at(pointer);
        if (!value.isTextual() || value.asText().isBlank()) {
            throw new AssertionError("Missing required " + pointer + " in: " + response);
        }
        return value.asText();
    }

    private static JsonNode parse(String json, String failure) {
        try {
            return Json.parse(json);
        } catch (IllegalStateException e) {
            throw new AssertionError(failure + ": " + e.getMessage(), e);
        }
    }
}
