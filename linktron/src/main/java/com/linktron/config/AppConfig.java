package com.linktron.config;

public record AppConfig(String apiKey, String dbUrl, String dbUser, String dbPassword) {
    public static AppConfig fromEnvironment() {
        return new AppConfig(
            required("LASTFM_API_KEY"),
            required("DB_URL"),
            required("DB_USER"),
            required("DB_PASSWORD")
// Em Run -> Run Configurations... -> java application crie e mude o nome da aplicação para AppConfig, dps disso so adicionar o variable para cada "required" e colocar o valor de acordo
// Ex: variable -> DB_URL
//     value    -> jdbc:mysql://localhost:3306/linktron
        );
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing environment variable: " + name);
        }
        return value;
    }
}
