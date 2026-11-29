package api.data_app;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class Test_connection {
    public static void main(String[] args) throws SQLException {
        String url = System.getenv("DB_URL");
        String user = System.getenv("DB_USER");
        String password = System.getenv("DB_PASSWORD");

        if (url == null || user == null || password == null) {
            throw new IllegalStateException("Set DB_URL, DB_USER, and DB_PASSWORD");
        }

        try (Connection connection = DriverManager.getConnection(url, user, password)) {
            System.out.println("Connected to MySQL!");
        }
    }
}