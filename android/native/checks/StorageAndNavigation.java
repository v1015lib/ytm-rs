package app.aerimusic.android;

import java.security.GeneralSecurityException;
import java.util.Arrays;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

public final class StorageAndNavigation {
    public static void main(String[] args) throws Exception {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        SecretKey key = generator.generateKey();
        for (int length : new int[]{0, 1, 4096, 65535}) {
            byte[] input = new byte[length];
            Arrays.fill(input, (byte) 27);
            byte[] first = AndroidVault.transform(key, "one", input, true);
            byte[] second = AndroidVault.transform(key, "one", input, true);
            if (Arrays.equals(first, second)) throw new AssertionError("Reused record");
            if (!Arrays.equals(input, AndroidVault.transform(key, "one", first, false)))
                throw new AssertionError("Round trip");
            try {
                AndroidVault.transform(key, "two", first, false);
                throw new AssertionError("Wrong record accepted");
            } catch (GeneralSecurityException expected) {}
        }
        if (!"accounts.google.com".equals(WebOrigins.trustedHost("youtube", "https://accounts.google.com/")))
            throw new AssertionError("Expected sign-in host");
        for (String host : new String[]{"youtube.com", "m.youtube.com", "music.youtube.com", "myaccount.google.com"}) {
            if (!host.equals(WebOrigins.trustedHost("youtube", "https://" + host + "/")))
                throw new AssertionError("Expected Google sign-in redirect host: " + host);
        }
        if (!WebActivity.hasGoogleSessionCookie("PREF=one; SAPISID=session; SID=other"))
            throw new AssertionError("Expected completed Google session");
        if (WebActivity.hasGoogleSessionCookie("PREF=one; SAPISID_HINT=session"))
            throw new AssertionError("Accepted a similarly named cookie");
        for (String url : new String[]{"http://accounts.google.com", "https://example.org",
                "https://accounts.google.com:8080/", "file:///tmp/example", "https://open.spotify.com/",
                "https://youtube.com.evil.org/", "https://evil.youtube.com/"}) {
            if (WebOrigins.trustedHost("youtube", url) != null)
                throw new AssertionError("Unexpected navigation");
        }
        System.out.println("Record round trips, record binding, and navigation passed.");
    }
}
