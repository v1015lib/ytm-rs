package app.aerimusic.android;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.system.Os;
import android.view.*;
import java.util.concurrent.atomic.AtomicReference;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;

public final class AeriActivity extends NativeActivity {
    private final AtomicReference<ArrayBlockingQueue<String>> pending = new AtomicReference<>();
    private int webRequest = 100;
    private ArrayBlockingQueue<String> webOwner;
    private final ExecutorService copies = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean vaultWarning = new java.util.concurrent.atomic.AtomicBoolean();

    // Called synchronously by the native vault, never by an external activity.
    public byte[] protectRecord(String name, byte[] data, boolean encrypt) {
        try {
            return AndroidVault.transform(name, data, encrypt);
        } catch (java.security.GeneralSecurityException | IOException | RuntimeException e) {
            if (vaultWarning.compareAndSet(false, true)) {
                runOnUiThread(() -> Toast.makeText(this, R.string.vault_failed, Toast.LENGTH_LONG).show());
            }
            return null;
        }
    }

    @Override public void onCreate(Bundle state) {
        try {
            Os.setenv("HOME", getFilesDir().getAbsolutePath(), true);
            Os.setenv("YTM_DATA_DIR", getFilesDir().getAbsolutePath(), true);
            Os.setenv("TMPDIR", getCacheDir().getAbsolutePath(), true);
            Os.setenv("RUST_MIN_STACK", "16777216", true);
            File music = getExternalFilesDir(Environment.DIRECTORY_MUSIC);
            if (music != null) Os.setenv("YTM_MUSIC_DIR", music.getAbsolutePath(), true);
        } catch (android.system.ErrnoException e) { throw new IllegalStateException(e); }
        System.loadLibrary("aeri");
        super.onCreate(state);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
    }

    // Only the app's native threads call this. Blocking operations are dispatched
    // by Aeri on worker threads and the Android main looper stays responsive.
    public String aeriRequest(String op, String value) {
        switch (op) {
            case "accent":
                if (Build.VERSION.SDK_INT < 31) return "";
                return getColor(android.R.color.system_accent1_200) + "," +
                    getColor(android.R.color.system_accent1_700);
            case "background":
                runOnUiThread(() -> moveTaskToBack(true));
                return "";
            case "display":
                runOnUiThread(() -> {
                    if ("on".equals(value)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                });
                return "";
            case "error":
                runOnUiThread(() -> Toast.makeText(this, value, Toast.LENGTH_LONG).show());
                return "";
            case "open":
                runOnUiThread(() -> {
                    Uri uri = Uri.parse(value);
                    if ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                        catch (ActivityNotFoundException ignored) {}
                    }
                });
                return "";
            case "signout":
                runOnUiThread(() -> startActivity(WebActivity.intent(this, op)));
                return "";
            case "media":
                runOnUiThread(() -> PlayerService.update(this, value));
                return "";
        }
        // Never block the main looper or a second caller behind an open window.
        if (Looper.myLooper() == Looper.getMainLooper()) return "";
        ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(1);
        if (!pending.compareAndSet(null, queue)) return "";
        boolean web = op.equals("youtube") || op.equals("spotify") || op.equals("lyrics");
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || pending.get() != queue) {
                queue.offer("");
                return;
            }
            try {
                if (web) {
                    webRequest = webRequest == 65535 ? 100 : webRequest + 1;
                    webOwner = queue;
                    startActivityForResult(WebActivity.intent(this, op), webRequest);
                } else {
                    files(op, new JSONObject(value), queue);
                }
            } catch (Exception e) {
                queue.offer("");
                Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show();
            }
        });
        try {
            if (!web) return queue.take();
            String result = queue.poll(WebActivity.MAX_SECONDS + 10, TimeUnit.SECONDS);
            return result == null ? "" : result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        } finally {
            pending.compareAndSet(queue, null);
        }
    }

    private void files(String op, JSONObject args, ArrayBlockingQueue<String> queue) throws Exception {
        if (op.equals("save") || op.equals("folder")) {
            boolean save = op.equals("save");
            File dir = getExternalFilesDir(save ? Environment.DIRECTORY_DOCUMENTS : Environment.DIRECTORY_MUSIC);
            if (dir == null) { queue.offer(""); return; }
            File target = save ? new File(dir, new File(args.getString("name")).getName()) : dir;
            new AlertDialog.Builder(this).setTitle(args.getString("title")).setMessage(target.getPath())
                .setPositiveButton(android.R.string.ok, (d, w) -> queue.offer(new JSONArray().put(target.getPath()).toString()))
                .setNegativeButton(android.R.string.cancel, (d, w) -> queue.offer(""))
                .setOnCancelListener(d -> queue.offer("")).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(op.equals("files") ? "audio/*" : args.getJSONArray("extensions").toString().contains("png") ? "image/*" : "*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, op.equals("files"));
        startActivityForResult(intent, 42);
    }

    @Override protected void onActivityResult(int request, int code, Intent intent) {
        super.onActivityResult(request, code, intent);
        ArrayBlockingQueue<String> queue = pending.get();
        if (queue == null) return;
        if (request == webRequest && webOwner == queue) {
            webOwner = null;
            String result = code == RESULT_OK && intent != null ? intent.getStringExtra("result") : null;
            queue.offer(result == null ? "" : result);
            return;
        }
        if (request != 42 || webOwner == queue) return;
        if (code != RESULT_OK || intent == null) { queue.offer(""); return; }
        copies.execute(() -> {
            JSONArray paths = new JSONArray();
            ClipData items = intent.getClipData();
            try {
                for (int i = 0; i < (items == null ? 1 : items.getItemCount()); i++) {
                    Uri uri = items == null ? intent.getData() : items.getItemAt(i).getUri();
                    if (uri == null || !"content".equals(uri.getScheme())) continue;
                    ContentResolver resolver = getContentResolver();
                    try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                        if (cursor == null || !cursor.moveToFirst()) continue;
                        String name = new File(cursor.getString(0)).getName();
                        if (name.isEmpty() || name.equals(".") || name.equals("..")) continue;
                        File dir = new File(getCacheDir(), java.util.UUID.randomUUID().toString());
                        if (!dir.mkdir()) continue;
                        File file = new File(dir, name);
                        try (InputStream in = resolver.openInputStream(uri); OutputStream out = new FileOutputStream(file)) {
                            byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                        }
                        paths.put(file.getPath());
                    }
                }
            } catch (Exception e) { aeriRequest("error", e.toString()); }
            finally { queue.offer(paths.toString()); }
        });
    }

    @Override protected void onDestroy() {
        ArrayBlockingQueue<String> queue = pending.getAndSet(null);
        if (queue != null) queue.offer("");
        copies.shutdownNow();
        stopService(new Intent(this, PlayerService.class));
        super.onDestroy();
    }
}
