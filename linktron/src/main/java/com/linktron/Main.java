package com.linktron;

import com.linktron.api.LastFmClient;
import com.linktron.cli.ConsoleApp;
import com.linktron.cli.InputReader;
import com.linktron.config.AppConfig;
import com.linktron.report.HtmlReportWriter;
import com.linktron.repository.*;
import com.linktron.service.*;

public final class Main {
    public static void main(String[] args) {
        try {
            AppConfig config = AppConfig.fromEnvironment();
            Database database = new Database(config);

            var profileService = new ProfileService(
                new LastFmClient(config.apiKey()),
                new UserRepository(database),
                new TrackRepository(database)
            );

            var comparisonService =
                new ComparisonService(new RecommendationService());

            new ConsoleApp(
                new InputReader(),
                profileService,
                comparisonService,
                new HtmlReportWriter()
            ).run();
        } catch (Exception exception) {
            System.err.println("Linktron could not start: " + exception.getMessage());
            System.exit(1);
        }
    }
}
