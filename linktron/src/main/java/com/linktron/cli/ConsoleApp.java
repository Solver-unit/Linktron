package com.linktron.cli;

import com.linktron.model.ComparisonReport;
import com.linktron.model.SavedUser;
import com.linktron.model.UserProfile;
import com.linktron.report.HtmlReportWriter;
import com.linktron.service.ComparisonService;
import com.linktron.service.ProfileService;

import java.awt.Desktop;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class ConsoleApp {
    private static final DateTimeFormatter STAMP =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final String MENU = """

        +--------------------------------------------------+
        |                     LINKTRON                     |
        |            ListenBrainz music comparison         |
        +--------------------------------------------------+
        |  1  Search & save a new user                     |
        |  2  List saved users                             |
        |  3  Compare two saved users                      |
        |  4  Compare a saved user with a new user         |
        |  5  Refresh a saved user from ListenBrainz       |
        |  0  Exit                                         |
        +--------------------------------------------------+
        """;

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
            System.out.println(MENU);
            String choice = input.readLine("Choice: ");

            if ("0".equals(choice)) {
                System.out.println("Goodbye!");
                return;
            }

            try {
                switch (choice) {
                    case "1" -> searchAndSave();
                    case "2" -> listUsers();
                    case "3" -> compareSaved();
                    case "4" -> compareSavedWithNew();
                    case "5" -> refreshUser();
                    default -> System.out.println("Choose a number from 0 to 5.");
                }
            } catch (Exception exception) {
                System.err.println("Something went wrong: " + exception.getMessage());
            }
        }
    }

    // ---------------------------------------------------------------- 1
    private void searchAndSave() throws Exception {
        String username = input.readLine("ListenBrainz username: ");
        if (username.isBlank()) {
            System.out.println("Cancelled.");
            return;
        }

        var existing = profiles.findSaved(username);
        if (existing.isPresent()) {
            System.out.println("'" + existing.get().username()
                + "' is already saved (last fetched "
                + format(existing.get().lastFetchedAt()) + ").");
            System.out.println("Use option 5 to refresh it.");
            return;
        }

        UserProfile profile = fetchWithMessage(username);
        System.out.println("Saved '" + profile.username() + "': "
            + profile.tracks().size() + " tracks, "
            + profile.tags().size() + " tags.");
    }

    // ---------------------------------------------------------------- 2
    private void listUsers() throws SQLException {
        List<SavedUser> users = profiles.listSaved();
        if (users.isEmpty()) {
            System.out.println("No saved users yet. Use option 1 to add one.");
            return;
        }
        printUsers(users);
    }

    // ---------------------------------------------------------------- 3
    private void compareSaved() throws Exception {
        List<SavedUser> users = profiles.listSaved();
        if (users.size() < 2) {
            System.out.println("You need at least 2 saved users to compare "
                + "(you have " + users.size() + ").");
            return;
        }

        printUsers(users);
        SavedUser first = pick("First user (number or name): ", users);
        SavedUser second = pick("Second user (number or name): ", users);

        if (first.username().equalsIgnoreCase(second.username())) {
            System.out.println("Pick two different users.");
            return;
        }

        compareAndShow(
            profiles.loadSaved(first.username()),
            profiles.loadSaved(second.username())
        );
    }

    // ---------------------------------------------------------------- 4
    private void compareSavedWithNew() throws Exception {
        List<SavedUser> users = profiles.listSaved();
        if (users.isEmpty()) {
            System.out.println("No saved users yet. Use option 1 to add one.");
            return;
        }

        printUsers(users);
        SavedUser saved = pick("Saved user (number or name): ", users);

        String newName = input.readLine("New user to compare against: ");
        if (newName.isBlank()) {
            System.out.println("Cancelled.");
            return;
        }
        if (newName.equalsIgnoreCase(saved.username())) {
            System.out.println("Pick two different users.");
            return;
        }

        UserProfile other;
        var alreadySaved = profiles.findSaved(newName);
        if (alreadySaved.isPresent()) {
            System.out.println("'" + alreadySaved.get().username()
                + "' is already saved, using the saved data.");
            other = profiles.loadSaved(newName);
        } else {
            other = fetchWithMessage(newName);   // also saves the new user
        }

        compareAndShow(profiles.loadSaved(saved.username()), other);
    }

    // ---------------------------------------------------------------- 5
    private void refreshUser() throws Exception {
        List<SavedUser> users = profiles.listSaved();
        if (users.isEmpty()) {
            System.out.println("No saved users yet. Use option 1 to add one.");
            return;
        }

        printUsers(users);
        SavedUser saved = pick("User to refresh (number or name): ", users);
        UserProfile profile = fetchWithMessage(saved.username());
        System.out.println("Refreshed '" + profile.username() + "': "
            + profile.tracks().size() + " tracks, "
            + profile.tags().size() + " tags.");
    }

    // ------------------------------------------------------------ helpers
    private UserProfile fetchWithMessage(String username) throws Exception {
        System.out.println("Fetching '" + username.trim()
            + "' from ListenBrainz (this can take a few seconds)...");
        return profiles.fetchAndStore(username);
    }

    private void compareAndShow(UserProfile first, UserProfile second)
            throws Exception {
        ComparisonReport result = comparisons.compare(first, second);
        Path report = reports.write(result);

        System.out.println();
        System.out.println(first.username() + "  x  " + second.username());
        System.out.println("------------------------------------");
        System.out.printf("Shared-tag similarity : %.1f%%%n",
            result.tagSimilarity() * 100);
        System.out.println("Shared tracks         : " + result.sharedTracks().size());
        System.out.println("Recommendations found : " + result.recommendations().size());
        System.out.println("HTML report           : " + report);

        openReport(report);
    }

    private void printUsers(List<SavedUser> users) {
        System.out.println();
        System.out.printf("%3s  %-24s %-17s %-17s%n",
            "#", "Username", "Saved at", "Last fetched");
        System.out.println("-".repeat(66));
        for (int i = 0; i < users.size(); i++) {
            SavedUser user = users.get(i);
            System.out.printf("%3d  %-24s %-17s %-17s%n",
                i + 1, user.username(),
                format(user.savedAt()), format(user.lastFetchedAt()));
        }
        System.out.println();
    }

    /** Accepts the list number or the username (case-insensitive). */
    private SavedUser pick(String prompt, List<SavedUser> users) {
        String answer = input.readLine(prompt);

        try {
            int number = Integer.parseInt(answer);
            if (number >= 1 && number <= users.size()) {
                return users.get(number - 1);
            }
        } catch (NumberFormatException ignored) {
            // not a number, try matching by name
        }

        return users.stream()
            .filter(user -> user.username().equalsIgnoreCase(answer))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException(
                "No saved user matches '" + answer + "'."));
    }

    private static String format(LocalDateTime time) {
        return time == null ? "-" : STAMP.format(time);
    }

    private void openReport(Path report) {
        try {
            if (Desktop.isDesktopSupported()) {
                try {
                    Desktop desktop = Desktop.getDesktop();
                    if (desktop.isSupported(Desktop.Action.BROWSE)) {
                        desktop.browse(report.toUri());
                        return;
                    }
                } catch (UnsupportedOperationException ignored) {
                    // Fall through to the Linux opener.
                }
            }

            new ProcessBuilder("xdg-open", report.toString()).start();
        } catch (Exception exception) {
            System.out.println("Could not open a browser automatically.");
            System.out.println("Open the report manually: " + report);
        }
    }
}