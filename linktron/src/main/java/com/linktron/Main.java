package com.linktron;

import com.linktron.api.ListenBrainzClient;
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

            // Creates the tables if they don't exist and upgrades the old
            // linktron_users table (adds saved_at / last_fetched_at).
            database.initSchema();

            var profileService = new ProfileService(
                new ListenBrainzClient(
                    config.listenBrainzToken(),
                    config.contact()
                ),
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