package com.example.module.oreo.testdata;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TestRunTest {

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void theReportIsThePageAndOneLinePerCase() throws IOException {
        Path page = ProjectPaths.projectRoot().resolve(TestRun.REPORT_PAGE);
        String before = System.getProperty(ProjectPaths.PROPERTY);
        Path copy = tmp.getRoot().toPath().resolve(TestRun.REPORT_PAGE);
        Files.createDirectories(copy.getParent());
        Files.copy(page, copy);
        System.setProperty(ProjectPaths.PROPERTY, tmp.getRoot().toString());
        try {
            TestRun run = new TestRun("target/results");
            String id = run.start();
            run.report(Json.MAPPER.createObjectNode().put("case", "TC-1"));
            run.report(Json.MAPPER.createObjectNode().put("case", "TC-2").put("error", "</script>"));
            Path report = tmp.getRoot().toPath().resolve("target/results/e2e-report-" + id + ".html");
            assertEquals(report, run.reportFile());
            String html = Files.readString(report);
            assertTrue(html.startsWith(Files.readString(page)));
            assertEquals("<script>add({\"case\":\"TC-1\"})</script>\n"
                            + "<script>add({\"case\":\"TC-2\",\"error\":\"\\u003c/script>\"})</script>\n",
                    html.substring(Files.readString(page).length()));
        } finally {
            if (before == null) System.clearProperty(ProjectPaths.PROPERTY);
            else System.setProperty(ProjectPaths.PROPERTY, before);
        }
    }
}
