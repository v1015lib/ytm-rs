package app.aerimusic.android;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewStartUpConfig;
import java.util.concurrent.*;
import org.json.*;

// Only this private process opens WebView. The player keeps its own main looper.
public final class WebActivity extends Activity {
    private static final String YOUTUBE_HOME = "https://music.youtube.com/";
    static final int MAX_SECONDS = 300;
    private static final ExecutorService STARTUP = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable loadTimeout = () -> failed(getString(R.string.timeout));
    private WebView page;
    private TextView domain, message;
    private View progress, retry;
    private String operation, startUrl;
    private boolean startupFailed;
    private boolean browserReady;
    private boolean blocked;

    static Intent intent(Context context, String operation) {
        return new Intent(context, WebActivity.class).putExtra("operation", operation);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        operation = getIntent().getStringExtra("operation");
        if (state != null || operation == null) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.sign_in);
        domain = findViewById(R.id.domain);
        message = findViewById(R.id.message);
        progress = findViewById(R.id.progress);
        retry = findViewById(R.id.retry);
        retry.setEnabled(false);
        retry.setOnClickListener(v -> load());
        findViewById(R.id.close).setOnClickListener(v -> finish());
        domain.setText(R.string.starting);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            findViewById(R.id.panel).setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets padding = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(padding.left, padding.top, padding.right, padding.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        main.postDelayed(() -> {
            Toast.makeText(this, R.string.expired, Toast.LENGTH_LONG).show();
            finish();
        }, MAX_SECONDS * 1000L);
        main.postDelayed(this::unavailable, 20000);
        findViewById(R.id.panel).postOnAnimation(() -> {
            try { prepare(); }
            catch (RuntimeException | LinkageError e) { unavailable(); }
        });
    }

    private void prepare() {
        if (startupFailed || isFinishing() || isDestroyed()) return;
        Executor executor = task -> STARTUP.execute(() -> {
            try { task.run(); }
            catch (RuntimeException | LinkageError e) { main.post(this::unavailable); }
        });
        WebViewStartUpConfig config = new WebViewStartUpConfig.Builder(executor).build();
        WebViewCompat.startUpWebView(getApplicationContext(), config, result -> {
            if (startupFailed || isFinishing() || isDestroyed()) return;
            try {
                browserReady = true;
                // A previous process may have been killed before its cleanup ran.
                clearBrowser(() -> {
                    if (isFinishing() || isDestroyed() || startupFailed) return;
                    if ("signout".equals(operation)) { finish(); return; }
                    try { openPage(operation); }
                    catch (RuntimeException | LinkageError e) {
                        dropPage();
                        unavailable();
                    }
                });
            } catch (RuntimeException | LinkageError e) {
                dropPage();
                unavailable();
            }
        });
    }

    private void clearBrowser(Runnable after) {
        WebStorage.getInstance().deleteAllData();
        CookieManager.getInstance().removeAllCookies(done -> {
            if (after != null) after.run();
        });
    }

    private void unavailable() {
        if (page != null || isFinishing() || isDestroyed()) return;
        startupFailed = true;
        domain.setText("");
        failed(getText(R.string.renderer_stopped));
        retry.setEnabled(false);
    }

    private void load() {
        if (page == null) return;
        blocked = false;
        page.setVisibility(View.VISIBLE);
        if (loading(startUrl)) page.loadUrl(startUrl);
    }

    private void blockNavigation(String url) {
        if (blocked || page == null || isFinishing()) return;
        blocked = true;
        page.setVisibility(View.INVISIBLE);
        page.stopLoading();
        // A post-verification redirect can arrive after the session is ready.
        // Keep the destination blocked and use only the fixed music origin.
        if ("youtube".equals(operation) && finishYouTubeSignIn()) return;
        String host = WebOrigins.displayHost(url);
        domain.setText(host == null ? "" : host);
        failed(getText(R.string.untrusted_page));
    }

    private boolean finishYouTubeSignIn() {
        String cookies = CookieManager.getInstance().getCookie(YOUTUBE_HOME);
        if (!WebOrigins.hasGoogleSessionCookie(cookies)) return false;
        complete(cookies);
        return true;
    }

    private boolean loading(String url) {
        String host = WebOrigins.trustedHost(operation, url);
        if (blocked) return false;
        if (host == null) {
            blockNavigation(url);
            return false;
        }
        domain.setText(host);
        message.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        main.removeCallbacks(loadTimeout);
        main.postDelayed(loadTimeout, 25000);
        return true;
    }

