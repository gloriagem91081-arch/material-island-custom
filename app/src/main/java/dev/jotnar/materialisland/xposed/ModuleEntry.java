package dev.jotnar.materialisland.xposed;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * LSPosed 模塊入口。
 *
 * 第 1 步（完成）：骨架 + 參數橋，SystemUI/system_server 讀 island_module 鏡像 prefs。
 * 第 2 步（本版）：宿主窗口搬進 SystemUI——模塊在 SystemUI 進程內創建 overlay 窗口，
 * 按參數橋設置（offsetX/Y、wing、pillPadding、paused）繪製靜態膠囊，設置變更即時更新位置/尺寸。
 * 舊路徑（無障礙 + 通知監聽）保留作回退，不刪、不改；播放/通知/系統功能後續步驟逐個切換。
 * 所有宿主操作包 try/catch，失敗只打日誌，絕不拖垮 SystemUI。
 */
public class ModuleEntry implements IXposedHookLoadPackage {

    private static final String TAG = "MaterialIslandModule";
    private static final String SELF_PACKAGE = "dev.jotnar.materialisland";
    private static final String BRIDGE_PREFS = "island_module";
    private static final String KEY_SETTINGS_JSON = "settings_json";

    // 防止被 GC：prefs 與監聽器、宿主窗口都掛靜態引用。
    private static XSharedPreferences bridgePrefs;
    private static SharedPreferences.OnSharedPreferenceChangeListener bridgeListener;
    private static Context hostContext;
    private static WindowManager hostWm;
    private static HostView hostView;
    private static WindowManager.LayoutParams hostParams;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        String pkg = lpparam.packageName;
        if (!"com.android.systemui".equals(pkg) && !"android".equals(pkg)) {
            return;
        }
        if (!pkg.equals(lpparam.processName)) {
            return;
        }
        Log.i(TAG, "skeleton loaded in " + pkg + " process=" + lpparam.processName);

        try {
            bridgePrefs = new XSharedPreferences(SELF_PACKAGE, BRIDGE_PREFS);
            logBridge(bridgePrefs);
            bridgeListener = (sharedPreferences, key) -> {
                bridgePrefs.reload();
                logBridge(bridgePrefs);
                if (hostView != null) {
                    new Handler(Looper.getMainLooper()).post(ModuleEntry::applyHostSettings);
                }
            };
            bridgePrefs.registerOnSharedPreferenceChangeListener(bridgeListener);
        } catch (Throwable t) {
            Log.w(TAG, "param bridge read failed", t);
        }

