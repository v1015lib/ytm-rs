package app.aerimusic.android;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

final class WebOrigins {
    private WebOrigins() {}

    // Match Session::has_auth_cookie in src/webmusic.rs. Rust still checks the
    // candidate with YouTube before treating the account as signed in.
    static boolean hasGoogleSessionCookie(String cookies) {
        if (cookies == null) return false;
        for (String part : cookies.split(";")) {
            String cookie = part.trim();
            if ((cookie.startsWith("SAPISID=") || cookie.startsWith("__Secure-1PAPISID="))
                    && cookie.length() > cookie.indexOf('=') + 1) return true;
        }
        return false;
    }

    // The address bar and the navigation check must use the same parser.
    static String trustedHost(String operation, String url) {
        if (url == null) return null;
        try {
            URI uri = new URI(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) return null;
            String host = uri.getHost();
            if (host == null) return null;
            host = host.toLowerCase(Locale.ROOT);
            switch (operation) {
                case "youtube":
                    switch (host) {
                        case "accounts.google.com":
                        case "accounts.youtube.com":
                        case "consent.google.com":
                        case "consent.youtube.com":
                        case "myaccount.google.com":
                        case "youtube.com":
                        case "m.youtube.com":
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

    static String displayHost(String url) {
        if (url == null) return null;
        try {
            String host = new URI(url).getHost();
            return host == null ? null : host.toLowerCase(Locale.ROOT);
        } catch (URISyntaxException e) {
            return null;
        }
    }
}
