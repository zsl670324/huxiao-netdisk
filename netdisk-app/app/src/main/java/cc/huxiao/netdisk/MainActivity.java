package cc.huxiao.netdisk;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.matrix.prismal.PrismalFrameLayout;
import com.matrix.prismal.PrismalLiquidGlass;
import com.matrix.prismal.PrismalTabBar;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    static final String DEFAULT_BASE = "";
    // 网盘管理页路径：服务端根路径现为「临时上传」页，网盘本体（密码页/文件列表）在 ?admin=1。
    // 页面 HTML（登录检测、文件列表解析）必须请求管理页；下载/分享/分块等功能接口仍走根入口。
    String pageUrl() {
        String b = base();
        return b.contains("?") ? b : b + "?admin=1";
    }
    String base() {
        String b = prefs.getString("serverUrl", DEFAULT_BASE).trim();
        if (b.isEmpty()) return "";
        return b.endsWith("/") ? b : b + "/";
    }
    boolean hasServer() { return !base().isEmpty(); }
    String serverLabel() { return hasServer() ? "后台：" + base() : "请先填写后台网址"; }
    static final int CHUNK = 5 * 1024 * 1024;
    static long TOTAL_BYTES = 0; static long FREE_BYTES = 0;
    final ExecutorService io = Executors.newSingleThreadExecutor();
    SharedPreferences prefs;
    String cookie = "";
    boolean autoTried = false;
    boolean dark = false;
    int pageMode = 0; // 0全部 1图片 2传输 3设置
    int sortMode = 0; // 0时间新 1时间旧 2名称升 3名称降 4大小大 5大小小
    int displayMode = 0; // 0列表 1网格 2紧凑
    int category = 0; // 0全部 1图片 2视频 3文档 4压缩包 5音频 6其他
    String searchQuery = "";
    List<Item> lastItems = new ArrayList<>();
    String lastUsed = "";
    final Set<String> selected = new HashSet<>();
    final List<Task> tasks = new ArrayList<>();

    LinearLayout root, listBox, settingsBox, transferBox, batchBar, categoryRow;
    RecyclerView listView;
    ScrollView contentScroll;
    LinearLayout contentInner;
    FileAdapter fileAdapter;
    final List<Object> listRows = new ArrayList<>(); // String=date header, Item=file card
    FrameLayout bottomNav;
    View navPill;
    LinearLayout navRow;
    TextView title, subtitle, status, capacityText;
    ProgressBar progress, capacityBar;
    View ringView;
    Button[] navBtns = new Button[4];
    View capCard, catScrollV, actionsRow, batchScrollV;
    ImageView[] navIcons = new ImageView[4];
    View fab;
    FrameLayout pageRootView, loginPage;
    PrismalTabBar tabBar;
    boolean tabSyncing = false;
    TextView[] navLabelsTv = new TextView[4];
    EditText searchField;

    static class Item { String name, sizeStr, timeStr; boolean shared; }
    static class Task {
        String name; Uri uri; long size; int percent; String state = "等待中";
        String speed = ""; volatile boolean cancelled = false; volatile boolean paused = false; boolean done = false, failed = false; boolean isDownload = false;
    }

    // theme colors
    int cBg() { return dark ? 0xFF07114A : 0xFFEAF2FF; }
    int cCard() { return dark ? 0x52708CFF : 0xBFFFFFFF; }
    int cText() { return dark ? 0xFFFFFFFF : 0xFF101C4A; }
    int cMuted() { return dark ? 0xFFC3D2FF : 0xFF5B6890; }
    int cAccent() { return dark ? 0xFF29C9FF : 0xFF2868FF; }
    int cChip() { return dark ? 0x3D8FA8FF : 0xFFDFE8FF; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("netdisk", MODE_PRIVATE);
        if (android.os.Build.VERSION.SDK_INT >= 33
            && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }
        sortMode = prefs.getInt("sortMode", 0);
        displayMode = 0; // 统一列表显示，图片页三列网格
        int theme = prefs.getInt("themeMode", 0);
        boolean sysDark = (getResources().getConfiguration().uiMode
            & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        dark = theme == 2 || (theme == 0 && sysDark);
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (!dark) getWindow().getDecorView().setSystemUiVisibility(
            android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            getSharedPreferences("netdisk", MODE_PRIVATE).edit().putString("crash", sw.toString()).commit();
            System.exit(1);
        });
        cookie = prefs.getString("cookie", "");
        buildUi();
        String crash = prefs.getString("crash", "");
        if (!crash.isEmpty()) {
            prefs.edit().remove("crash").apply();
            TextView msg = tv(crash.length() > 1500 ? crash.substring(0, 1500) : crash, 11, cMuted(), false);
            ScrollView sv = new ScrollView(this); sv.addView(msg);
            glassDialog("上次闪退原因（截图发我）", sv, "知道了", this::startSession, null, null, true);
            return;
        }
        startSession();
        UpdateManager.check(this, true);
    }

    void startSession() {
        if (!cookie.isEmpty()) refresh();
        else {
            String saved = prefs.getString("password", "");
            if (!saved.isEmpty()) { autoTried = true; login(prefs.getString("username", "admin"), saved); }
            else showLogin();
        }
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius)); return g;
    }
    GradientDrawable glassBg(int radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            dark ? new int[]{0x4DA9C4FF, 0x1F6A7CFF, 0x337656FF} : new int[]{0xE6FFFFFF, 0x99E3EDFF, 0xB3EDE7FF});
        g.setCornerRadius(dp(radius));
        g.setStroke(Math.max(1, dp(1)), dark ? 0x669FD8FF : 0xCCFFFFFF);
        return g;
    }
    GradientDrawable accentGlassBg(int radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xF229C9FF, 0xF22868FF, 0xF27656FF});
        g.setCornerRadius(dp(radius));
        g.setStroke(Math.max(1, dp(1)), 0x88FFFFFF);
        return g;
    }
    // Wrap a view in a Prismal liquid-glass surface; falls back to a glass drawable.
    View glassWrap(View child, int radius) { return glassWrap(child, radius, false); }
    View glassWrap(View child, int radius, boolean keepBgFill) {
        try {
            PrismalFrameLayout glass = new PrismalFrameLayout(this);
            if (!keepBgFill) child.setBackgroundColor(Color.TRANSPARENT);
            glass.addView(child, new FrameLayout.LayoutParams(-1, keepBgFill ? -1 : -2));
            PrismalLiquidGlass.applyBase(glass);
            glass.setCornerRadius(dp(radius));
            glass.setBlurRadius(3f);
            glass.setChromaticAberration(0.35f);
            glass.setGlassColor(dark ? 0x2E5B7CFF : 0x33FFFFFF);
            glass.post(() -> { try { glass.updateBackground(); } catch (Throwable ignored) {} });
            return glass;
        } catch (Throwable e) {
            if (child.getParent() != null) ((ViewGroup) child.getParent()).removeView(child);
            child.setBackground(glassBg(radius));
            return child;
        }
    }
    android.graphics.drawable.Drawable meshBg() {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            dark ? new int[]{0xFF0B2A8F, 0xFF060D3D, 0xFF2A1273}
                 : new int[]{0xFFD6EAFF, 0xFFF3F7FF, 0xFFE6DEFF});
        GradientDrawable blob1 = new GradientDrawable();
        blob1.setShape(GradientDrawable.OVAL);
        blob1.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        blob1.setGradientRadius(dp(320));
        blob1.setGradientCenter(0.12f, 0.08f);
        blob1.setColors(dark ? new int[]{0xB329C9FF, 0x0029C9FF} : new int[]{0x809DB8FF, 0x009DB8FF});
        GradientDrawable blob2 = new GradientDrawable();
        blob2.setShape(GradientDrawable.OVAL);
        blob2.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        blob2.setGradientRadius(dp(360));
        blob2.setGradientCenter(0.92f, 0.55f);
        blob2.setColors(dark ? new int[]{0xB37656FF, 0x007656FF} : new int[]{0x73D9B8FF, 0x00D9B8FF});
        GradientDrawable blob3 = new GradientDrawable();
        blob3.setShape(GradientDrawable.OVAL);
        blob3.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        blob3.setGradientRadius(dp(300));
        blob3.setGradientCenter(0.25f, 0.95f);
        blob3.setColors(dark ? new int[]{0x802868FF, 0x002868FF} : new int[]{0x66B8F0E0, 0x00B8F0E0});
        return new android.graphics.drawable.LayerDrawable(
            new android.graphics.drawable.Drawable[]{base, blob1, blob2, blob3});
    }
    Button btn(String text, boolean primary) {
        Button btn = new Button(this);
        btn.setText(text); btn.setAllCaps(false); btn.setTextSize(14);
        btn.setTextColor(primary ? Color.WHITE : cAccent());
        btn.setBackground(primary ? accentGlassBg(999) : glassBg(999));
        btn.setPadding(dp(16), dp(10), dp(16), dp(10));
        btn.setMinHeight(dp(44)); btn.setMinimumHeight(dp(44));
        btn.setIncludeFontPadding(false);
        btn.setStateListAnimator(null); btn.setElevation(0); btn.setTranslationZ(0);
        btn.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            float k = a == android.view.MotionEvent.ACTION_DOWN ? 0.96f : 1f;
            if (a != android.view.MotionEvent.ACTION_MOVE) v.animate().scaleX(k).scaleY(k).setDuration(120).start();
            return false;
        });
        return btn;
    }
    TextView tv(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    void buildUi() {
        // 固定页面：整体不随内容滚动，只有文件列表 RecyclerView 可滑动
        FrameLayout pageRoot = new FrameLayout(this);
        pageRootView = pageRoot;
        pageRoot.setBackground(meshBg());
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        pageRoot.addView(page, new FrameLayout.LayoutParams(-1, -1));
        final Runnable refreshNavGlass = () -> {
            if (tabBar != null) try { tabBar.updateBackground(); } catch (Throwable ignored) {}
        };
        // ---- 固定顶部栏 ----
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(28), dp(16), dp(4));
        page.addView(root, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        title = tv("虎啸网盘", 30, cText(), true);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button updateBtn = btn("检查更新 v" + UpdateManager.currentVersion(this), false);
        updateBtn.setOnClickListener(v -> UpdateManager.check(this, false));
        titleRow.addView(updateBtn);
        root.addView(titleRow);
        subtitle = tv("私有云盘", 14, cMuted(), false);
        subtitle.setPadding(0, dp(4), 0, dp(14));
        root.addView(subtitle);

        // capacity card
        LinearLayout cap = new LinearLayout(this);
        cap.setOrientation(LinearLayout.HORIZONTAL);
        cap.setGravity(Gravity.CENTER_VERTICAL);
        cap.setPadding(dp(16), dp(16), dp(18), dp(16));
        ringView = new View(this) {
            final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                int pct = capacityBar == null ? 0 : capacityBar.getProgress();
                float in = dp(5), w = getWidth(), h = getHeight();
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(dp(8));
                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                p.setColor(0x557FA8FF);
                c.drawArc(in, in, w - in, h - in, 0, 360, false, p);
                p.setColor(0xFF29C9FF);
                c.drawArc(in, in, w - in, h - in, -90, pct * 3.6f, false, p);
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(cText());
                p.setTextSize(dp(18));
                p.setTextAlign(android.graphics.Paint.Align.CENTER);
                p.setFakeBoldText(true);
                c.drawText(pct + "%", w / 2, h / 2 - (p.ascent() + p.descent()) / 2, p);
            }
        };
        cap.addView(ringView, lp(dp(76), dp(76)));
        LinearLayout capCol = new LinearLayout(this);
        capCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, -2, 1);
        colLp.leftMargin = dp(16);
        cap.addView(capCol, colLp);
        capacityText = tv("存储空间加载中…", 14, cText(), true);
        capCol.addView(capacityText);
        capacityBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        capacityBar.setMax(100);
        LinearLayout.LayoutParams cbLp = lp(-1, dp(8)); cbLp.topMargin = dp(10);
        capacityBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF29C9FF));
        capacityBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x887FA8FF));
        capCol.addView(capacityBar, cbLp);
        // 修复：PrismalFrameLayout 在固定布局（AT_MOST 测量）下不遵守 WRAP_CONTENT，
        // 会撑满整个可用高度，把 RecyclerView(weight=1) 压成 0 高 → 首页列表空白。
        // 容量卡改用视觉几乎一致的渐变玻璃底，不再走 Prismal。
        cap.setBackground(glassBg(26));
        capCard = cap;
        root.addView(capCard);

        // search
        searchField = new EditText(this);
        searchField.setHint("搜索文件名或扩展名");
        searchField.setTextSize(15);
        searchField.setTextColor(cText());
        searchField.setHintTextColor(cMuted());
        searchField.setBackground(glassBg(999));
        searchField.setPadding(dp(18), dp(12), dp(18), dp(12));
        searchField.setSingleLine(true);
        LinearLayout.LayoutParams sLp = lp(-1, -2); sLp.topMargin = dp(14);
        root.addView(searchField, sLp);
        final long[] lastType = {0};
        searchField.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) {
                searchQuery = e.toString().trim().toLowerCase(Locale.US);
                long now = System.currentTimeMillis();
                lastType[0] = now;
                searchField.postDelayed(() -> {
                    if (lastType[0] == now) render(lastItems, lastUsed);
                }, 300);
            }
        });

        // categories
        categoryRow = new LinearLayout(this);
        categoryRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] cats = {"全部", "图片", "视频", "文档", "压缩包", "音频", "其他"};
        for (int i = 0; i < cats.length; i++) {
            final int idx = i;
            Button chip = btn(cats[i], i == 0);
            chip.setOnClickListener(v -> { category = idx; refreshCategoryChips(); render(lastItems, lastUsed); });
            LinearLayout.LayoutParams clp = lp(-2, -2);
            if (i > 0) clp.leftMargin = dp(8);
            categoryRow.addView(chip, clp);
        }
        HorizontalScrollView catScroll = new HorizontalScrollView(this);
        catScroll.setHorizontalScrollBarEnabled(false);
        catScroll.addView(categoryRow);
        LinearLayout.LayoutParams catLp = lp(-1, -2); catLp.topMargin = dp(12);
        catScrollV = catScroll;
        root.addView(catScroll, catLp);

        // actions
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button upload = btn("上传文件", true);
        upload.setOnClickListener(v -> pickFile());
        Button refreshBtn = btn("刷新", false);
        refreshBtn.setOnClickListener(v -> refresh());
        actions.addView(upload);
        LinearLayout.LayoutParams aLp = lp(-2, -2); aLp.leftMargin = dp(10);
        actions.addView(refreshBtn, aLp);
        LinearLayout.LayoutParams actLp = lp(-1, -2); actLp.topMargin = dp(12);
        actionsRow = actions;
        actions.setVisibility(View.GONE);
        root.addView(actions, actLp);

        // batch bar
        batchBar = new LinearLayout(this);
        batchBar.setOrientation(LinearLayout.HORIZONTAL);
        batchBar.setVisibility(View.GONE);
        batchBar.setBackground(glassBg(24));
        batchBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        Button bDl = btn("批量下载", true);
        bDl.setOnClickListener(v -> batchDownload());
        Button bShare = btn("批量分享", false);
        bShare.setOnClickListener(v -> batchShare());
        Button bDel = btn("批量删除", false);
        bDel.setTextColor(0xFFE5484D);
        bDel.setOnClickListener(v -> batchDelete());
        Button bCancel = btn("取消", false);
        bCancel.setOnClickListener(v -> { selected.clear(); render(lastItems, lastUsed); });
        batchBar.addView(bDl);
        batchBar.addView(bShare, aLp); batchBar.addView(bDel, aLp); batchBar.addView(bCancel, aLp);
        HorizontalScrollView batchScroll = new HorizontalScrollView(this);
        batchScroll.setHorizontalScrollBarEnabled(false);
        batchScroll.addView(batchBar);
        LinearLayout.LayoutParams bbLp = lp(-1, -2); bbLp.topMargin = dp(10);
        batchScrollV = batchScroll;
        root.addView(batchScroll, bbLp);

        status = tv("", 13, cMuted(), false);
        status.setPadding(0, dp(12), 0, dp(4));
        root.addView(status);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100); progress.setVisibility(View.GONE);
        root.addView(progress);

        listBox = null; // 文件列表已改为 RecyclerView（见下方 content 区）
        // ---- 可滚动内容区：仅此区域滑动 ----
        LinearLayout contentOuter = new LinearLayout(this);
        contentOuter.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams coLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        coLp.leftMargin = dp(16); coLp.rightMargin = dp(16); coLp.topMargin = dp(4);
        page.addView(contentOuter, coLp);

        listView = new RecyclerView(this);
        listView.setVerticalScrollBarEnabled(true);
        listView.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        listView.setClipToPadding(false);
        listView.setPadding(0, dp(4), 0, dp(110));
        contentOuter.addView(listView, new LinearLayout.LayoutParams(-1, -1));

        contentScroll = new ScrollView(this);
        contentScroll.setVerticalScrollBarEnabled(true);
        contentInner = new LinearLayout(this);
        contentInner.setOrientation(LinearLayout.VERTICAL);
        contentScroll.addView(contentInner, new LinearLayout.LayoutParams(-1, -2));
        contentScroll.setVisibility(View.GONE);
        contentOuter.addView(contentScroll, new LinearLayout.LayoutParams(-1, -1));

        transferBox = new LinearLayout(this);
        transferBox.setOrientation(LinearLayout.VERTICAL);
        transferBox.setVisibility(View.GONE);
        contentInner.addView(transferBox);
        settingsBox = new LinearLayout(this);
        settingsBox.setOrientation(LinearLayout.VERTICAL);
        settingsBox.setVisibility(View.GONE);
        contentInner.addView(settingsBox);
        buildSettings();

        // 文件列表 RecyclerView 装配
        fileAdapter = new FileAdapter();
        listView.setAdapter(fileAdapter);
        listView.setLayoutManager(new LinearLayoutManager(this));
        setupPullToRefresh();

        FrameLayout frame = pageRoot;
        bottomNav = new FrameLayout(this);
        navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER);
        navRow.setPadding(dp(8), dp(8), dp(8), dp(8));
        navPill = new View(this);
        GradientDrawable pillBg = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[]{0x2EFFFFFF, 0x1A7656FF});
        pillBg.setCornerRadius(dp(999));
        pillBg.setStroke(dp(1), 0xB3FFFFFF);
        navPill.setBackground(pillBg);
        String[] navLabels = {"全部", "图片", "传输", "设置"};
        for (int i = 0; i < 4; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setClickable(false);
            cell.setFocusable(false);
            navIcons[i] = new ImageView(this);
            navIcons[i].setImageDrawable(navIcon(i, i == 0 ? cAccent() : cMuted()));
            cell.addView(navIcons[i], new LinearLayout.LayoutParams(dp(24), dp(24)));
            navLabelsTv[i] = tv(navLabels[i], 11, i == 0 ? cAccent() : cMuted(), false);
            navLabelsTv[i].setGravity(Gravity.CENTER);
            cell.addView(navLabelsTv[i]);
            navBtns[i] = btn(navLabels[i], false);
            navBtns[i].setVisibility(View.GONE);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(dp(76), dp(52));
            navRow.addView(cell, nLp);
        }
        FrameLayout navInner = new FrameLayout(this);
        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(dp(76), dp(52));
        pillLp.gravity = Gravity.CENTER_VERTICAL;
        pillLp.leftMargin = dp(8);
        navInner.addView(navPill, pillLp);
        navInner.addView(navRow);
        // Step 2: Prismal liquid-glass tab bar (droplet lens), fallback to capsule below
        try {
            tabBar = new PrismalTabBar(this);
            String[] tabNames = {"全部", "图片", "传输", "设置"};
            for (int i = 0; i < 4; i++) tabBar.addTab(navIcon(i, cMuted()), tabNames[i]);
            tabBar.setTintColor(cAccent());
            tabBar.setItemColor(dark ? 0xFF9AA5C4 : 0xFF68738F);
            // 虎啸加速器式：浅色大胶囊栏 + 大透镜溢出包裹选中项
            tabBar.setContainerColor(dark ? 0x0AFFFFFF : 0x14FFFFFF);
            tabBar.setPillColor(dark ? 0x14FFFFFF : 0x142868FF);
            tabBar.setLabelTextSize(11f);
            tabBar.setLensBand(22f);
            tabBar.setLensAmount(6f);
            tabBar.setLensDome(0.5f);
            tabBar.setLensChromaticAberration(14f);
            tabBar.setLensDisplacement(0.75f);
            tabBar.setLensThickness(2.2f);
            tabBar.setLensIor(1.45f);
            tabBar.setLensRim(4.5f);
            tabBar.setLensMinify(1.14f);
            tabBar.setClipChildren(false);
            tabBar.setClipToPadding(false);
            tabBar.setContentDescription("底部导航");
            tabBar.setOnTabSelectedListener((kotlin.jvm.functions.Function1<Integer, kotlin.Unit>) idx -> {
                if (!tabSyncing) {
                    try { ((android.os.Vibrator) getSystemService(VIBRATOR_SERVICE))
                        .vibrate(android.os.VibrationEffect.createOneShot(12,
                            android.os.VibrationEffect.DEFAULT_AMPLITUDE)); } catch (Throwable ignored) {}
                    switchPage(idx);
                }
                return kotlin.Unit.INSTANCE;
            });
            int navW = Math.min(dp(400),
                getResources().getDisplayMetrics().widthPixels - dp(24));
            bottomNav.setClipChildren(false);
            bottomNav.setClipToPadding(false);
            frame.setClipChildren(false);
            frame.setClipToPadding(false);
            // 高度 92dp > 栏 64dp，给放大透镜上下溢出留空间不裁切
            bottomNav.addView(tabBar, new FrameLayout.LayoutParams(navW, dp(92)));
            tabBar.post(() -> { try { tabBar.updateBackground(); } catch (Throwable ignored) {} });
        } catch (Throwable e) {
            tabBar = null;
            // 临时诊断：定位 PrismalTabBar 失败原因，修复后删除
            android.util.Log.e("HuxiaoNav", "PrismalTabBar failed", e);
            new android.app.AlertDialog.Builder(this).setTitle("底栏加载失败（请截图）")
                .setMessage(android.util.Log.getStackTraceString(e)).setPositiveButton("确定", null).show();
            if (bottomNav.getChildCount() > 0) bottomNav.removeAllViews();
        }
        if (tabBar != null) {
            // tab bar in use; skip fallback capsule
        } else {
            // fallback：纯背景胶囊（不再用 PrismalFrameLayout，规避其高度测量问题）
            bottomNav.setBackground(round(dark ? 0x26FFFFFF : 0x73FFFFFF, 999));
            bottomNav.addView(navInner);
        }
        // draggable liquid glass pill with magnification
        navInner.setOnTouchListener(new View.OnTouchListener() {
            float downX; boolean dragging;
            public boolean onTouch(View v, android.view.MotionEvent e) {
                float tabW = dp(76);
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        downX = e.getX(); dragging = false;
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE: {
                        if (Math.abs(e.getX() - downX) > dp(6)) dragging = true;
                        if (dragging) {
                            float target = e.getX() - dp(8) - tabW / 2;
                            target = Math.max(0, Math.min(tabW * 3, target));
                            navPill.setTranslationX(target);
                            navPill.setScaleX(1.18f);
                            navPill.setScaleY(1.25f);
                            int nearest = Math.round(target / tabW);
                            for (int i = 0; i < 4; i++) {
                                navLabelsTv[i].setTextColor(i == nearest ? cAccent() : cMuted());
                                navIcons[i].setImageDrawable(navIcon(i, i == nearest ? cAccent() : cMuted()));
                                float sc = i == nearest ? 1.15f : 1f;
                                navIcons[i].setScaleX(sc); navIcons[i].setScaleY(sc);
                            }
                        }
                        return true;
                    }
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL: {
                        navPill.setScaleX(1f); navPill.setScaleY(1f);
                        for (int i = 0; i < 4; i++) {
                            navIcons[i].setScaleX(1f); navIcons[i].setScaleY(1f);
                        }
                        int idx;
                        if (dragging) idx = Math.round(navPill.getTranslationX() / tabW);
                        else idx = (int) ((e.getX() - dp(8)) / tabW);
                        idx = Math.max(0, Math.min(3, idx));
                        switchPage(idx);
                        return true;
                    }
                }
                return false;
            }
        });
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(-2, -2);
        flp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        flp.bottomMargin = dp(18);
        frame.addView(bottomNav, flp);
        // FAB upload
        FrameLayout fabBox = new FrameLayout(this);
        GradientDrawable fabBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xF229C9FF, 0xF27656FF});
        fabBg.setCornerRadius(dp(20));
        fabBg.setStroke(Math.max(1, dp(1)), 0x88FFFFFF);
        fabBox.setBackground(fabBg);
        fabBox.setElevation(dp(6));
        ImageView fabIcon = new ImageView(this);
        fabIcon.setImageDrawable(lineIcon("plus", Color.WHITE));
        fabIcon.setContentDescription("上传文件");
        FrameLayout.LayoutParams fiLp = new FrameLayout.LayoutParams(dp(28), dp(28));
        fiLp.gravity = Gravity.CENTER;
        fabBox.addView(fabIcon, fiLp);
        fabBox.setOnClickListener(v -> pickFile());
        fab = glassWrap(fabBox, 20, true);
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(dp(60), dp(60));
        fabLp.gravity = Gravity.BOTTOM | Gravity.END;
        fabLp.rightMargin = dp(20); fabLp.bottomMargin = dp(132);
        frame.addView(fab, fabLp);
        setContentView(frame);
        pageRoot.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                top = bars.top; bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            root.setPadding(dp(16), top + dp(16), dp(16), dp(4));
            coLp.bottomMargin = bottom + dp(110);
            contentOuter.setLayoutParams(coLp);
            FrameLayout.LayoutParams f2 = (FrameLayout.LayoutParams) bottomNav.getLayoutParams();
            f2.bottomMargin = bottom + dp(14);
            bottomNav.setLayoutParams(f2);
            if (fab != null) {
                FrameLayout.LayoutParams f3 = (FrameLayout.LayoutParams) fab.getLayoutParams();
                f3.bottomMargin = bottom + dp(124);
                fab.setLayoutParams(f3);
            }
            return insets;
        });
    }

    // RecyclerView 下拉刷新：列表在顶部且向下拖动超过阈值时触发 refresh()
    void setupPullToRefresh() {
        final float[] downY = {Float.MIN_VALUE};
        final boolean[] triggered = {false};
        android.view.GestureDetector gd = new android.view.GestureDetector(this,
            new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(android.view.MotionEvent e) {
                    downY[0] = e.getY(); triggered[0] = false;
                    return false;
                }
                @Override public boolean onScroll(android.view.MotionEvent e1, android.view.MotionEvent e2,
                                                  float dx, float dy) {
                    if (e1 != null && !triggered[0] && dy > 0 && Math.abs(dx) < dp(60)
                        && !listView.canScrollVertically(-1)
                        && e2.getY() - e1.getY() > dp(90)) {
                        triggered[0] = true;
                        toast("刷新中…");
                        refresh();
                    }
                    return false;
                }
            });
        listView.addOnItemTouchListener(new RecyclerView.OnItemTouchListener() {
            @Override public boolean onInterceptTouchEvent(RecyclerView rv, android.view.MotionEvent e) {
                gd.onTouchEvent(e);
                return false;
            }
            @Override public void onTouchEvent(RecyclerView rv, android.view.MotionEvent e) {}
            @Override public void onRequestDisallowInterceptTouchEvent(boolean b) {}
        });
    }

    void refreshCategoryChips() {
        for (int i = 0; i < categoryRow.getChildCount(); i++) {
            Button chip = (Button) categoryRow.getChildAt(i);
            chip.setBackground(i == category ? accentGlassBg(999) : glassBg(999));
            chip.setTextColor(i == category ? Color.WHITE : cAccent());
        }
    }

    void switchPage(int mode) {
        pageMode = mode;
        for (int i = 0; i < 4; i++) {
            navLabelsTv[i].setTextColor(mode == i ? cAccent() : cMuted());
            navIcons[i].setImageDrawable(navIcon(i, mode == i ? cAccent() : cMuted()));
        }
        // per-tab headers
        String[] tabTitles = {"虎啸网盘", "图片", "传输", "设置"};
        title.setText(tabTitles[mode]);
        title.setVisibility(mode == 3 ? View.GONE : View.VISIBLE);
        subtitle.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        if (capCard != null) capCard.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        searchField.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        if (catScrollV != null) catScrollV.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        if (batchScrollV != null && mode != 0 && mode != 1) batchScrollV.setVisibility(View.GONE);
        status.setVisibility(mode == 0 || mode == 1 ? View.VISIBLE : View.GONE);
        if (mode != 0 && mode != 1) progress.setVisibility(View.GONE);
        if (fab != null) fab.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        if (listView != null) listView.scrollToPosition(0);
        if (tabBar != null && tabBar.getSelectedTab() != mode) {
            tabSyncing = true;
            try { tabBar.setSelectedTab(mode, true); } catch (Throwable ignored) {}
            tabSyncing = false;
        }
        if (navPill != null) {
            navPill.animate().translationX(dp(76) * mode)
                .setDuration(320)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f))
                .start();
        }
        boolean listPage = mode == 0 || mode == 1;
        if (listView != null) listView.setVisibility(listPage ? View.VISIBLE : View.GONE);
        if (contentScroll != null) contentScroll.setVisibility(listPage ? View.GONE : View.VISIBLE);
        transferBox.setVisibility(mode == 2 ? View.VISIBLE : View.GONE);
        settingsBox.setVisibility(mode == 3 ? View.VISIBLE : View.GONE);
        if (mode == 2) renderTransfers();
        if (mode == 3) buildSettings();
        if (mode == 0 || mode == 1) render(lastItems, lastUsed);
    }

    interface DialogAction { void run(); }
    Dialog glassDialog(String titleText, View content, String positive, DialogAction onPositive,
                       String negative, DialogAction onNegative, boolean cancelable) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            dark ? new int[]{0xF21E338F, 0xF2101A55} : new int[]{0xE6FFFFFF, 0xCCEEF2FF});
        bg.setCornerRadius(dp(28));
        bg.setStroke(Math.max(1, dp(1)), dark ? 0x66FFFFFF : 0xAAFFFFFF);
        card.setBackground(bg);
        card.setPadding(dp(24), dp(22), dp(24), dp(18));
        card.addView(tv(titleText, 19, cText(), true));
        if (content != null) {
            LinearLayout.LayoutParams clp = lp(-1, -2); clp.topMargin = dp(14);
            card.addView(content, clp);
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);
        row.setPadding(0, dp(18), 0, 0);
        if (negative != null) {
            Button nb = btn(negative, false);
            nb.setOnClickListener(v -> { d.dismiss(); if (onNegative != null) onNegative.run(); });
            row.addView(nb);
        }
        if (positive != null) {
            Button pb = btn(positive, true);
            LinearLayout.LayoutParams plp = lp(-2, -2); plp.leftMargin = dp(10);
            pb.setOnClickListener(v -> { d.dismiss(); if (onPositive != null) onPositive.run(); });
            row.addView(pb, plp);
        }
        card.addView(row);
        d.setContentView(card);
        d.setCancelable(cancelable);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9), -2);
        }
        d.show();
        return d;
    }
    EditText styledField(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setTextSize(16);
        e.setTextColor(cText()); e.setHintTextColor(cMuted());
        e.setBackground(glassBg(999));
        e.setPadding(dp(18), dp(13), dp(18), dp(13));
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp = lp(-1, -2); lp.bottomMargin = dp(10);
        e.setLayoutParams(lp);
        return e;
    }

    void showServerUrlDialog(Runnable after) {
        EditText field = styledField("https://your-server.example/", false);
        field.setText(base()); // 默认空，提示填写
        field.setSelection(field.getText().length());
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        glassDialog("修改后台网址", field, "保存", () -> {
            String url = field.getText().toString().trim();
            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
            try {
                URL u = new URL(url);
                if (u.getHost() == null || u.getHost().isEmpty()) throw new Exception("empty host");
            } catch (Exception e) { toast("后台网址不正确"); return; }
            prefs.edit().putString("serverUrl", url).remove("cookie").apply();
            cookie = ""; autoTried = false;
            toast("后台网址已保存");
            if (after != null) after.run();
        }, "清空", () -> {
            prefs.edit().remove("serverUrl").remove("cookie").apply();
            cookie = ""; autoTried = false;
            toast("后台网址已清空");
            if (after != null) after.run();
        }, true);
    }

    void showLogin() {
        runOnUiThread(() -> {
            if (loginPage != null) { loginPage.setVisibility(View.VISIBLE); return; }
            loginPage = new FrameLayout(this);
            loginPage.setBackground(meshBg());
            loginPage.setClickable(true);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(28), dp(36), dp(28), dp(28));
            card.setBackground(glassBg(28));
            TextView h = tv("虎啸网盘", 30, cText(), true);
            TextView sub = tv("登录你的私有云盘", 15, cMuted(), false);
            sub.setPadding(0, dp(6), 0, dp(24));
            EditText user = styledField("用户名", false);
            user.setText(prefs.getString("username", "admin"));
            EditText pw = styledField("密码", true);
            Button go = btn("登录", true);
            go.setOnClickListener(v -> login(user.getText().toString().trim(), pw.getText().toString()));
            card.addView(h); card.addView(sub); card.addView(user); card.addView(pw);
            LinearLayout.LayoutParams glp = lp(-1, dp(52)); glp.topMargin = dp(8);
            card.addView(go, glp);
            TextView server = tv(serverLabel(), 13, cMuted(), false);
            server.setGravity(Gravity.CENTER);
            server.setPadding(0, dp(16), 0, dp(4));
            card.addView(server);
            Button editServer = btn(hasServer() ? "修改后台网址" : "填写后台网址", false);
            editServer.setOnClickListener(v -> showServerUrlDialog(() -> { server.setText(serverLabel()); editServer.setText(hasServer() ? "修改后台网址" : "填写后台网址"); }));
            LinearLayout.LayoutParams elp = lp(-1, dp(48)); elp.topMargin = dp(4);
            card.addView(editServer, elp);
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-1, -2);
            clp.gravity = Gravity.CENTER;
            clp.leftMargin = dp(24); clp.rightMargin = dp(24);
            loginPage.addView(card, clp);
            if (pageRootView != null) pageRootView.addView(loginPage, new FrameLayout.LayoutParams(-1, -1));
        });
    }
    void hideLogin() { runOnUiThread(() -> { if (loginPage != null) loginPage.setVisibility(View.GONE); }); }

    void login(String username, String password) {
        if (!hasServer()) { toast("请先填写后台网址"); showServerUrlDialog(null); return; }
        setStatus("登录中…");
        io.execute(() -> {
            try {
                HttpURLConnection c = open(base(), "POST");
                c.setInstanceFollowRedirects(false);
                writeBody(c, "login=1&username=" + enc(username) + "&password=" + enc(password));
                c.getResponseCode();
                List<String> cookies = c.getHeaderFields().get("Set-Cookie");
                if (cookies != null) for (String s : cookies)
                    if (s.startsWith("PHPSESSID=")) cookie = s.split(";")[0];
                String html = get(pageUrl());
                if (html.contains("私有网盘，请输入密码")) {
                    prefs.edit().remove("password").apply();
                    runOnUiThread(this::showLogin); toast("用户名或密码错误"); return;
                }
                prefs.edit().putString("cookie", cookie).putString("username", username).putString("password", password).apply();
                hideLogin(); toast("登录成功");
                refresh();
            } catch (Exception e) {
                toast("登录失败：" + e.getMessage());
                runOnUiThread(this::showLogin);
            }
        });
    }

    void refresh() {
        if (!hasServer()) { setStatus("请先填写后台网址"); showLogin(); return; }
        setStatus("加载中…");
        io.execute(() -> {
            try {
                String html = get(pageUrl());
                if (html.contains("私有网盘，请输入密码")) {
                    cookie = ""; prefs.edit().remove("cookie").apply();
                    String saved = prefs.getString("password", "");
                    if (!saved.isEmpty() && !autoTried) { autoTried = true; login(prefs.getString("username", "admin"), saved); }
                    else runOnUiThread(this::showLogin);
                    return;
                }
                List<Item> items = parseFileList(html);
                String used = "";
                Matcher um = Pattern.compile("已用 ([^/·]+)").matcher(html); Matcher dm = Pattern.compile("data-disk-total=\\"(\\d+)\\" data-disk-free=\\"(\\d+)\\"").matcher(html); if (dm.find()) { TOTAL_BYTES=Long.parseLong(dm.group(1)); FREE_BYTES=Long.parseLong(dm.group(2)); } else { Matcher tm = Pattern.compile("硬盘\\s*([0-9.]+\\s*[KMGT]?B).*?可用\\s*([0-9.]+\\s*[KMGT]?B)").matcher(html); if (tm.find()) { TOTAL_BYTES = parseSize(tm.group(1).trim()); FREE_BYTES = parseSize(tm.group(2).trim()); } }
                if (um.find()) used = um.group(1).trim();
                String usedF = used;
                runOnUiThread(() -> render(items, usedF));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    setStatus("加载失败：" + e.getMessage());
                    glassDialog("加载失败", tv("无法连接服务器，请检查网络。", 15, cMuted(), false),
                        "重试", this::refresh, "关闭", null, true);
                });
            }
        });
    }

    // 从网盘页面 HTML 解析文件列表（真实响应夹具测试复用此方法）
    static List<Item> parseFileList(String html) {
        List<Item> items = new ArrayList<>();
        Matcher m = Pattern.compile(
            "<td><a href=\\\"\\?dl=([^\\\"]+)\\\">.*?</a></td>\\s*<td>([^<]+)</td><td>([^<]+)</td>(.*?)</tr>",
            Pattern.DOTALL).matcher(html);
        while (m.find()) {
            Item it = new Item();
            try { it.name = URLDecoder.decode(m.group(1), "UTF-8"); } catch (Exception e) { it.name = m.group(1); }
            it.sizeStr = m.group(2); it.timeStr = m.group(3);
            it.shared = m.group(4).contains("share_del");
            items.add(it);
        }
        return items;
    }

    long parseSize(String str) {
        try {
            String[] parts = str.trim().split("\\s+");
            double v = Double.parseDouble(parts[0]);
            String u = parts.length > 1 ? parts[1] : "B";
            long mult = u.equals("KB") ? 1024L : u.equals("MB") ? 1024L * 1024
                : u.equals("GB") ? 1024L * 1024 * 1024 : u.equals("TB") ? 1024L * 1024 * 1024 * 1024 : 1L;
            return (long) (v * mult);
        } catch (Exception e) { return 0; }
    }
    String human(long b) {
        String[] u = {"B", "KB", "MB", "GB", "TB"}; int i = 0; double v = b;
        while (v >= 1024 && i < 4) { v /= 1024; i++; }
        return (i == 0 ? String.valueOf(b) : String.format(Locale.US, "%.1f", v)) + " " + u[i];
    }
    String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.US);
    }
    boolean isImage(String name) {
        String e = ext(name);
        return e.equals("jpg") || e.equals("jpeg") || e.equals("png") || e.equals("gif")
            || e.equals("webp") || e.equals("bmp");
    }
    int fileCategory(String name) {
        String e = ext(name);
        if (isImage(name)) return 1;
        if (e.equals("mp4") || e.equals("mkv") || e.equals("mov") || e.equals("avi") || e.equals("webm")) return 2;
        if (e.equals("pdf") || e.equals("doc") || e.equals("docx") || e.equals("xls") || e.equals("xlsx")
            || e.equals("ppt") || e.equals("pptx") || e.equals("txt") || e.equals("md")) return 3;
        if (e.equals("zip") || e.equals("rar") || e.equals("7z") || e.equals("tar") || e.equals("gz")) return 4;
        if (e.equals("mp3") || e.equals("flac") || e.equals("wav") || e.equals("m4a")) return 5;
        return 6;
    }
    String fileIcon(String name) {
        switch (fileCategory(name)) {
            case 1: return "🖼️";
            case 2: return "🎬";
            case 3: return ext(name).equals("pdf") ? "📕" : "📄";
            case 4: return "🗜️";
            case 5: return "🎵";
            default:
                String e = ext(name);
                if (e.equals("apk")) return "🤖";
                if (e.equals("exe") || e.equals("msi")) return "🪟";
                if (e.equals("mobileconfig") || e.equals("conf") || e.equals("json")) return "⚙️";
                return "📦";
        }
    }

    void toggleSelect(Item it) {
        if (selected.contains(it.name)) selected.remove(it.name);
        else selected.add(it.name);
        render(lastItems, lastUsed);
    }

    void render(List<Item> itemsIn, String used) {
        lastItems = itemsIn; lastUsed = used;
        long usedBytes = parseSize(used);
        int pct = TOTAL_BYTES > 0 ? (int) Math.min(100, usedBytes * 100 / TOTAL_BYTES) : 0;
        capacityText.setText("已用 " + used + " / " + human(TOTAL_BYTES) + "\n可用 "
            + human(FREE_BYTES) + " · 文件总数 " + itemsIn.size() + " 个");
        capacityBar.setProgress(pct);
        ringView.invalidate();
        if (tabBar != null) tabBar.postDelayed(() -> {
            try { tabBar.updateBackground(); } catch (Throwable ignored) {}
        }, 250);
        subtitle.setText("私有云盘");
        List<Item> items = new ArrayList<>();
        for (Item it : itemsIn) {
            if (pageMode == 1 && !isImage(it.name)) continue;
            if (pageMode == 0 && category != 0 && fileCategory(it.name) != category) continue;
            if (!searchQuery.isEmpty()
                && !it.name.toLowerCase(Locale.US).contains(searchQuery)) continue;
            items.add(it);
        }
        switch (sortMode) {
            case 1: Collections.reverse(items); break;
            case 2: items.sort((a, b) -> a.name.compareToIgnoreCase(b.name)); break;
            case 3: items.sort((a, b) -> b.name.compareToIgnoreCase(a.name)); break;
            case 4: items.sort((a, b) -> Long.compare(parseSize(b.sizeStr), parseSize(a.sizeStr))); break;
            case 5: items.sort((a, b) -> Long.compare(parseSize(a.sizeStr), parseSize(b.sizeStr))); break;
            default: break;
        }
        batchBar.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        String[] catNames = {"全部", "图片", "视频", "文档", "压缩包", "音频", "其他"};
        int[] counts = new int[7];
        counts[0] = itemsIn.size();
        for (Item it : itemsIn) counts[fileCategory(it.name)]++;
        for (int i = 0; i < categoryRow.getChildCount() && i < 7; i++)
            ((Button) categoryRow.getChildAt(i)).setText(catNames[i] + " " + counts[i]);
        if (!selected.isEmpty()) setStatus("已选 " + selected.size() + " 个文件");
        else if (items.isEmpty())
            setStatus(!searchQuery.isEmpty() ? "没有找到匹配的文件" : "暂无文件，点上传添加");
        else setStatus("");
        buildRows(items);
        applyListLayoutManager();
        if (fileAdapter != null) fileAdapter.notifyDataSetChanged();
    }

    int gridSpan() { return pageMode == 1 ? 3 : 1; }

    void applyListLayoutManager() {
        if (listView == null) return;
        final int span = gridSpan();
        RecyclerView.LayoutManager cur = listView.getLayoutManager();
        if (span > 1) {
            if (!(cur instanceof GridLayoutManager) || ((GridLayoutManager) cur).getSpanCount() != span) {
                GridLayoutManager gm = new GridLayoutManager(this, span);
                gm.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
                    @Override public int getSpanSize(int pos) {
                        return pos < listRows.size() && listRows.get(pos) instanceof String ? span : 1;
                    }
                });
                listView.setLayoutManager(gm);
            }
        } else if (cur instanceof GridLayoutManager || !(cur instanceof LinearLayoutManager)) {
            listView.setLayoutManager(new LinearLayoutManager(this));
        }
    }

    // listRows: String = 图片页日期分组头，Item = 文件卡片
    void buildRows(List<Item> items) {
        listRows.clear();
        if (pageMode == 1) {
            String curDate = null;
            for (Item it : items) {
                String date = it.timeStr.length() >= 10 ? it.timeStr.substring(0, 10) : it.timeStr;
                if (!date.equals(curDate)) { curDate = date; listRows.add(date); }
                listRows.add(it);
            }
        } else {
            for (Item it : items) listRows.add(it);
        }
    }

    // ---- RecyclerView Adapter / ViewHolder ----
    class FileAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        static final int T_HEADER = 0, T_CARD = 1, T_COMPACT = 2;
        boolean compact() { return pageMode == 1; }
        @Override public int getItemCount() { return listRows.size(); }
        @Override public int getItemViewType(int pos) {
            if (listRows.get(pos) instanceof String) return T_HEADER;
            return compact() ? T_COMPACT : T_CARD;
        }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == T_HEADER) {
                TextView h = tv("", 14, cMuted(), true);
                h.setPadding(dp(4), dp(14), 0, dp(8));
                return new RecyclerView.ViewHolder(h) {};
            }
            View v = createCardView(compact());
            boolean cmp = compact();
            RecyclerView.LayoutParams vlp = new RecyclerView.LayoutParams(-1, -2);
            vlp.bottomMargin = dp(cmp ? 10 : 12);
            if (viewType == T_COMPACT) { vlp.leftMargin = dp(5); vlp.rightMargin = dp(5); }
            v.setLayoutParams(vlp);
            return (CardHolder) v.getTag();
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder vh, int pos) {
            Object o = listRows.get(pos);
            if (vh instanceof CardHolder) bindCard((CardHolder) vh, (Item) o);
            else ((TextView) vh.itemView).setText((String) o);
        }
    }

    class CardHolder extends RecyclerView.ViewHolder {
        LinearLayout card; FrameLayout iconBox, menu;
        ImageView icon; TextView nameTv, subTv;
        CardHolder(View v) { super(v); }
    }

    View createCardView(boolean compact) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(compact ? 8 : 12), dp(6), dp(compact ? 8 : 12));
        card.setMinimumHeight(dp(compact ? 60 : 72));
        FrameLayout iconBox = new FrameLayout(this);
        ImageView icon = new ImageView(this);
        FrameLayout.LayoutParams icLp = new FrameLayout.LayoutParams(dp(26), dp(26));
        icLp.gravity = Gravity.CENTER;
        iconBox.addView(icon, icLp);
        FrameLayout menu = new FrameLayout(this);
        ImageView menuIcon = new ImageView(this);
        menuIcon.setImageDrawable(lineIcon("dots", cMuted()));
        menuIcon.setContentDescription("更多操作");
        FrameLayout.LayoutParams miLp = new FrameLayout.LayoutParams(dp(24), dp(24));
        miLp.gravity = Gravity.CENTER;
        menu.addView(menuIcon, miLp);
        TextView nameTv = tv("", compact ? 12 : 15, cText(), true);
        // 关键修复：名称/大小一律单行 + 中段省略。窄列（网格/图片多列模式）下若不限制行数，
        // 文本会在极窄宽度里逐字符折行，把卡片高度撑到半屏，列表出现大片空白。
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        TextView subTv = tv("", compact ? 10 : 13, cMuted(), false);
        subTv.setSingleLine(true);
        subTv.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        CardHolder h = new CardHolder(card);
        h.card = card; h.iconBox = iconBox; h.icon = icon;
        h.nameTv = nameTv; h.subTv = subTv; h.menu = menu;
        if (compact) {
            // 紧凑/网格/图片模式：图标+菜单一行，文件名、大小各自整行，避免窄列文字被挤没
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(iconBox, new LinearLayout.LayoutParams(dp(34), dp(34)));
            View spacer = new View(this);
            top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
            top.addView(menu, new LinearLayout.LayoutParams(dp(30), dp(30)));
            card.addView(top, lp(-1, -2));
            LinearLayout.LayoutParams nLp = lp(-1, -2);
            nLp.topMargin = dp(4);
            card.addView(nameTv, nLp);
            card.addView(subTv, lp(-1, -2));
        } else {
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(iconBox, new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1);
            tlp.leftMargin = dp(12);
            texts.addView(nameTv);
            texts.addView(subTv);
            head.addView(texts, tlp);
            head.addView(menu, new LinearLayout.LayoutParams(dp(48), dp(48)));
            card.addView(head);
        }
        h.menu.setOnClickListener(v -> {}); // 占位，真实监听在 bindCard 设置
        card.setTag(h);
        return card;
    }

    void bindCard(CardHolder h, Item it) {
        h.nameTv.setText(middleEllipsis(it.name, 26) + (it.shared ? "  · 已分享" : ""));
        h.subTv.setText(it.sizeStr + " · " + it.timeStr);
        int tint = fileIconColor(it.name);
        float[] hsv = new float[3];
        Color.colorToHSV(tint, hsv);
        hsv[0] = (hsv[0] + 25) % 360; hsv[2] = Math.min(1f, hsv[2] * 1.25f);
        GradientDrawable iconBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{Color.HSVToColor(hsv), tint});
        iconBg.setCornerRadius(dp(14));
        iconBg.setStroke(Math.max(1, dp(1)), dark ? 0x33FFFFFF : 0x88FFFFFF);
        h.iconBox.setBackground(iconBg);
        h.icon.setImageDrawable(lineIcon(selected.contains(it.name) ? "check" : fileIconKind(it.name),
            Color.WHITE));
        h.card.setBackground(selected.contains(it.name)
            ? round(dark ? 0x802868FF : 0xFFD6DFFF, 24) : glassBg(24));
        h.card.setOnClickListener(v -> {
            if (!selected.isEmpty()) toggleSelect(it);
            else previewOrDetail(it);
        });
        h.card.setOnLongClickListener(v -> { toggleSelect(it); return true; });
        h.menu.setOnClickListener(v -> showFileMenu(it));
    }

    void showFileMenu(Item it) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        String[] labels = {"下载", "预览", "分享", "重命名", "详情", "多选", "删除"};
        final Dialog[] holder = new Dialog[1];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = btn(labels[i], false);
            if (idx == 6) b.setTextColor(0xFFE5484D);
            LinearLayout.LayoutParams blp = lp(-1, -2);
            if (i > 0) blp.topMargin = dp(8);
            b.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                switch (idx) {
                    case 0: download(it); break;
                    case 1: previewOrDetail(it); break;
                    case 2: share(it); break;
                    case 3: rename(it); break;
                    case 4: detail(it); break;
                    case 5: toggleSelect(it); break;
                    case 6: confirmDelete(it); break;
                }
            });
            box.addView(b, blp);
        }
        holder[0] = glassDialog(it.name, box, null, null, "关闭", null, true);
    }

    void detail(Item it) {
        String[] cats = {"", "图片", "视频", "文档", "压缩包", "音频", "其他"};
        String info = "名称：" + it.name + "\n大小：" + it.sizeStr + "\n时间：" + it.timeStr
            + "\n类型：" + cats[fileCategory(it.name)] + "（." + ext(it.name) + "）"
            + "\n分享状态：" + (it.shared ? "已分享" : "未分享");
        glassDialog("文件详情", tv(info, 15, cMuted(), false),
            "下载", () -> download(it), "关闭", null, true);
    }

    void rename(Item it) {
        EditText field = styledField("新文件名", false);
        field.setText(it.name);
        glassDialog("重命名", field, "确认", () -> io.execute(() -> {
            try {
                String resp = postForm(base(), "rename_old=" + enc(it.name)
                    + "&rename_new=" + enc(field.getText().toString().trim()));
                if (resp.contains("\"ok\"")) { toast("重命名成功"); refresh(); }
                else toast("重命名失败，服务器可能未更新");
            } catch (Exception e) { toast("重命名失败，服务器可能未更新"); }
        }), "取消", null, true);
    }

    void previewOrDetail(Item it) {
        int cat = fileCategory(it.name);
        if (cat == 1) previewImage(it);
        else if (cat == 2) previewVideo(it);
        else if (ext(it.name).equals("txt") || ext(it.name).equals("md")
            || ext(it.name).equals("json") || ext(it.name).equals("log")) previewText(it);
        else detail(it);
    }

    List<Item> imageItems() {
        List<Item> out = new ArrayList<>();
        for (Item it : lastItems) if (isImage(it.name)) out.add(it);
        return out;
    }

    void previewImage(Item it) { previewImageAt(it, 1f); }
    void previewImageAt(Item it, float scale) {
        setStatus("加载预览…");
        io.execute(() -> {
            try {
                byte[] data = downloadBytes(it);
                android.graphics.Bitmap bmp =
                    android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length);
                if (bmp == null) { toast("图片解码失败"); return; }
                runOnUiThread(() -> {
                    setStatus("");
                    LinearLayout box = new LinearLayout(this);
                    box.setOrientation(LinearLayout.VERTICAL);
                    ImageView iv = new ImageView(this);
                    iv.setImageBitmap(bmp);
                    iv.setAdjustViewBounds(true);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    iv.setScaleX(scale); iv.setScaleY(scale);
                    ScrollView sv = new ScrollView(this);
                    sv.addView(iv);
                    box.addView(sv, lp(-1, dp(420)));
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER);
                    List<Item> imgs = imageItems();
                    int pos = 0;
                    for (int i = 0; i < imgs.size(); i++)
                        if (imgs.get(i).name.equals(it.name)) pos = i;
                    final int p = pos;
                    final Dialog[] holder = new Dialog[1];
                    Button prev = btn("上一张", false);
                    prev.setOnClickListener(v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        if (p > 0) previewImage(imgs.get(p - 1));
                    });
                    Button zoomIn = btn("放大", false);
                    zoomIn.setOnClickListener(v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        previewImageAt(it, Math.min(4f, scale * 1.5f));
                    });
                    Button zoomOut = btn("缩小", false);
                    zoomOut.setOnClickListener(v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        previewImageAt(it, Math.max(0.5f, scale / 1.5f));
                    });
                    Button next = btn("下一张", false);
                    next.setOnClickListener(v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        if (p < imgs.size() - 1) previewImage(imgs.get(p + 1));
                    });
                    LinearLayout.LayoutParams rlp = lp(-2, -2); rlp.leftMargin = dp(6);
                    row.addView(prev); row.addView(zoomIn, rlp);
                    row.addView(zoomOut, rlp); row.addView(next, rlp);
                    HorizontalScrollView hsv = new HorizontalScrollView(this);
                    hsv.setHorizontalScrollBarEnabled(false);
                    hsv.addView(row);
                    LinearLayout.LayoutParams hLp = lp(-1, -2); hLp.topMargin = dp(10);
                    box.addView(hsv, hLp);
                    holder[0] = glassDialog(it.name, box, "下载", () -> download(it), "关闭", null, true);
                });
            } catch (Exception e) { toast("预览失败：" + e.getMessage()); }
        });
    }

    void previewVideo(Item it) {
        VideoView vv = new VideoView(this);
        vv.setLayoutParams(lp(-1, dp(300)));
        MediaController mc = new MediaController(this);
        mc.setAnchorView(vv);
        vv.setMediaController(mc);
        glassDialog(it.name, vv, "下载", () -> { vv.stopPlayback(); download(it); },
            "关闭", vv::stopPlayback, true);
        io.execute(() -> {
            try {
                File tmp = new File(getCacheDir(), "preview-" + it.name);
                HttpURLConnection c = open(base() + "?dl=" + enc(it.name), "GET");
                try (InputStream in = c.getInputStream();
                     OutputStream os = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[65536]; int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
                runOnUiThread(() -> { vv.setVideoPath(tmp.getAbsolutePath()); vv.start(); });
            } catch (Exception e) { toast("视频加载失败：" + e.getMessage()); }
        });
    }

    void previewText(Item it) {
        io.execute(() -> {
            try {
                byte[] data = downloadBytes(it);
                String text = new String(data, 0, Math.min(data.length, 200000), StandardCharsets.UTF_8);
                runOnUiThread(() -> {
                    TextView tvv = tv(text, 13, cText(), false);
                    ScrollView sv = new ScrollView(this);
                    sv.addView(tvv);
                    glassDialog(it.name, sv, "下载", () -> download(it), "关闭", null, true);
                });
            } catch (Exception e) { toast("预览失败：" + e.getMessage()); }
        });
    }

    byte[] downloadBytes(Item it) throws Exception {
        HttpURLConnection c = open(base() + "?dl=" + enc(it.name), "GET");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, 1);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 1 || res != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++)
                uris.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData() != null) uris.add(data.getData());
        for (Uri uri : uris) {
            Task t = new Task();
            t.uri = uri;
            t.name = queryName(uri);
            t.size = querySize(uri);
            tasks.add(0, t);
            io.execute(() -> uploadTask(t));
        }
        if (!uris.isEmpty()) { switchPage(2); toast("已加入上传队列"); }
    }

    String queryName(Uri uri) {
        try (Cursor cur = getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (ni >= 0) return cur.getString(ni);
            }
        } catch (Exception ignored) {}
        return "file";
    }
    long querySize(Uri uri) {
        try (Cursor cur = getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int si = cur.getColumnIndex(OpenableColumns.SIZE);
                if (si >= 0 && !cur.isNull(si)) return cur.getLong(si);
            }
        } catch (Exception ignored) {}
        return -1;
    }

    void uploadTask(Task t) {
        long start = System.currentTimeMillis();
        try {
            if (t.size < 0) throw new Exception("无法读取文件大小");
            t.state = "上传中"; t.failed = false; t.done = false; t.cancelled = false;
            TransferService.start(this, "正在上传 " + t.name,
                () -> { t.cancelled = true; t.paused = false; });
            runOnUiThread(this::renderTransfers);
            String id = (t.name + "-" + t.size).replaceAll("[^a-zA-Z0-9_-]", "_");
            if (id.length() > 120) id = id.substring(0, 120);
            int total = (int) Math.max(1, (t.size + CHUNK - 1) / CHUNK);
            Set<Integer> have = new HashSet<>();
            try {
                JSONObject st = new JSONObject(get(base() + "?action=status&id=" + enc(id)));
                JSONArray h = st.getJSONArray("have");
                for (int i = 0; i < h.length(); i++) have.add(h.getInt(i));
            } catch (Exception ignored) {}
            try (InputStream in = getContentResolver().openInputStream(t.uri)) {
                byte[] buf = new byte[CHUNK];
                for (int i = 0; i < total; i++) {
                    if (t.cancelled) { t.state = "已取消";
                        TransferService.finish(this, "上传已取消", t.name);
                        runOnUiThread(this::renderTransfers); return; }
                    while (t.paused && !t.cancelled) Thread.sleep(300);
                    int read = 0;
                    while (read < CHUNK) {
                        int n = in.read(buf, read, CHUNK - read);
                        if (n < 0) break;
                        read += n;
                    }
                    if (!have.contains(i)) {
                        boolean ok = false;
                        for (int tries = 0; tries < 5 && !ok; tries++) {
                            try { postChunk(id, i, buf, read); ok = true; }
                            catch (Exception e) { Thread.sleep(2000); }
                        }
                        if (!ok) throw new Exception("网络中断，可重试续传");
                    }
                    t.percent = (i + 1) * 100 / total;
                    long elapsed = Math.max(1, (System.currentTimeMillis() - start) / 1000);
                    long uploaded = Math.min(t.size, (long) (i + 1) * CHUNK);
                    t.speed = human(uploaded / elapsed) + "/s · " + human(uploaded) + "/" + human(t.size);
                    TransferService.update(this, "正在上传 " + t.name,
                        t.percent + "% · " + t.speed, t.percent);
                    runOnUiThread(this::renderTransfers);
                }
            }
            String resp = postForm(base() + "?action=complete",
                "id=" + enc(id) + "&name=" + enc(t.name) + "&total=" + total);
            if (!resp.contains("\"ok\"")) throw new Exception("服务器合并失败");
            t.percent = 100; t.state = "上传完成"; t.done = true;
            TransferService.finish(this, "上传完成", t.name);
            toast(t.name + " 上传完成");
            refresh();
        } catch (Exception e) {
            t.state = "失败：" + e.getMessage(); t.failed = true;
            TransferService.finish(this, "上传失败", t.name + "：" + e.getMessage());
            toast(t.name + " 上传失败，可在传输页重试");
        }
        runOnUiThread(this::renderTransfers);
    }

    void renderTransfers() {
        if (transferBox == null) return;
        transferBox.removeAllViews();
        if (tasks.isEmpty()) {
            TextView empty = tv("暂无传输任务，点右下角 + 上传", 14, cMuted(), false);
            empty.setPadding(0, dp(16), 0, 0);
            transferBox.addView(empty);
            return;
        }
        String[] groups = {"上传中", "下载中", "已完成"};
        for (int g = 0; g < 3; g++) {
            boolean any = false;
            for (Task t : tasks) {
                int tg = t.done || t.failed ? 2 : (t.isDownload ? 1 : 0);
                if (tg != g) continue;
                if (!any) {
                    TextView gh = tv(groups[g], 14, cMuted(), true);
                    gh.setPadding(dp(4), dp(18), 0, dp(4));
                    transferBox.addView(gh);
                    any = true;
                }
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(dp(18), dp(14), dp(18), dp(14));
                card.addView(tv(middleEllipsis(t.name, 30), 15, cText(), true));
                card.addView(tv(t.state + (t.speed.isEmpty() ? "" : " · " + t.speed)
                    + " · " + t.percent + "%", 13, cMuted(), false));
                ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(100); bar.setProgress(t.percent);
                LinearLayout.LayoutParams blp = lp(-1, dp(8)); blp.topMargin = dp(10);
                card.addView(bar, blp);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(10), 0, 0);
                if (t.failed || t.state.equals("已取消")) {
                    Button retry = btn("重试", true);
                    retry.setOnClickListener(v -> io.execute(() -> uploadTask(t)));
                    row.addView(retry);
                } else if (!t.done && !t.isDownload) {
                    Button pause = btn(t.paused ? "继续" : "暂停", false);
                    pause.setOnClickListener(v -> {
                        t.paused = !t.paused;
                        t.state = t.paused ? "已暂停" : "上传中";
                        renderTransfers();
                    });
                    row.addView(pause);
                    Button cancel = btn("取消", false);
                    cancel.setTextColor(0xFFE5484D);
                    LinearLayout.LayoutParams cLp = lp(-2, -2); cLp.leftMargin = dp(10);
                    cancel.setOnClickListener(v -> { t.cancelled = true; t.paused = false; t.state = "取消中…"; renderTransfers(); });
                    row.addView(cancel, cLp);
                } else if (!t.done && t.isDownload) {
                    Button cancel = btn("取消", false);
                    cancel.setTextColor(0xFFE5484D);
                    cancel.setOnClickListener(v -> { t.cancelled = true; t.state = "取消中…"; renderTransfers(); });
                    row.addView(cancel);
                }
                if (row.getChildCount() > 0) card.addView(row);
                LinearLayout.LayoutParams clp = lp(-1, -2); clp.topMargin = dp(10);
                card.setBackground(glassBg(24));
                transferBox.addView(card, clp);
            }
        }
    }

    void download(Item it) {
        setStatus("下载 " + it.name + "…");
        Task t = new Task();
        t.name = it.name; t.state = "下载中"; t.isDownload = true;
        tasks.add(0, t);
        TransferService.start(this, "正在下载 " + it.name, () -> t.cancelled = true);
        io.execute(() -> {
            try {
                HttpURLConnection c = open(base() + "?dl=" + enc(it.name), "GET");
                long total = c.getContentLengthLong();
                t.size = total;
                showProgress(0);
                // 保存到手机公共「下载」文件夹，文件管理器里能找到
                android.content.ContentValues values = new android.content.ContentValues();
                values.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, it.name);
                values.put(android.provider.MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/虎啸网盘");
                android.net.Uri uri = getContentResolver().insert(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new Exception("无法创建下载文件");
                try (InputStream in = c.getInputStream();
                     OutputStream os = getContentResolver().openOutputStream(uri)) {
                    byte[] buf = new byte[65536]; long done = 0; int n;
                    while ((n = in.read(buf)) > 0) {
                        if (t.cancelled) throw new Exception("已取消");
                        os.write(buf, 0, n); done += n;
                        if (total > 0) {
                            t.percent = (int) (done * 100 / total);
                            showProgress(t.percent);
                            TransferService.update(this, "正在下载 " + it.name,
                                t.percent + "% · " + human(done) + "/" + human(total), t.percent);
                        }
                    }
                }
                hideProgress();
                t.percent = 100; t.state = "下载完成"; t.done = true;
                TransferService.finish(this, "下载完成", it.name);
                setStatus("已下载到 下载/虎啸网盘/" + it.name);
                toast("下载完成，在 下载/虎啸网盘 文件夹");
            } catch (Exception e) {
                hideProgress();
                t.state = "下载失败：" + e.getMessage(); t.failed = true;
                TransferService.finish(this, "下载失败", it.name + "：" + e.getMessage());
                toast("下载失败：" + e.getMessage());
            }
            runOnUiThread(this::renderTransfers);
        });
    }

    void share(Item it) {
        io.execute(() -> {
            try {
                String resp = postForm(base(), "share_new=" + enc(it.name));
                String url = new JSONObject(resp).getString("url");
                runOnUiThread(() -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("share", url));
                    glassDialog("分享链接已复制",
                        tv(url + "\n\n免登录下载。取消分享后链接失效。", 14, cMuted(), false),
                        "好", null, "取消分享", () -> io.execute(() -> {
                            try { postForm(base(), "share_del=" + enc(it.name)); toast("已取消分享"); refresh(); }
                            catch (Exception e) { toast("失败：" + e.getMessage()); }
                        }), true);
                });
                refresh();
            } catch (Exception e) { toast("分享失败：" + e.getMessage()); }
        });
    }

    void confirmDelete(Item it) {
        glassDialog("删除文件", tv("删除「" + it.name + "」？", 15, cMuted(), false),
            "删除", () -> io.execute(() -> {
                try { postForm(base(), "del=" + enc(it.name)); toast("已删除"); refresh(); }
                catch (Exception e) { toast("删除失败：" + e.getMessage()); }
            }), "取消", null, true);
    }

    List<Item> selectedItems() {
        List<Item> out = new ArrayList<>();
        for (Item it : lastItems) if (selected.contains(it.name)) out.add(it);
        return out;
    }
    void batchDownload() {
        for (Item it : selectedItems()) download(it);
        selected.clear();
        switchPage(2);
    }
    void batchShare() {
        List<Item> items = selectedItems();
        io.execute(() -> {
            StringBuilder sb = new StringBuilder();
            for (Item it : items) {
                try {
                    String resp = postForm(base(), "share_new=" + enc(it.name));
                    sb.append(it.name).append("\n")
                      .append(new JSONObject(resp).getString("url")).append("\n\n");
                } catch (Exception ignored) {}
            }
            String text = sb.toString();
            runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("shares", text));
                glassDialog("批量分享链接已复制", tv(text, 13, cMuted(), false),
                    "好", null, null, null, true);
            });
            selected.clear();
            refresh();
        });
    }
    void batchDelete() {
        List<Item> items = selectedItems();
        glassDialog("批量删除", tv("删除选中的 " + items.size() + " 个文件？", 15, cMuted(), false),
            "删除", () -> io.execute(() -> {
                for (Item it : items) {
                    try { postForm(base(), "del=" + enc(it.name)); } catch (Exception ignored) {}
                }
                selected.clear();
                toast("批量删除完成");
                refresh();
            }), "取消", null, true);
    }

    // vector line icons drawn programmatically (no emoji)
    android.graphics.drawable.Drawable lineIcon(String kind, int color) {
        return new android.graphics.drawable.Drawable() {
            public void draw(android.graphics.Canvas c) {
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                p.setColor(color); p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(dp(2)); p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
                float w = getBounds().width(), h = getBounds().height();
                float u = w / 24f;
                android.graphics.Path path = new android.graphics.Path();
                switch (kind) {
                    case "sort":
                        c.drawLine(7*u,4*u,7*u,20*u,p); c.drawLine(4*u,17*u,7*u,20*u,p); c.drawLine(10*u,17*u,7*u,20*u,p);
                        c.drawLine(17*u,20*u,17*u,4*u,p); c.drawLine(14*u,7*u,17*u,4*u,p); c.drawLine(20*u,7*u,17*u,4*u,p);
                        break;
                    case "grid":
                        c.drawRoundRect(4*u,4*u,11*u,11*u,2*u,2*u,p);
                        c.drawRoundRect(13*u,4*u,20*u,11*u,2*u,2*u,p);
                        c.drawRoundRect(4*u,13*u,11*u,20*u,2*u,2*u,p);
                        c.drawRoundRect(13*u,13*u,20*u,20*u,2*u,2*u,p);
                        break;
                    case "theme":
                        c.drawCircle(12*u,12*u,8*u,p);
                        p.setStyle(android.graphics.Paint.Style.FILL);
                        path.moveTo(12*u,4*u); path.arcTo(new android.graphics.RectF(4*u,4*u,20*u,20*u),-90,180); path.close();
                        c.drawPath(path,p);
                        break;
                    case "server":
                        c.drawRoundRect(4*u,5*u,20*u,11*u,2*u,2*u,p);
                        c.drawRoundRect(4*u,13*u,20*u,19*u,2*u,2*u,p);
                        p.setStyle(android.graphics.Paint.Style.FILL);
                        c.drawCircle(7.5f*u,8*u,1.2f*u,p); c.drawCircle(7.5f*u,16*u,1.2f*u,p);
                        break;
                    case "lock":
                        c.drawRoundRect(5*u,11*u,19*u,20*u,2*u,2*u,p);
                        path.moveTo(8*u,11*u); path.lineTo(8*u,8*u);
                        path.arcTo(new android.graphics.RectF(8*u,4*u,16*u,12*u),180,180);
                        path.lineTo(16*u,11*u); c.drawPath(path,p);
                        p.setStyle(android.graphics.Paint.Style.FILL);
                        c.drawCircle(12*u,15.5f*u,1.6f*u,p);
                        break;
                    case "shield":
                        path.moveTo(12*u,3*u); path.lineTo(19*u,6*u); path.lineTo(19*u,12*u);
                        path.cubicTo(19*u,17*u,16*u,19.5f*u,12*u,21*u);
                        path.cubicTo(8*u,19.5f*u,5*u,17*u,5*u,12*u);
                        path.lineTo(5*u,6*u); path.close(); c.drawPath(path,p);
                        c.drawLine(9*u,12*u,11*u,14*u,p); c.drawLine(11*u,14*u,15*u,9.5f*u,p);
                        break;
                    case "cloud":
                        path.moveTo(7*u,18*u); path.arcTo(new android.graphics.RectF(3*u,10*u,11*u,18*u),90,180);
                        path.arcTo(new android.graphics.RectF(8*u,5*u,18*u,15*u),180,180);
                        path.arcTo(new android.graphics.RectF(15*u,11*u,21*u,18*u),-90,180);
                        path.close(); c.drawPath(path,p);
                        break;
                    case "home":
                        path.moveTo(4*u,11*u); path.lineTo(12*u,4*u); path.lineTo(20*u,11*u); c.drawPath(path,p);
                        c.drawRoundRect(6*u,10*u,18*u,20*u,1*u,1*u,p);
                        break;
                    case "image":
                        c.drawRoundRect(4*u,5*u,20*u,19*u,2*u,2*u,p);
                        p.setStyle(android.graphics.Paint.Style.FILL);
                        c.drawCircle(9*u,10*u,1.6f*u,p);
                        p.setStyle(android.graphics.Paint.Style.STROKE);
                        path.moveTo(4*u,17*u); path.lineTo(10*u,12*u); path.lineTo(14*u,15*u);
                        path.lineTo(17*u,13*u); path.lineTo(20*u,16*u); c.drawPath(path,p);
                        break;
                    case "transfer":
                        c.drawLine(7*u,4*u,7*u,16*u,p); c.drawLine(4*u,13*u,7*u,16*u,p); c.drawLine(10*u,13*u,7*u,16*u,p);
                        c.drawLine(17*u,20*u,17*u,8*u,p); c.drawLine(14*u,11*u,17*u,8*u,p); c.drawLine(20*u,11*u,17*u,8*u,p);
                        break;
                    case "plus":
                        c.drawLine(12*u,5*u,12*u,19*u,p); c.drawLine(5*u,12*u,19*u,12*u,p);
                        break;
                    case "check":
                        c.drawLine(5*u,13*u,10*u,18*u,p); c.drawLine(10*u,18*u,19*u,6*u,p);
                        break;
                    case "dots":
                        p.setStyle(android.graphics.Paint.Style.FILL);
                        c.drawCircle(12*u,5*u,1.8f*u,p); c.drawCircle(12*u,12*u,1.8f*u,p); c.drawCircle(12*u,19*u,1.8f*u,p);
                        break;
                    case "video":
                        c.drawRoundRect(3*u,6*u,15*u,18*u,2*u,2*u,p);
                        path.moveTo(15*u,10*u); path.lineTo(21*u,7*u); path.lineTo(21*u,17*u); path.lineTo(15*u,14*u); c.drawPath(path,p);
                        break;
                    case "doc":
                        path.moveTo(7*u,3*u); path.lineTo(15*u,3*u); path.lineTo(19*u,7*u); path.lineTo(19*u,21*u); path.lineTo(7*u,21*u); path.close(); c.drawPath(path,p);
                        c.drawLine(10*u,12*u,16*u,12*u,p); c.drawLine(10*u,16*u,16*u,16*u,p);
                        break;
                    case "zip":
                        c.drawRoundRect(6*u,3*u,18*u,21*u,2*u,2*u,p);
                        c.drawLine(12*u,3*u,12*u,21*u,p);
                        break;
                    case "music":
                        path.moveTo(9*u,18*u); path.lineTo(9*u,5*u); path.lineTo(19*u,3*u); path.lineTo(19*u,16*u); c.drawPath(path,p);
                        c.drawCircle(6.5f*u,18*u,2.5f*u,p); c.drawCircle(16.5f*u,16*u,2.5f*u,p);
                        break;
                    case "app":
                        c.drawRoundRect(5*u,5*u,19*u,19*u,4*u,4*u,p);
                        c.drawLine(9*u,10*u,9*u,10.1f*u,p); c.drawLine(15*u,10*u,15*u,10.1f*u,p);
                        path.moveTo(9*u,15*u); path.quadTo(12*u,17.5f*u,15*u,15*u); c.drawPath(path,p);
                        break;
                    case "user":
                        c.drawCircle(12*u,8*u,4*u,p);
                        path.moveTo(4.5f*u,20*u);
                        path.cubicTo(6*u,15.5f*u,9*u,14*u,12*u,14*u);
                        path.cubicTo(15*u,14*u,18*u,15.5f*u,19.5f*u,20*u);
                        c.drawPath(path,p);
                        break;
                    case "gear": {
                        p.setStyle(android.graphics.Paint.Style.FILL);
                        for (int i = 0; i < 8; i++) {
                            c.save();
                            c.rotate(i * 45, 12*u, 12*u);
                            c.drawRoundRect(10.4f*u, 2.6f*u, 13.6f*u, 7*u, 1.2f*u, 1.2f*u, p);
                            c.restore();
                        }
                        c.drawCircle(12*u, 12*u, 6.4f*u, p);
                        p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
                        c.drawCircle(12*u, 12*u, 2.8f*u, p);
                        p.setXfermode(null);
                        break;
                    }
                }
            }
            public void setAlpha(int a) {}
            public void setColorFilter(android.graphics.ColorFilter f) {}
            public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }
    android.graphics.drawable.Drawable navIcon(int idx, int color) {
        String[] kinds = {"home", "image", "transfer", "gear"};
        return lineIcon(kinds[idx], color);
    }


    String fileIconKind(String name) {
        switch (fileCategory(name)) {
            case 1: return "image";
            case 2: return "video";
            case 3: return "doc";
            case 4: return "zip";
            case 5: return "music";
            default: return ext(name).equals("apk") ? "app" : "doc";
        }
    }
    int fileIconColor(String name) {
        switch (fileCategory(name)) {
            case 1: return 0xFF2E9E6B;
            case 2: return 0xFFE5484D;
            case 3: return ext(name).equals("pdf") ? 0xFFE5484D : 0xFF4F6DF5;
            case 4: return 0xFFF59E0B;
            case 5: return 0xFF9B5CF6;
            default: return 0xFF68738F;
        }
    }
    int fileIconBg(String name) {
        int c = fileIconColor(name);
        return dark ? (0x33000000 | (c & 0xFFFFFF)) : (0x1F000000 | (c & 0xFFFFFF));
    }
    String middleEllipsis(String name, int maxChars) {
        if (name.length() <= maxChars) return name;
        int dot = name.lastIndexOf('.');
        String extPart = dot > 0 ? name.substring(dot) : "";
        int keep = maxChars - extPart.length() - 1;
        int head = Math.max(4, keep * 2 / 3);
        int tail = Math.max(2, keep - head);
        String base = dot > 0 ? name.substring(0, dot) : name;
        if (base.length() <= head + tail) return name;
        return base.substring(0, head) + "…" + base.substring(base.length() - tail) + extPart;
    }

    void buildSettings() {
        settingsBox.removeAllViews();
        settingsBox.addView(tv("设置", 28, cText(), true));

        // account card
        LinearLayout account = new LinearLayout(this);
        account.setOrientation(LinearLayout.VERTICAL);
        account.setPadding(dp(18), dp(14), dp(18), dp(14));
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout avatar = new FrameLayout(this);
        GradientDrawable avBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xFF29C9FF, 0xFF7656FF});
        avBg.setCornerRadius(dp(999));
        avatar.setBackground(avBg);
        ImageView avIcon = new ImageView(this);
        avIcon.setImageResource(R.drawable.logo);
        avIcon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avIcon.setClipToOutline(true);
        avIcon.setOutlineProvider(new android.view.ViewOutlineProvider() {
            public void getOutline(android.view.View v, android.graphics.Outline o) {
                o.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
        FrameLayout.LayoutParams avLp = new FrameLayout.LayoutParams(dp(52), dp(52));
        avLp.gravity = Gravity.CENTER;
        avatar.addView(avIcon, avLp);
        topRow.addView(avatar, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout pTexts = new LinearLayout(this);
        pTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ptLp = lp(-2, -2); ptLp.leftMargin = dp(14);
        pTexts.addView(tv("虎啸用户", 17, cText(), true));
        pTexts.addView(tv("私有云盘", 13, cMuted(), false));
        topRow.addView(pTexts, ptLp);
        account.addView(topRow);
        long usedBytes = parseSize(lastUsed);
        int pct = TOTAL_BYTES>0 ? (int) Math.min(100, usedBytes * 100 / TOTAL_BYTES) : 0;
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100); bar.setProgress(pct);
        LinearLayout.LayoutParams barLp = lp(-1, dp(8)); barLp.topMargin = dp(16);
        account.addView(bar, barLp);
        TextView capInfo = tv(lastUsed.isEmpty()
            ? "存储空间加载中…"
            : "已用 " + lastUsed + " / " + human(TOTAL_BYTES) + " · 可用 " + human(FREE_BYTES) + " · " + lastItems.size() + " 个文件", 13, cMuted(), false);
        capInfo.setPadding(0, dp(8), 0, 0);
        account.addView(capInfo);
        LinearLayout.LayoutParams accLp = lp(-1, -2); accLp.topMargin = dp(16);
        account.setBackground(glassBg(24));
        settingsBox.addView(account, accLp);

        String[] sortLabels = {"时间：最新优先", "时间：最早优先", "名称：升序",
            "名称：降序", "大小：从大到小", "大小：从小到大"};
        String[] themeLabels = {"跟随系统", "浅色模式", "深色模式"};

        addSettingGroup("显示与外观");
        LinearLayout g1 = settingCard();
        g1.addView(settingRow("sort", "排序方式", sortLabels[sortMode], null, () -> {
            sortMode = (sortMode + 1) % 6;
            prefs.edit().putInt("sortMode", sortMode).apply();
            buildSettings(); render(lastItems, lastUsed);
            toast(sortLabels[sortMode]);
        }));
        g1.addView(divider());
        g1.addView(settingRow("theme", "主题", themeLabels[prefs.getInt("themeMode", 0)], null, () -> {
            int next = (prefs.getInt("themeMode", 0) + 1) % 3;
            prefs.edit().putInt("themeMode", next).apply();
            recreate();
        }));
        settingsBox.addView(g1);

        addSettingGroup("服务器");
        LinearLayout g2 = settingCard();
        g2.addView(settingRow("server", "自定义服务器", null, hasServer() ? base() : "未填写",
            () -> showServerUrlDialog(() -> { buildSettings(); startSession(); })));
        settingsBox.addView(g2);

        addSettingGroup("账号与安全");
        LinearLayout g3 = settingCard();
        g3.addView(settingRow("lock", "修改密码", null, null, this::showChangePassword));
        g3.addView(divider());
        g3.addView(settingRow("user", "修改用户名", prefs.getString("username", "admin"), null, this::showChangeUsername));
        g3.addView(divider());
        g3.addView(settingRow("shield", "清除本地登录状态", null, null, () ->
            glassDialog("清除本地登录状态",
                tv("将清除保存的密码和会话，下次需要重新输入密码。", 15, cMuted(), false),
                "清除", () -> {
                    cookie = "";
                    prefs.edit().remove("cookie").remove("password").apply();
                    toast("已清除");
                    switchPage(0); showLogin();
                }, "取消", null, true)));
        settingsBox.addView(g3);

        // logout standalone card
        LinearLayout logoutCard = settingCard();
        TextView logout = tv("退出登录", 16, 0xFFE5484D, false);
        logout.setGravity(Gravity.CENTER);
        logout.setPadding(0, dp(18), 0, dp(18));
        logoutCard.addView(logout);
        LinearLayout.LayoutParams loLp = lp(-1, -2); loLp.topMargin = dp(20);
        logoutCard.setOnClickListener(v ->
            glassDialog("退出登录",
                tv("退出并清除保存的密码？", 15, cMuted(), false),
                "退出登录", () -> {
                    cookie = "";
                    prefs.edit().remove("cookie").remove("password").apply();
                    if (fileAdapter != null) { listRows.clear(); fileAdapter.notifyDataSetChanged(); }
                    switchPage(0); showLogin();
                }, "取消", null, true));
        logoutCard.setBackground(glassBg(24));
        settingsBox.addView(logoutCard, loLp);


        TextView footer = tv("虎啸网盘 v" + UpdateManager.currentVersion(this), 12, cMuted(), false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(20), 0, dp(40));
        settingsBox.addView(footer);
    }
    void addSettingGroup(String titleText) {
        TextView t = tv(titleText, 13, cMuted(), true);
        t.setPadding(dp(4), dp(16), 0, dp(6));
        settingsBox.addView(t);
    }
    LinearLayout settingCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(glassBg(24));
        return card;
    }
    View divider() {
        View d = new View(this);
        d.setBackgroundColor(dark ? 0x33FFFFFF : 0xFFDFE6F8);
        LinearLayout.LayoutParams dlp = lp(-1, Math.max(1, dp(1) / 2));
        dlp.leftMargin = dp(64);
        d.setLayoutParams(dlp);
        return d;
    }
    View settingRow(String icon, String name, String value, String subtitle, DialogAction action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(8), dp(16), dp(8));
        row.setMinimumHeight(dp(56));
        FrameLayout iconBox = new FrameLayout(this);
        iconBox.setBackground(round(dark ? 0xFF232B4A : 0xFFE3E9FF, 10));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(lineIcon(icon, cAccent()));
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(dp(22), dp(22));
        ivLp.gravity = Gravity.CENTER;
        iconBox.addView(iv, ivLp);
        row.addView(iconBox, new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams txLp = new LinearLayout.LayoutParams(0, -2, 1);
        txLp.leftMargin = dp(12);
        texts.addView(tv(name, 16, cText(), false));
        if (subtitle != null) {
            TextView sub = tv(subtitle, 13, cMuted(), false);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            texts.addView(sub);
        }
        row.addView(texts, txLp);
        if (value != null) {
            TextView val = tv(value, 14, cMuted(), false);
            val.setPadding(0, 0, dp(4), 0);
            row.addView(val);
        }
        row.addView(tv("›", 20, cMuted(), false));
        row.setOnClickListener(v -> action.run());
        return row;
    }

    void showChangeUsername() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText cur = styledField("当前密码", true);
        EditText nu = styledField("新用户名（3-32位）", false);
        box.addView(cur); box.addView(nu);
        glassDialog("修改用户名", box, "确认修改", () -> io.execute(() -> {
            try {
                String body = "chguser=1&cur=" + enc(cur.getText().toString())
                    + "&newuser=" + enc(nu.getText().toString().trim());
                String html = postForm(base(), body);
                if (html.contains("用户名已修改")) {
                    prefs.edit().putString("username", nu.getText().toString().trim()).apply();
                    toast("用户名已修改"); runOnUiThread(this::buildSettings);
                } else toast("修改失败，请检查输入");
            } catch (Exception e) { toast("修改失败：" + e.getMessage()); }
        }), "取消", null, true);
    }

    void showChangePassword() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText cur = styledField("当前密码", true);
        EditText nw = styledField("新密码（至少6位）", true);
        EditText nw2 = styledField("再输入一次", true);
        box.addView(cur); box.addView(nw); box.addView(nw2);
        glassDialog("修改密码", box, "确认修改", () -> io.execute(() -> {
            try {
                String body = "chgpass=1&cur=" + enc(cur.getText().toString())
                    + "&new=" + enc(nw.getText().toString())
                    + "&new2=" + enc(nw2.getText().toString());
                String html = postForm(base(), body);
                if (html.contains("密码已修改")) {
                    prefs.edit().putString("password", nw.getText().toString()).apply();
                    toast("密码已修改");
                } else toast("修改失败，请检查输入");
            } catch (Exception e) { toast("修改失败：" + e.getMessage()); }
        }), "取消", null, true);
    }

    // ---- HTTP ----
    HttpURLConnection open(String url, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000); c.setReadTimeout(120000);
        if (!cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
        return c;
    }
    String get(String url) throws Exception {
        HttpURLConnection c = open(url, "GET");
        int code = c.getResponseCode();
        String body = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
        if (code >= 400) throw new Exception(code + " " + body);
        return body;
    }
    String postForm(String url, String body) throws Exception {
        HttpURLConnection c = open(url, "POST");
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        writeBody(c, body);
        int code = c.getResponseCode();
        String resp = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
        if (code >= 400) throw new Exception(code + " " + resp);
        return resp;
    }
    void postChunk(String id, int index, byte[] data, int len) throws Exception {
        String boundary = "----NetdiskBoundary" + System.nanoTime();
        HttpURLConnection c = open(base() + "?action=chunk", "POST");
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        c.setDoOutput(true);
        try (OutputStream os = c.getOutputStream()) {
            String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"id\"\r\n\r\n" + id + "\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"index\"\r\n\r\n" + index + "\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"chunk\"; filename=\"chunk\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n";
            os.write(head.getBytes(StandardCharsets.UTF_8));
            os.write(data, 0, len);
            os.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        if (code >= 400) throw new Exception("chunk " + code);
        readAll(c.getInputStream());
    }
    void writeBody(HttpURLConnection c, String body) throws Exception {
        c.setDoOutput(true);
        try (OutputStream os = c.getOutputStream()) {
            os.write(body.getBytes(StandardCharsets.UTF_8));
        }
    }
    String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line; while ((line = r.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }
    String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }
    void setStatus(String s) { runOnUiThread(() -> status.setText(s)); }
    void showProgress(int p) {
        runOnUiThread(() -> { progress.setVisibility(View.VISIBLE); progress.setProgress(p); });
    }
    void hideProgress() { runOnUiThread(() -> progress.setVisibility(View.GONE)); }
    void toast(String s) {
        runOnUiThread(() -> Toast.makeText(this, s, Toast.LENGTH_LONG).show());
    }
}
