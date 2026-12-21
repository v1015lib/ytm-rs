package app.aerimusic.android;

import java.net.URI;
import java.net.URISyntaxException;

final class WebOrigins {
    private WebOrigins() {}

    // The address bar and the navigation check must use the same parser.
    static String trustedHost(String operation, String url) {
        if (url == null) return null;
        try {
            URI uri = new URI(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) return null;
            String host = uri.getHost();
            if (host == null) return null;
            switch (operation) {
                case "youtube":
                    switch (host) {
                        case "accounts.google.com":
                        case "accounts.youtube.com":
                        case "consent.google.com":
                        case "consent.youtube.com":
                        case "www.youtube.com":
                        case "music.youtube.com":
                            return host;
                        default: return null;
                    }
                case "spotify":
                    return "accounts.spotify.com".equals(host) || "open.spotify.com".equals(host)
                            || "www.spotify.com".equals(host) ? host : null;
                case "lyrics":
                    return "lyrics.api.dacubeking.com".equals(host) ? host : null;
                default:
                    return null;
            }
        } catch (URISyntaxException e) {
            return null;
        }
    }
}