        if ("com.android.systemui".equals(pkg)) {
            installHostHook(lpparam.classLoader);
        }
    }

    private static void logBridge(XSharedPreferences prefs) {
        prefs.reload();
        String json = prefs.getString(KEY_SETTINGS_JSON, null);
        if (json == null) {
            Log.i(TAG, "param bridge: no settings yet (open the app once to mirror them)");
        } else {
            Log.i(TAG, "param bridge: settings readable, length=" + json.length());
        }
    }

    // ── 第 2 步：SystemUI 宿主窗口 ─────────────────────────────────────

    private static void installHostHook(ClassLoader classLoader) {
        try {
            // Instrumentation.callApplicationOnCreate 保證在主線程、Application 就緒後觸發，
            // 不依賴 SystemUIApplication 是否呼叫 super.onCreate。
            XposedHelpers.findAndHookMethod(
                    "android.app.Instrumentation", classLoader,
                    "callApplicationOnCreate", Application.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                Application app = (Application) param.args[0];
                                if (app != null && hostView == null) {
                                    createHostWindow(app);
                                }
                            } catch (Throwable t) {
                                Log.w(TAG, "host window create failed", t);
                            }
                        }
                    });
            Log.i(TAG, "host hook installed");
        } catch (Throwable t) {
            Log.w(TAG, "host hook install failed", t);
        }
    }

    private static void createHostWindow(Context context) {
        hostContext = context;
        hostWm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (hostWm == null) {
            Log.w(TAG, "host window: no WindowManager");
            return;
        }
        Settings s = readSettings();
        hostView = new HostView(context);
        hostParams = new WindowManager.LayoutParams(
                dp(s.widthDp()), dp(s.heightDp()),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        hostParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hostParams.x = dp(s.offsetXDp);
        hostParams.y = dp(4f + s.offsetYDp);
        hostParams.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        hostParams.setTitle("MaterialIslandHost");
        hostView.setVisibility(s.paused ? View.GONE : View.VISIBLE);
        hostWm.addView(hostView, hostParams);
        Log.i(TAG, "host window added in SystemUI: w=" + s.widthDp() + "dp h=" + s.heightDp()
                + "dp x=" + s.offsetXDp + "dp y=" + (4f + s.offsetYDp) + "dp paused=" + s.paused);
    }

    private static void applyHostSettings() {
        try {
            if (hostView == null || hostWm == null || hostParams == null) return;
            Settings s = readSettings();
            hostParams.width = dp(s.widthDp());
            hostParams.height = dp(s.heightDp());
            hostParams.x = dp(s.offsetXDp);
            hostParams.y = dp(4f + s.offsetYDp);
            hostView.setVisibility(s.paused ? View.GONE : View.VISIBLE);
            hostWm.updateViewLayout(hostView, hostParams);
            hostView.invalidate();
            Log.i(TAG, "host window updated: w=" + s.widthDp() + "dp h=" + s.heightDp()
                    + "dp x=" + s.offsetXDp + "dp y=" + (4f + s.offsetYDp) + "dp paused=" + s.paused);
        } catch (Throwable t) {
            Log.w(TAG, "host window update failed", t);
        }
    }

    private static int dp(float value) {
        float density = hostContext != null
                ? hostContext.getResources().getDisplayMetrics().density : 2.75f;
        return Math.round(value * density);
    }

    /** 從參數橋 JSON 讀宿主需要的幾個字段；缺失用 IslandSettings 預設值。 */
    private static Settings readSettings() {
        Settings s = new Settings();
        try {
            if (bridgePrefs == null) return s;
            bridgePrefs.reload();
            String json = bridgePrefs.getString(KEY_SETTINGS_JSON, null);
            if (json == null) return s;
            s.offsetXDp = floatField(json, "offsetXDp", s.offsetXDp);
            s.offsetYDp = floatField(json, "offsetYDp", s.offsetYDp);
            s.pillPaddingDp = floatField(json, "pillPaddingDp", s.pillPaddingDp);
            s.wingDp = floatField(json, "wingDp", s.wingDp);
            s.paused = boolField(json, "paused", s.paused);
        } catch (Throwable t) {
            Log.w(TAG, "host settings parse failed, using defaults", t);
        }
        return s;
    }

    private static float floatField(String json, String key, float fallback) {
        Matcher m = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)")
                .matcher(json);
        if (m.find()) {
            try {
                return Float.parseFloat(m.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static boolean boolField(String json, String key, boolean fallback) {
        Matcher m = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*(true|false)").matcher(json);
        return m.find() ? Boolean.parseBoolean(m.group(1)) : fallback;
    }

    private static final class Settings {
        float offsetXDp = 0f;
        float offsetYDp = 0f;
        float pillPaddingDp = 5f;
        float wingDp = 68f;
        boolean paused = false;

        /** 兩翼 + 中央攝像頭區（約 36dp），與舊膠囊緊湊形態同量級。 */
        float widthDp() {
            return wingDp * 2f + 36f;
        }

        float heightDp() {
            return 28f + pillPaddingDp * 2f;
        }
    }

    /** 靜態膠囊繪製：第 2 步最小可見版本，黑膠囊 + 中央五根細線（波形佔位）。 */
    static final class HostView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

        HostView(Context context) {
            super(context);
            fill.setColor(Color.BLACK);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setColor(Color.argb(90, 255, 255, 255));
            stroke.setStrokeWidth(dp(0.7f));
            line.setColor(Color.WHITE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeWidth(dp(2f));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            RectF rect = new RectF(1f, 1f, w - 1f, h - 1f);
            float radius = h / 2f;
            canvas.drawRoundRect(rect, radius, radius, fill);
            canvas.drawRoundRect(rect, radius, radius, stroke);
            // 中央五根細線，高度遞增再遞減，作播放波形的靜態佔位。
            float cx = w / 2f;
            float cy = h / 2f;
            float[] heights = {0.30f, 0.55f, 0.80f, 0.55f, 0.30f};
            float gap = dp(5f);
            for (int i = 0; i < heights.length; i++) {
                float x = cx + (i - 2) * gap;
                float half = h * heights[i] / 2f;
                canvas.drawLine(x, cy - half, x, cy + half, line);
            }
        }
    }
}
