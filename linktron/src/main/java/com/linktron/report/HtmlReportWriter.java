package com.linktron.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linktron.model.ComparisonReport;
import com.linktron.model.Track;
import com.linktron.model.UserProfile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class HtmlReportWriter {
    private final ObjectMapper mapper = new ObjectMapper();

    public Path write(ComparisonReport report) throws IOException {
        Files.createDirectories(Path.of("reports"));

        String tracksChartData = tracksChartData(report);
        String tagsChartData = tagsChartData(report);
        String topFirstChartData = topSongsChartData(report.first());
        String topSecondChartData = topSongsChartData(report.second());

        String firstName = report.first().username();
        String secondName = report.second().username();
        String pairTitle = escape(firstName) + " × " + escape(secondName);

        String html = """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>%s | Linktron</title>
              <script src="https://www.gstatic.com/charts/loader.js"></script>
              <style>
                body {
                  font-family: Arial, sans-serif;
                  max-width: 1100px;
                  margin: 32px auto;
                  padding: 0 20px;
                  color: #202124;
                  background: #f8f9fa;
                }
                h1, h2 { color: #202124; }
                .summary, .chart-card {
                  background: white;
                  border-radius: 10px;
                  padding: 20px;
                  margin: 20px 0;
                  box-shadow: 0 2px 8px #00000012;
                }
                .chart {
                  width: 900px;
                  max-width: 100%%;
                  height: 420px;
                }
                .chart-small {
                  height: 300px;
                }
                .note { color: #5f6368; }
                li { margin: 8px 0; }
              </style>
            </head>
            <body>
              <h1>%s</h1>

              <section class="summary">
                <p><strong>Similarity by shared tags:</strong> %.1f%%</p>
                <p class="note">
                  Track counts refer to the fetched sample, which is limited to
                  the tracks retrieved for this report.
                </p>
              </section>

              <section class="chart-card">
                <h2>Tracks in fetched sample</h2>
                <div id="tracksChart" class="chart"></div>
              </section>

              <section class="chart-card">
                <h2>Tags shared by both users</h2>
                <div id="tagsChart" class="chart"></div>
                <p class="note">
                  Bar length = listens that came from each user's top artists
                  carrying that tag, so a longer bar means that tag matters more
                  to that listener. Top 15 shared tags are shown.
                </p>
              </section>

              <section class="chart-card">
                <h2>%s: 3 most listened songs</h2>
                <div id="topFirstChart" class="chart chart-small"></div>
                <p class="note">
                  Bar length shows how many plays each song has, so you can
                  compare the three songs directly.
                </p>
              </section>

              <section class="chart-card">
                <h2>%s: 3 most listened songs</h2>
                <div id="topSecondChart" class="chart chart-small"></div>
                <p class="note">
                  Bar length shows how many plays each song has, so you can
                  compare the three songs directly.
                </p>
              </section>

              <h2>Shared tags</h2>
              <p>%s</p>

              <h2>Shared tracks</h2>
              %s

              <h2>Recommendations</h2>
              %s

              <h2>Least played in fetched sample</h2>
              <h3>%s</h3>
              %s
              <h3>%s</h3>
              %s

              <script>
  const tracksRows = %s;
  const tagsRows = %s;
  const topFirstRows = %s;
  const topSecondRows = %s;

  const FIRST_NAME = %s;
  const SECOND_NAME = %s;

  let chartsReady = false;

  google.charts.load('current', { packages: ['corechart'] });
  google.charts.setOnLoadCallback(() => {
    chartsReady = true;
    drawCharts();
  });

  function drawCharts() {
    if (!chartsReady) return;

    const tracksData =
      google.visualization.arrayToDataTable(tracksRows);
    const tagsData =
      google.visualization.arrayToDataTable(tagsRows);
    const topFirstData =
      google.visualization.arrayToDataTable(topFirstRows);
    const topSecondData =
      google.visualization.arrayToDataTable(topSecondRows);

    new google.visualization.ColumnChart(
      document.getElementById('tracksChart')
    ).draw(tracksData, {
      title: 'Tracks fetched per user',
      legend: { position: 'none' },
      vAxis: { title: 'Tracks in sample', minValue: 0 },
      chartArea: { width: '75%%', height: '70%%' }
    });

    new google.visualization.BarChart(
      document.getElementById('tagsChart')
    ).draw(tagsData, {
      title: 'Shared tags (weighted by listens)',
      legend: { position: 'top' },
      hAxis: { title: 'Listens from artists with this tag', minValue: 0 },
      chartArea: { width: '70%%', height: '75%%' }
    });

    const topOptions = (name) => ({
      title: name + ' - plays per song',
      legend: { position: 'none' },
      hAxis: { title: 'Plays', minValue: 0 },
      annotations: { alwaysOutside: true },
      bars: 'horizontal',
      chartArea: { left: '38%%', width: '52%%', height: '70%%' }
    });

    new google.visualization.BarChart(
      document.getElementById('topFirstChart')
    ).draw(topFirstData, topOptions(FIRST_NAME));

    new google.visualization.BarChart(
      document.getElementById('topSecondChart')
    ).draw(topSecondData, topOptions(SECOND_NAME));
  }

  window.addEventListener('resize', drawCharts);
</script>

            </body>
            </html>
            """.formatted(
                pairTitle,
                pairTitle,
                report.tagSimilarity() * 100,
                escape(firstName),
                escape(secondName),
                escape(String.join(", ", report.sharedTags())),
                list(report.sharedTracks()),
                list(report.recommendations()),
                escape(firstName),
                list(report.firstLeastPlayed()),
                escape(secondName),
                list(report.secondLeastPlayed()),
                tracksChartData,
                tagsChartData,
                topFirstChartData,
                topSecondChartData,
                jsString(firstName),
                jsString(secondName)
            );

        String filename = safeFilePart(firstName) + "_vs_"
                + safeFilePart(secondName) + ".html";

        Path file = Path.of("reports", filename).toAbsolutePath();
        Files.writeString(file, html);
        return file;
    }

    private String tracksChartData(ComparisonReport report) throws IOException {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"User", "Tracks fetched"});
        rows.add(new Object[] {
                report.first().username(),
                report.first().tracks().size()
        });
        rows.add(new Object[] {
                report.second().username(),
                report.second().tracks().size()
        });
        return toJson(rows);
    }

    private String tagsChartData(ComparisonReport report) throws IOException {
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {
                "Shared tag",
                report.first().username(),
                report.second().username()
        });

        List<String> topTags = report.sharedTags().stream()
                .sorted(Comparator
                        .comparingLong((String tag) ->
                                (long) report.first().weightOf(tag)
                                        + report.second().weightOf(tag))
                        .reversed()
                        .thenComparing(String.CASE_INSENSITIVE_ORDER))
                .limit(15)
                .toList();

        for (String tag : topTags) {
            rows.add(new Object[] {
                    tag,
                    report.first().weightOf(tag),
                    report.second().weightOf(tag)
            });
        }

        if (rows.size() == 1) {
            rows.add(new Object[] {"No shared tags", 0, 0});
        }

        return toJson(rows);
    }

    /** Top 3 songs by plays for one user: song, plays, bar color, label. */
    private String topSongsChartData(UserProfile user) throws IOException {
        String[] colors = {"#d4af37", "#9aa0a6", "#b87333"};   // gold, silver, bronze

        List<Track> top = user.tracks().stream()
                .filter(track -> track.playCount() >= 0)
                .sorted(Comparator.comparingInt(Track::playCount).reversed())
                .limit(3)
                .toList();

        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {
                "Song",
                "Plays",
                Map.of("role", "style"),
                Map.of("role", "annotation")
        });

        for (int i = 0; i < top.size(); i++) {
            Track track = top.get(i);
            rows.add(new Object[] {
                    "#" + (i + 1) + " " + track.name() + " (" + track.artist() + ")",
                    track.playCount(),
                    "color: " + colors[i],
                    String.valueOf(track.playCount())
            });
        }

        if (top.isEmpty()) {
            rows.add(new Object[] {
                    "No songs with known play counts", 0, "color: #bdc1c6", "0"
            });
        }

        return toJson(rows);
    }

    /** A safe JavaScript string literal (quotes included) for a username. */
    private String jsString(String text) throws IOException {
        return toJson(text);
    }

    private String toJson(Object rows) throws IOException {
        return mapper.writeValueAsString(rows)
                .replace("<", "\\u003c")
                .replace(">", "\\u003e")
                .replace("&", "\\u0026");
    }

    private String list(List<Track> tracks) {
        if (tracks.isEmpty()) {
            return "<p>None found in the fetched sample.</p>";
        }

        StringBuilder html = new StringBuilder("<ul>");

        for (Track track : tracks) {
            String playInfo = track.playCount() < 0
                    ? "play count unavailable"
                    : track.playCount() + " plays";

            html.append("<li>")
                    .append(escape(track.artist()))
                    .append(" — ")
                    .append(escape(track.name()))
                    .append(" (")
                    .append(playInfo)
                    .append(track.loved() ? ", loved" : "")
                    .append(")</li>");
        }

        return html.append("</ul>").toString();
    }

    private String escape(String text) {
        if (text == null) {
            return "";
        }

        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private String safeFilePart(String username) {
        String safe = username.replaceAll("[^A-Za-z0-9._-]", "_");
        return safe.isBlank() ? "user" : safe;
    }
}