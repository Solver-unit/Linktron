package com.linktron.cli;

import com.linktron.model.ComparisonReport;
import com.linktron.report.HtmlReportWriter;
import com.linktron.service.ComparisonService;
import com.linktron.service.ProfileService;

import java.awt.Desktop;
import java.nio.file.Path;

public final class ConsoleApp {
    private final InputReader input;
    private final ProfileService profiles;
    private final ComparisonService comparisons;
    private final HtmlReportWriter reports;

    public ConsoleApp(InputReader input, ProfileService profiles,
                     ComparisonService comparisons, HtmlReportWriter reports) {
        this.input = input;
        this.profiles = profiles;
        this.comparisons = comparisons;
        this.reports = reports;
    }

    public void run() {
        while (true) {
            System.out.println("""
                
                === Linktron ===
                1. Compare two Last.fm users
                0. Exit
                """);

            String choice = input.readLine("Choice: ");
            if ("0".equals(choice)) return;
            if (!"1".equals(choice)) {
                System.out.println("Choose 1 or 0.");
                continue;
            }

            try {
                String firstName = input.readLine("First username: ");
                String secondName = input.readLine("Second username: ");

                var first = profiles.fetchAndStore(firstName);
                var second = profiles.fetchAndStore(secondName);
                ComparisonReport result = comparisons.compare(first, second);
                Path report = reports.write(result);

                System.out.printf("Shared-tag similarity: %.1f%%%n",
                    result.tagSimilarity() * 100);
                System.out.println("Shared tracks: " + result.sharedTracks().size());
                System.out.println("Recommendations found: "
                    + result.recommendations().size());
                System.out.println("HTML report: " + report);

                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().browse(report.toUri());
                }
            } catch (Exception exception) {
                System.err.println("Could not complete comparison: "
                    + exception.getMessage());
            }
        }
    }
    private void openReport(Path report) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop desktop = Desktop.getDesktop();
                if (desktop.isSupported(Desktop.Action.BROWSE)) {
                    desktop.browse(report.toUri());
                    return;
                }
            }

            if (System.getProperty("os.name").toLowerCase().contains("linux")) {
                new ProcessBuilder("xdg-open", report.toString()).start();
                return;
            }

            System.out.println("Open the report manually: " + report);
        } catch (Exception exception) {
            System.out.println("Could not open a browser automatically.");
            System.out.println("Open the report manually: " + report);
        }
    }

}
