## Class diagram

```mermaid
classDiagram
    Main ..> AppConfig : loads configuration
    Main ..> Database : creates
    Main ..> ConsoleApp : starts

    ConsoleApp --> InputReader : reads menu input
    ConsoleApp --> ProfileService : fetches profiles
    ConsoleApp --> ComparisonService : compares profiles
    ConsoleApp --> HtmlReportWriter : writes report

    ProfileService --> ListenBrainzClient : fetches listening data
    ProfileService --> UserRepository : saves user
    ProfileService --> TrackRepository : saves tracks and tags

    UserRepository --> Database : uses JDBC
    TrackRepository --> Database : uses JDBC

    ComparisonService --> RecommendationService : gets recommendations
    ComparisonService ..> UserProfile : compares
    ComparisonService ..> ComparisonReport : creates

    UserProfile "1" o-- "\*" Track : contains
    ComparisonReport ..> UserProfile : summarizes comparison
    HtmlReportWriter ..> ComparisonReport : renders as HTML

    class Main
    class AppConfig
    class Database
    class ConsoleApp
    class InputReader
    class ListenBrainzClient
    class ProfileService
    class UserRepository
    class TrackRepository
    class ComparisonService
    class RecommendationService
    class UserProfile
    class Track
    class ComparisonReport
    class HtmlReportWriter

