package cc.huxiao.netdisk;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 在线更新：releases.atom 优先（直连→gh-proxy 镜像），api.github.com 回退。 */
public class UpdateManager {
    static final String REPO = "zsl670324/huxiao-netdisk";
    static final String ASSET = "huxiao-netdisk.apk";
    static final String[] MIRRORS = {"", "https://gh-proxy.com/", "https://ghfast.top/"};

    static class Release { String version; String notes; String apkUrl; }
    static class Result { Release release; String error; } // error: null/ratelimit/timeout

    static String currentVersion(Activity a) {
        try { return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; }
        catch (Exception e) { return "0"; }
    }

    static int compareVer(String a, String b) {
        String[] x = a.replaceAll("[^0-9.]", "").split("\\.");
        String[] y = b.replaceAll("[^0-9.]", "").split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
            int yi = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (xi != yi) return xi - yi;
        }
        return 0;
    }

    static String httpGet(String url, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("User-Agent", "huxiao-netdisk");
        c.setRequestProperty("Accept", "application/atom+xml, application/json");
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String body = in == null ? "" : new String(readAll(in), StandardCharsets.UTF_8);
        if (code == 403 || code == 429) throw new Exception("RATELIMIT");
        if (code >= 400) throw new Exception("HTTP " + code);
        return body;
    }

    static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384]; int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    static String strip(String s) {
        if (s == null) return "";
        s = s.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
             .replace("&quot;", "\"").replace("&#39;", "'");
        s = s.replaceAll("(?i)<li[^>]*>", "\n• ");
        s = s.replaceAll("(?s)<[^>]+>", "\n");
        s = s.replaceAll("(?m)^#{1,6}\\s*", "").replace("**", "").replace("`", "");
        s = s.replaceAll("\\n{3,}", "\n\n").trim();
        return s;
    }

    static Release parseAtom(String xml) {
        Matcher m = Pattern.compile("(?s)<entry>(.*?)</entry>").matcher(xml);
        if (!m.find()) return null;
        String e = m.group(1);
        Release r = new Release();
        Matcher vm = Pattern.compile("releases/tag/v([0-9][0-9.]*)").matcher(e);
        if (!vm.find()) return null;
        r.version = vm.group(1);
        Matcher cm = Pattern.compile("(?s)<content[^>]*>(.*?)</content>").matcher(e);
        r.notes = cm.find() ? strip(cm.group(1)) : "";
        r.apkUrl = "https://github.com/" + REPO + "/releases/download/v" + r.version + "/" + ASSET;
        return r;
    }

    static Release parseApi(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        Release r = new Release();
        r.version = o.getString("tag_name").replaceFirst("^v", "");
        r.notes = strip(o.optString("body", ""));
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (ASSET.equals(a.optString("name"))) {
                    r.apkUrl = a.optString("browser_download_url");
                    break;
                }
            }
        }
        if (r.apkUrl == null || r.apkUrl.isEmpty())
            r.apkUrl = "https://github.com/" + REPO + "/releases/download/v" + r.version + "/" + ASSET;
        return r;
    }

    static Result fetch() {
        Result res = new Result();
        boolean rateLimited = false;
        // 1) releases.atom 直连→镜像，每条重试一次
        for (String mirror : MIRRORS) {
            for (int attempt = 0; attempt < 2; attempt++) {
                try {
                    String xml = httpGet(mirror + "https://github.com/" + REPO + "/releases.atom", 10000);
                    Release r = parseAtom(xml);
                    if (r != null) { res.release = r; return res; }
                } catch (Exception e) {
                    if ("RATELIMIT".equals(e.getMessage())) rateLimited = true;
                }
            }
        }
        // 2) api.github.com 回退
        try {
            String json = httpGet("https://api.github.com/repos/" + REPO + "/releases/latest", 10000);
            res.release = parseApi(json);
            return res;
        } catch (Exception e) {
            if ("RATELIMIT".equals(e.getMessage())) rateLimited = true;
        }
        res.error = rateLimited ? "ratelimit" : "timeout";
        return res;
    }

    /** silent=true 启动静默检查：无新版/失败都不打扰。 */
    static void check(Activity a, boolean silent) {
        new Thread(() -> {
            Result res = fetch();
            a.runOnUiThread(() -> {
                if (a.isFinishing()) return;
                if (res.release == null) {
                    if (!silent) Toast.makeText(a,
                        "ratelimit".equals(res.error)
                            ? "检查更新被限流，请稍后再试"
                            : "检查更新超时，请检查网络后重试",
                        Toast.LENGTH_LONG).show();
                    return;
                }
                String cur = currentVersion(a);
                if (compareVer(res.release.version, cur) <= 0) {
                    if (!silent) Toast.makeText(a, "已是最新版 v" + cur, Toast.LENGTH_LONG).show();
                    return;
                }
                String notes = res.release.notes.isEmpty() ? "（无更新说明）" : res.release.notes;
                if (notes.length() > 800) notes = notes.substring(0, 800) + "…";
                if (a instanceof MainActivity) {
                    MainActivity ma = (MainActivity) a;
                    android.widget.ScrollView sv = new android.widget.ScrollView(a);
                    sv.addView(ma.tv(notes, 15, ma.cMuted(), false));
                    ma.glassDialog("发现新版 v" + res.release.version + "（当前 v" + cur + "）",
                        sv, "下载更新", () -> download(a, res.release),
                        "以后再说", null, true);
                } else {
                    new AlertDialog.Builder(a)
                        .setTitle("发现新版 v" + res.release.version + "（当前 v" + cur + "）")
                        .setMessage(notes)
                        .setPositiveButton("下载更新", (d, w) -> download(a, res.release))
                        .setNegativeButton("以后再说", null)
                        .show();
                }
            });
        }).start();
    }

    static void download(Activity a, Release r) {
        final android.widget.ProgressBar bar =
            new android.widget.ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        final android.app.Dialog pd;
        if (a instanceof MainActivity) {
            MainActivity ma = (MainActivity) a;
            android.widget.LinearLayout box = new android.widget.LinearLayout(a);
            box.setOrientation(android.widget.LinearLayout.VERTICAL);
            box.addView(bar, new android.widget.LinearLayout.LayoutParams(-1, ma.dp(10)));
            final android.widget.TextView pct = ma.tv("0%", 14, ma.cMuted(), false);
            pct.setPadding(0, ma.dp(10), 0, 0);
            box.addView(pct);
            bar.setTag(pct);
            pd = ma.glassDialog("下载更新 v" + r.version, box, null, null, null, null, false);
        } else {
            ProgressDialog p = new ProgressDialog(a);
            p.setTitle("下载更新 v" + r.version);
            p.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
            p.setMax(100); p.setCancelable(false); p.show();
            pd = p;
        }
        new Thread(() -> {
            File out = new File(a.getCacheDir(), "update.apk");
            Exception last = null;
            for (String mirror : MIRRORS) {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(mirror + r.apkUrl).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", "huxiao-netdisk");
                    int code = c.getResponseCode();
                    if (code >= 400) throw new Exception("HTTP " + code);
                    long total = c.getContentLengthLong();
                    try (InputStream in = c.getInputStream();
                         FileOutputStream fos = new FileOutputStream(out)) {
                        byte[] buf = new byte[65536]; long done = 0; int n;
                        while ((n = in.read(buf)) > 0) {
                            fos.write(buf, 0, n); done += n;
                            if (total > 0) {
                                int pct = (int) (done * 100 / total);
                                a.runOnUiThread(() -> {
                                    bar.setProgress(pct);
                                    Object tag = bar.getTag();
                                    if (tag instanceof android.widget.TextView)
                                        ((android.widget.TextView) tag).setText(pct + "%");
                                });
                            }
                        }
                    }
                    if (out.length() < 100000) throw new Exception("文件不完整");
                    a.runOnUiThread(() -> { pd.dismiss(); install(a, out); });
                    return;
                } catch (Exception e) { last = e; }
            }
            Exception err = last;
            a.runOnUiThread(() -> {
                pd.dismiss();
                Toast.makeText(a, "下载更新失败：" + (err == null ? "" : err.getMessage()),
                    Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    static void install(Activity a, File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".fileprovider", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(a, "无法打开安装器：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
