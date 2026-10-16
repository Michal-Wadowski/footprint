package ddns.wadosm.footprint.strava.http;

public enum ExpectedContent {
    HTML_PAGE("text/html"),
    JSON("application/json");

    private final String contentType;

    ExpectedContent(String contentType) {
        this.contentType = contentType;
    }

    boolean matches(String actualContentType) {
        return actualContentType.toLowerCase().startsWith(contentType);
    }

    String contentType() {
        return contentType;
    }
}
