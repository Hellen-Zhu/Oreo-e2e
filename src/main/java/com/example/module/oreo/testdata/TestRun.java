package com.example.module.oreo.testdata;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * One run of a test class: its ID, which is its start time ({@code 20261120-153000}) and shared by the JVMs it forks,
 * and the files those JVMs write together: the E2E report ({@link #report}), the seed's manifest ({@link SeedData}).
 */
public final class TestRun {

    /** The run of the E2E cases ({@code OreoTest}). */
    public static final TestRun E2E = new TestRun("target/results");

    /** The file naming the current run: {@code <pid of the JVM that started it> <run ID>}. */
    static final String MARKER = "current-run";
    /** The report's page without its cases: {@link #report} appends one line per case. */
    static final String REPORT_PAGE = "src/test/resources/tools/e2e-report.html";
    private static final DateTimeFormatter ID = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final String folder;
    private volatile String id;

    /** A run that keeps its files in {@code folder} under the project. */
    TestRun(String folder) {
        this.folder = folder;
    }

    Path dir() {
        return ProjectPaths.projectRoot().resolve(folder);
    }

    /**
     * Starts a run, unless this JVM belongs to one already: called by the test class in the JVM that forks the
     * features, before any of them runs.
     */
    public synchronized String start() {
        String current = current();
        if (current != null) return id = current;
        String started = LocalDateTime.now().format(ID);
        Path marker = dir().resolve(MARKER);
        try {
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, ProcessHandle.current().pid() + " " + started, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("[TestRun] cannot write " + marker, e);
        }
        return id = started;
    }

    /**
     * The ID of this JVM's run: the run in {@link #MARKER} when this JVM or one of its ancestors started it (the
     * forked JVMs of one run share it), otherwise a new run ({@link #start()}).
     */
    String id() {
        String known = id;
        return known != null ? known : start();
    }

    /** The run of the marker when this JVM or an ancestor wrote it, or {@code null}. */
    private String current() {
        Path marker = dir().resolve(MARKER);
        if (!Files.isRegularFile(marker)) return null;
        String[] parts;
        try {
            parts = Files.readString(marker, StandardCharsets.UTF_8).trim().split(" ");
        } catch (IOException e) {
            return null;
        }
        if (parts.length != 2) return null;
        long pid;
        try {
            pid = Long.parseLong(parts[0]);
        } catch (NumberFormatException e) {
            return null;
        }
        ProcessHandle process = ProcessHandle.current();
        for (int depth = 0; process != null && depth < 10; depth++) {
            if (process.pid() == pid) return parts[1];
            process = process.parent().orElse(null);
        }
        return null;
    }

    /** Forgets this JVM's run, for the tests. */
    synchronized void forget() {
        id = null;
    }

    /** The run's report, {@code e2e-report-<run ID>.html}. */
    Path reportFile() {
        return dir().resolve("e2e-report-" + id() + ".html");
    }

    /**
     * Adds {@code finishedCase} to the run's report: {@code case}, {@code name}, {@code product}, {@code layer},
     * {@code trades} ({@code id}, {@code as}), {@code status}, {@code error}, {@code at}, {@code durationMs},
     * {@code portal}. The page can be opened while the run goes on: it shows the cases finished so far.
     */
    public void report(ObjectNode finishedCase) {
        Path page = ProjectPaths.projectRoot().resolve(REPORT_PAGE);
        try {
            append(reportFile(), Files.readString(page, StandardCharsets.UTF_8),
                    "<script>add(" + Json.compact(finishedCase).replace("<", "\\u003c") + ")</script>\n");
        } catch (IOException e) {
            throw new UncheckedIOException("[TestRun] cannot read " + page, e);
        }
    }

    /**
     * Appends {@code text} to {@code file}, after {@code head} when the file is new, under a file lock: the features
     * run in parallel JVMs.
     */
    static void append(Path file, String head, String text) {
        try {
            Files.createDirectories(file.getParent());
            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND);
                 FileLock ignored = channel.lock()) {
                String added = channel.size() == 0 ? head + text : text;
                channel.write(ByteBuffer.wrap(added.getBytes(StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("[TestRun] cannot write " + file, e);
        }
    }
}