    private void failed(CharSequence reason) {
        main.removeCallbacks(loadTimeout);
        progress.setVisibility(View.GONE);
        message.setText(reason);
        message.setVisibility(View.VISIBLE);
    }

    private void complete(String value) {
        if (isFinishing() || isDestroyed()) return;
        setResult(RESULT_OK, new Intent().putExtra("result", value));
        finish();
    }

    private void dropPage() {
        if (page == null) return;
        ((FrameLayout) findViewById(R.id.container)).removeView(page);
        page.destroy();
        page = null;
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (page != null) {
            page.stopLoading();
            page.clearCache(true);
        }
        dropPage();
        if (browserReady) clearBrowser(null);
        super.onDestroy();
    }

    private void openPage(String op) {
        boolean google = op.equals("youtube"), lyrics = op.equals("lyrics");
        String home = google ? YOUTUBE_HOME : "https://open.spotify.com/";
        String challenge = "https://lyrics.api.dacubeking.com/challenge";
        WebView view = new WebView(this);
        page = view;
        view.setFilterTouchesWhenObscured(true);
        view.setSaveEnabled(false);
        view.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        view.getSettings().setSafeBrowsingEnabled(true);
        view.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);
        ((FrameLayout) findViewById(R.id.container)).addView(view);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setDomStorageEnabled(true);
        view.getSettings().setAllowFileAccess(false);
        view.getSettings().setAllowContentAccess(false);
        if (Build.VERSION.SDK_INT >= 29) {
            view.setWebViewRenderProcessClient(new WebViewRenderProcessClient() {
                @Override public void onRenderProcessUnresponsive(WebView v, WebViewRenderProcess renderer) {
                    if (v != page || isFinishing()) return;
                    failed(getText(R.string.renderer_stopped));
                    if (renderer != null) renderer.terminate();
                }
                @Override public void onRenderProcessResponsive(WebView v, WebViewRenderProcess renderer) {
                    if (v == page) message.setVisibility(View.GONE);
                }
            });
        }
        view.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                if (v == page && !isFinishing()) loading(url);
            }
            @Override public void onPageCommitVisible(WebView v, String url) {
                if (!url.equals(v.getUrl())) return;
                main.removeCallbacks(loadTimeout);
                progress.setVisibility(View.GONE);
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError error) {
                if (!blocked && req.isForMainFrame()) failed(error.getDescription());
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                dropPage();
                unavailable();
                return true;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                if (blocked || v != page || isFinishing()) return true;
                if (!req.isForMainFrame()) return !"https".equals(req.getUrl().getScheme());
                if (WebOrigins.trustedHost(operation, req.getUrl().toString()) != null) return false;
                blockNavigation(req.getUrl().toString());
                return true;
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (blocked || v != page || isFinishing() || WebOrigins.trustedHost(operation, url) == null) return;
                if (lyrics && challenge.equals(url)) {
                    v.evaluateJavascript("window.addEventListener('message',e=>{if(e.origin===location.origin && e.data && e.data.type==='turnstile-token')window.aeriToken=e.data.token})", null);
                    v.postDelayed(new Runnable() {
                        public void run() {
                            if (isFinishing() || isDestroyed() || v != page || !challenge.equals(v.getUrl())) return;
                            v.evaluateJavascript("window.aeriToken || null", value -> {
                                if (value == null || value.equals("null")) { v.postDelayed(this, 500); return; }
                                try { complete(new JSONArray("[" + value + "]").getString(0)); }
                                catch (JSONException ignored) { finish(); }
                            });
                        }
                    }, 500);
                } else if (google && url.startsWith(home)) {
                    finishYouTubeSignIn();
                } else if (!google && !lyrics && url.startsWith(home)) {
                    String cookies = CookieManager.getInstance().getCookie(home);
                    if (cookies != null) {
                        for (String part : cookies.split(";")) {
                            if (part.trim().startsWith("sp_dc=")) {
                                complete(part.trim().substring(6));
                                return;
                            }
                        }
                    }
                }
            }
        });
        startUrl = lyrics ? challenge : google ?
            "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F" :
            "https://accounts.spotify.com/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F";
        retry.setEnabled(true);
        load();
    }
}
