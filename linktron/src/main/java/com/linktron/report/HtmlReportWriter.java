package com.linktron.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linktron.model.ComparisonReport;
import com.linktron.model.Track;

import java.io.IOException;
import java.nio.file.*;

public final class HtmlReportWriter {
    private final ObjectMapper mapper = new ObjectMapper();

    public Path write(ComparisonReport report) throws IOException {
        Files.createDirectories(Path.of("reports"));

        String chartData = mapper.writeValueAsString(new Object[] {
            new Object[] {"User", "Tracks"},
            new Object[] {report.first().username(), report.first().tracks().size()},
            new Object[] {report.second().username(), report.second().tracks().size()}
        }).replace("<", "\\u003c");

        String html = """
            <!doctype html>
            <html><head><meta charset="utf-8">
            <title>Linktron comparison</title>
            <script src="https://www.gstatic.com/charts/loader.js"></script>
            </head><body>
            <h1>Music comparison</h1>
            <p>Similarity by shared tags: %.1f%%</p>
            <div id="pie" style="width:700px;height:400px"></div>
            <div id="bar" style="width:700px;height:400px"></div>
            <h2>Shared tags</h2><p>%s</p>
            <h2>Shared tracks</h2>%s
            <h2>Recommendations</h2>%s
            <h2>Least played in fetched sample</h2>
            <h3>%s</h3>%s
            <h3>%s</h3>%s
            <script>
              google.charts.load('current', {packages:['corechart']});
              google.charts.setOnLoadCallback(draw);
              function draw() {
                const data = google.visualization.arrayToDataTable(%s);
                new google.visualization.PieChart(document.getElementById('pie'))
                  .draw(data, {title:'Fetched tracks'});
                new google.visualization.BarChart(document.getElementById('bar'))
                  .draw(data, {title:'Fetched tracks', legend:{position:'none'}});
              }
            </script></body></html>
            """.formatted(
                report.tagSimilarity() * 100,
                escape(String.join(", ", report.sharedTags())),
                list(report.sharedTracks()),
                list(report.recommendations()),
                escape(report.first().username()), list(report.firstLeastPlayed()),
                escape(report.second().username()), list(report.secondLeastPlayed()),
                chartData
            );
        
        String firstName = report.first().username();
        String secondName = report.second().username();
        String pairTitle = escape(firstName) + " × " + escape(secondName);

        html = html
            .replace("<title>Linktron comparison</title>",
                     "<title>" + pairTitle + " | Linktron</title>")
            .replace("<h1>Music comparison</h1>",
                     "<h1>" + pairTitle + "</h1>");


        String filename = safeFilePart(firstName) + "_vs_"
        				+ safeFilePart(secondName) + ".html";
        Path file = Path.of("reports", filename).toAbsolutePath();

        Files.writeString(file, html);
        return file;
    }

    private String list(java.util.List<Track> tracks) {
        if (tracks.isEmpty()) return "<p>None found in the fetched sample.</p>";
        StringBuilder html = new StringBuilder("<ul>");
        for (Track track : tracks) {
        	String playInfo = track.playCount() < 0
        		    ? "play count unavailable"
        		    : track.playCount() + " plays";

        		html.append("<li>")
        		    .append(escape(track.artist())).append(" — ")
        		    .append(escape(track.name())).append(" (")
        		    .append(playInfo)
        		    .append(track.loved() ? ", loved" : "")
        		    .append(")</li>");

        }
        return html.append("</ul>").toString();
    }

    private String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace("\"", "&quot;")
            .replace("'", "&#39;");
    }
    private String safeFilePart(String username) {
        String safe = username.replaceAll("[^A-Za-z0-9._-]", "_");
        return safe.isBlank() ? "user" : safe;
    }
}
