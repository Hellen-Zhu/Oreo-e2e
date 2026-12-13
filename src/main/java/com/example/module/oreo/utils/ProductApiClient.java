package com.example.module.oreo.utils;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * What the product schema upload page sends: the schema preview it waits for, and the schema file to upload, in which
 * {@value #CURRENT_SECONDS} becomes a second of the run, so that each run uploads a product of its own. A path is
 * relative to {@code rest.base.url}; a UI step waits for a response whose URL contains it. The compose product steps
 * ({@code ComposeProductSteps}) call the product endpoints themselves, by composition ID.
 */
public final class ProductApiClient {

    /** The schema preview of the schema upload page. */
    public static final String SCHEMA_PARSE_PATH = "/products/schema/parse";

    /** Replaced by a second of the run in a schema file. */
    public static final String CURRENT_SECONDS = "{currentSysSeconds}";

    private ProductApiClient() {
        // Utility class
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
            Files.writeString(copy, content.replace(CURRENT_SECONDS, String.valueOf(epochSeconds)),
                    StandardCharsets.UTF_8);
            copy.toFile().deleteOnExit();
            return copy;
        } catch (URISyntaxException | IOException e) {
            throw new AssertionError("[ProductApiClient] cannot read the schema file '" + classpathFile + "': "
                    + e.getMessage(), e);
        }
    }
}
