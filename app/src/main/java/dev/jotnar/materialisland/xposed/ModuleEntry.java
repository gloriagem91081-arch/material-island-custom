package dev.jotnar.materialisland.xposed;

import android.app.ActivityManager;
import android.app.Application;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.DisplayCutout;
import android.view.WindowInsets;
import android.view.WindowMetrics;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * LSPosed 模塊入口。
 *
 * 第 1 步（完成）：骨架 + 參數橋，SystemUI/system_server 讀 island_module 鏡像 prefs。
 * 第 2 步（完成）：宿主窗口搬進 SystemUI——模塊在 SystemUI 進程內創建 overlay 窗口，
 * 按參數橋設置（offsetX/Y、wing、pillPadding、paused）繪製膠囊，設置變更即時更新位置/尺寸。
 * 第 3 步（本版）：播放與前台隱藏——SystemUI 內以 MediaSessionManager 接媒體會話
 * （SystemUI 持 MEDIA_CONTENT_CONTROL，listener 傳 null），前台包名以
 * ActivityTaskManager 反射為主、UsageStats/進程列表兜底，替代無障礙偵測。
 * 顯隱規則：後台播放顯示；播放應用在前台且 hideMediaWhenAppOpen 時隱藏；
 * 暫停/停止/無會話隱藏；paused 或 media 關閉隱藏；blockedApps 不顯示。
 * 舊路徑（無障礙 + 通知監聽）保留作回退，不刪、不改；通知/系統功能後續步驟逐個切換。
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
    // 成功加入的窗口類型快取：每次顯示置頂時只用它重加，
    // 不再逐級重試失敗類型（例外刷屏 + 移除/重加期間閃爍）。
    private static int hostWindowType;
    // 設置快取（1 秒 TTL）：onDraw 每幀讀設置會 reload prefs + 正則解析 JSON，
    // 在 SystemUI 主線程 20fps 重複做是浪費；參數橋變更時主動失效。
    private static volatile Settings cachedSettings;
    private static volatile long cachedSettingsAtMs;
    // 膠囊淡出開始時刻：淡出期間避讓圖標先不滑回，避免壓在半透明膠囊下。
    private static long hideStartedAtMs;
    private static long lastReaddAtMs;
    private static String lastSettingsSig;
    private static List<View> cachedStatusRoots;
    private static long cachedStatusRootsAtMs;
    private static Map<View, Rect> scanBoundsCache;

    // 第 3 步狀態：媒體會話、前台包名、顯隱評估。
    // 懶初始化：LSPosed 在 zygote fork 階段載入入口類時主 Looper 尚不存在，
    // 靜態初始化 new Handler() 會 ExceptionInInitializerError 令模塊整體未載入。
    // 必須等 Application 就緒（createHostWindow/startMediaMonitor）才建立。
    private static Handler mainHandler;

    private static Handler mainHandler() {
        Handler h = mainHandler;
        if (h == null) {
            Looper looper = Looper.getMainLooper();
            if (looper == null) return null;
            h = new Handler(looper);
            mainHandler = h;
        }
        return h;
    }
    private static MediaSessionManager mediaSessionManager;
    private static final Map<MediaController, MediaController.Callback> mediaCallbacks =
            new IdentityHashMap<>();
    private static String playingPkg;
    private static MediaController playingController;
    private static String playingTitle;
    private static String playingArtist;
    private static boolean expanded;
    private static long expandedAtMs;
    private static final Runnable autoCollapseRunnable = () -> {
        if (expanded) setExpanded(false, "auto-collapse");
    };
    private static Bitmap playingArt;
    private static int playingAccent = Color.WHITE;
    private static String foregroundPkg;
    // 即時前台事件監聽器（Proxy 實作隱藏 AIDL 接口），靜態持有防 GC。
    // Proxy 的 asBinder() 必須返回真 Binder：系統側註冊時 writeStrongInterface
    // 取 asBinder() 傳遞，返回 null 會令 system_server 收到空 binder，
    // registerProcessObserver 直接 NPE、TaskStackListener 則靜默註冊了個空殼，
    // 兩條事件路徑都等於沒接上，只剩輪詢等 topActivity 變化（完全退出才跳）。
    private static Object processObserver;
    private static Object taskStackListener;
    private static CallbackBinder processObserverBinder;
    private static CallbackBinder taskStackBinder;
    // 滑出瞬間覆寫：ProcessObserver 報告播放應用 foregroundActivities=false 時，
    // 轉場動畫期間 topActivity 仍是該應用，輪詢/爆發檢查會把前台改回去令膠囊遲跳。
    // 覆寫有效期內評估時視播放應用已離開前台；收到 foreground=true 即清除，
    // 超時後 topActivity 已切到桌面，覆寫自然失效。
    private static String fgActivitiesOffPkg;
    private static long fgActivitiesOffAtMs;
    // Recents 手勢覆寫（最早信號）：桌面滑出時 launcher 呼叫 system_server 的
    // ActivityTaskManagerService.startRecentsActivity，應用脫離全屏開始縮小的
    // 那一刻就觸發，比 ProcessObserver（完全進入最近任務才報 foreground=false）
    // 早整個轉場。system_server 側 hook 後廣播到 SystemUI，這裡收到即覆寫顯示；
    // onAnimationFinished(toHome=false)/cancel = 滑回全屏，立刻清覆寫藏起。
    private static final String ACTION_RECENTS_EVENT =
            "dev.jotnar.materialisland.RECENTS_EVENT";
    private static boolean recentsGestureActive;
    private static long recentsGestureAtMs;
    private static BroadcastReceiver recentsReceiver;
    // system_server 側專用背景線程：recents hook 回調在 WindowManagerGlobalLock
    // 持有期間觸發，絕不能同步 sendBroadcast（AMS.broadcastIntent 要拿
    // ActivityManagerService 鎖，與 OomAdjuster 持 AMS 鎖等 WM 鎖形成鎖序反轉
    // 死鎖，2026-12-25 01:05 實機 ANR 證實）。回調只 post 到此線程立刻返回，
    // 廣播在鎖外異步發。線程在 hook 安裝時（無鎖）預先啟動。
    private static HandlerThread recentsThread;
    private static Handler recentsHandler;
    private static String lastRecentsEvent;
    private static long lastRecentsEventAtMs;
    // ActivityTaskManager 反射快取，避免快速輪詢每次重查。
    private static Object atmService;
    private static Method atmGetTasks;
    private static boolean burstScheduled;
    private static Boolean lastVisible;
    private static boolean monitorStarted;

    private static final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            controllers -> {
                attachSessions(controllers);
                evaluateVisibility("sessions-changed");
            };

    /** 媒體會話輪詢兜底：回調可能漏發，1 秒評估一次。 */
    private static final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            try {
                if (mediaSessionManager != null) {
                    attachSessions(mediaSessionManager.getActiveSessions(null));
                }
            } catch (Throwable t) {
                Log.w(TAG, "media sessions poll failed", t);
            }
            foregroundPkg = detectForegroundPkg();
            // 參數橋 listener 在 LSPosed 遠程 prefs 下可能不觸發，
            // 輪詢比對設置簽名，變更就重新套用位置/尺寸。
            Settings cur = readSettings();
            String sig = cur.offsetXDp + "/" + cur.offsetYDp + "/"
                    + cur.pillPaddingDp + "/" + cur.wingDp + "/"
                    + cur.expandedMarginDp + "/" + cur.expandedCornerDp;
            if (lastSettingsSig == null) {
                lastSettingsSig = sig;
            } else if (!sig.equals(lastSettingsSig)) {
                lastSettingsSig = sig;
                applyHostSettings();
            }
            evaluateVisibility("poll");
            Handler h = mainHandler();
            if (h != null) h.postDelayed(this, 1000L);
        }
    };

    /**
     * 快速前台輪詢兜底：播放中每 120ms 查一次前台，讓滑出瞬間就跳出，
     * 不等應用完全退出。未播放時膠囊本來就隱藏，降回 1 秒省電。
     * 主路徑是 ProcessObserver/TaskStackListener 事件即時觸發，這裡只兜底。
     */
    private static final Runnable fastForegroundRunnable = new Runnable() {
        @Override
        public void run() {
            String before = foregroundPkg;
            foregroundPkg = detectForegroundPkg();
            if (before == null ? foregroundPkg != null : !before.equals(foregroundPkg)) {
                evaluateVisibility("fast-poll");
            }
            Handler h = mainHandler();
            if (h != null) h.postDelayed(this, playingPkg != null ? 120L : 1000L);
        }
    };

    /** 事件觸發的即時檢查：立刻查一次，轉場未穩再補查幾次跟手勢。 */
    private static void scheduleForegroundBurst(String reason) {
        Handler h = mainHandler();
        if (h == null) return;
        h.post(() -> {
            foregroundPkg = detectForegroundPkg();
            evaluateVisibility(reason);
        });
        if (burstScheduled) return;
        burstScheduled = true;
        long[] delays = {60L, 150L, 350L};
        for (long d : delays) {
            h.postDelayed(() -> {
                foregroundPkg = detectForegroundPkg();
                evaluateVisibility(reason + "-burst");
            }, d);
        }
        h.postDelayed(() -> burstScheduled = false, 400L);
    }

    /** 顯示時波形動畫：150ms 重繪一次，隱藏時空轉不重繪。 */
    private static final Runnable waveRunnable = new Runnable() {
        @Override
        public void run() {
            if (hostView != null && hostView.getVisibility() == View.VISIBLE
                    && isPlaying(playingController)) {
                hostView.advanceWave();
                hostView.invalidate();
            }
            Handler h = mainHandler();
            if (h != null) {
                boolean vis = hostView != null
                        && hostView.getVisibility() == View.VISIBLE;
                h.postDelayed(this, vis ? 50L : 500L);
            }
        }
    };

    // ── 膠囊避讓狀態欄圖標 ─────────────────────────────────────────────
    // 用戶要求（2026-12-25 照片實證）：膠囊不要覆蓋其他圖標一半；
    // 顯示不下就讓該圖標整個不顯示，而不是覆蓋一半。
    // 做法：膠囊顯示期間定期掃描狀態欄窗口，與膠囊矩形相交的圖標
    // 單位整組平滑滑移+淡出（保留佈局位置與間距，不觸發重排、不令後面
    // 圖標擠進膠囊下連環被藏）；膠囊隱藏/圖標不再相交時平滑滑回淡入。
    // 原生避讓感：300ms 減速動畫，不再瞬間消失/出現閃現（用戶 2026-12-25
    // 指出 alpha 瞬藏太生硬）。判定用原始邊界，滑移後不誤判恢復而橫跳。
    // 用 alpha 而非 setVisibility：FullSignal 等模塊 hook 了
    // View.setVisibility 強制 mobile_container_left 等 VISIBLE，
    // visibility 藏不住，alpha 不受該 hook 影響。
    /** 被避讓圖標單位的平滑避讓狀態（原 alpha/位移/原始邊界/目標）。 */
    private static final class AvoidState {
        float origAlpha;
        float origTx;
        float origScaleX;
        float origScaleY;
        Rect origBounds;
        boolean targetHidden;
        float targetTx;
    }
    private static final Map<View, AvoidState> avoidanceHidden = new WeakHashMap<>();
    private static final long AVOID_ANIM_MS = 300L;
    private static String lastAvoidanceLog = "";
    private static boolean hierarchyDumped;
    private static View cutoutSpace;
    private static int cutoutOrigWidth = -1;
    private static int cutoutTargetWidth = -1;
    private static String lastAvoidanceRootsLog = "";

    /** 避讓掃描：250ms 一次，圖標出現/消失/重排後自動跟上。 */
    private static final Runnable avoidanceRunnable = new Runnable() {
        @Override
        public void run() {
            updateIconAvoidance("scan");
            Handler h = mainHandler();
            // 顯示時 250ms 跟上圖標重排；隱藏時降到 1 秒，不空轉掃描。
            if (h != null) {
                h.postDelayed(this,
                        lastVisible != null && lastVisible ? 250L : 1000L);
            }
        }
    };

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
                cachedSettings = null;
                bridgePrefs.reload();
                logBridge(bridgePrefs);
                if (hostView != null) {
                    Handler h = mainHandler();
                    if (h != null) h.post(ModuleEntry::applyHostSettings);
                }
            };
            bridgePrefs.registerOnSharedPreferenceChangeListener(bridgeListener);
        } catch (Throwable t) {
            Log.w(TAG, "param bridge read failed", t);
        }

        if ("com.android.systemui".equals(pkg)) {
            installHostHook(lpparam.classLoader);
            installStatusBarTouchHook(lpparam.classLoader);
        } else if ("android".equals(pkg)) {
            installRecentsHooks(lpparam.classLoader);
        }
    }

    // ── Recents 手勢最早信號（system_server 側）────────────────────────
    // 類/方法名已在工具機 services.jar classes2.dex 核實（Android 12 MIUI）：
    // ActivityTaskManagerService.startRecentsActivity(Intent,long,IRecentsAnimationRunner)
    // RecentsAnimation.startRecentsActivity(IRecentsAnimationRunner,long[,...])
    // RecentsAnimation.onAnimationFinished(int,boolean toHome)
    // RecentsAnimationController.initialize/startAnimation/cancelAnimation
    // 只留一個最早觸發點：ATMS.startRecentsActivity 是 launcher 手勢一啟動、
    // 應用脫離全屏開始縮小那一刻呼叫的；其餘 start 備援點（RecentsAnimation /
    // Controller.initialize / startAnimation）全部移除，減少重入與廣播次數。
    // end/cancel 是不同生命週期事件（滑回全屏藏起），各留一個。
    // 所有回調只 post 到背景線程立刻返回，絕不在 WM 鎖內同步廣播（死鎖教訓）。
    private static void installRecentsHooks(ClassLoader classLoader) {
        try {
            recentsThread = new HandlerThread("MaterialIslandRecents");
            recentsThread.start();
            recentsHandler = new Handler(recentsThread.getLooper());
        } catch (Throwable t) {
            Log.w(TAG, "recents handler thread start failed", t);
            recentsHandler = null;
        }
        hookAll(classLoader, "com.android.server.wm.ActivityTaskManagerService",
                "startRecentsActivity", param -> enqueueRecentsEvent("start-atms"));
        hookAll(classLoader, "com.android.server.wm.RecentsAnimation",
                "onAnimationFinished", param -> {
                    boolean toHome = param.args != null && param.args.length >= 2
                            && Boolean.TRUE.equals(param.args[1]);
                    enqueueRecentsEvent(toHome ? "end-home" : "end-app");
                });
        hookAll(classLoader, "com.android.server.wm.RecentsAnimationController",
                "cancelAnimation", param -> enqueueRecentsEvent("cancel"));
        Log.i(TAG, "recents hooks installed in system_server async="
                + (recentsHandler != null));
    }

    private interface HookAction {
        void run(XC_MethodHook.MethodHookParam param);
    }

    private static void hookAll(ClassLoader classLoader, String className,
                                String methodName, HookAction action) {
        try {
            Class<?> clazz = Class.forName(className, false, classLoader);
            XposedBridge.hookAllMethods(clazz, methodName, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        action.run(param);
                    } catch (Throwable t) {
                        Log.w(TAG, "recents hook action failed " + methodName, t);
                    }
                }
            });
            Log.i(TAG, "recents hook ok " + className + "." + methodName);
        } catch (Throwable t) {
            Log.w(TAG, "recents hook failed " + className + "." + methodName, t);
        }
    }

    /**
     * Hook 回調入口（WM 鎖內）：只 post 到背景線程立刻返回，絕不同步廣播。
     * 背景線程不可用時直接丟棄事件，寧可膠囊遲跳也絕不死鎖 system_server。
     */
    private static void enqueueRecentsEvent(String event) {
        Handler h = recentsHandler;
        if (h == null) return;
        h.post(() -> dispatchRecentsEvent(event));
    }

    /** system_server → SystemUI：在背景線程、所有系統鎖外異步廣播。 */
    private static void dispatchRecentsEvent(String event) {
        try {
            long now = System.currentTimeMillis();
            if (event.equals(lastRecentsEvent) && now - lastRecentsEventAtMs < 300L) {
                return;
            }
            lastRecentsEvent = event;
            lastRecentsEventAtMs = now;
            Log.i(TAG, "recents event " + event);
            Class<?> atClass = Class.forName("android.app.ActivityThread");
            Object app = atClass.getMethod("currentApplication").invoke(null);
            if (!(app instanceof Context)) return;
            Intent intent = new Intent(ACTION_RECENTS_EVENT);
            intent.setPackage("com.android.systemui");
            intent.putExtra("event", event);
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            ((Context) app).sendBroadcast(intent);
        } catch (Throwable t) {
            Log.w(TAG, "recents event broadcast failed " + event, t);
        }
    }

    /** SystemUI 側接收：手勢開始立刻覆寫顯示，滑回全屏立刻藏起。 */
    private static void registerRecentsReceiver(Context context) {
        if (recentsReceiver != null) return;
        try {
            recentsReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    String event = intent.getStringExtra("event");
                    Log.i(TAG, "recents event received " + event
                            + " playing=" + playingPkg + " foreground=" + foregroundPkg);
                    if (event == null) return;
                    if (event.startsWith("start")) {
                        recentsGestureActive = true;
                        recentsGestureAtMs = System.currentTimeMillis();
                    } else if ("end-home".equals(event)) {
                        recentsGestureActive = false;
                        // 轉場尾段 topActivity 可能還指播放應用，沿用離開前台覆寫防閃爍。
                        if (playingPkg != null) {
                            fgActivitiesOffPkg = playingPkg;
                            fgActivitiesOffAtMs = System.currentTimeMillis();
                        }
                    } else {
                        // end-app / cancel：滑回全屏，立刻藏起。
                        recentsGestureActive = false;
                        fgActivitiesOffPkg = null;
                        if (playingPkg != null) foregroundPkg = playingPkg;
                    }
                    evaluateVisibility("recents-" + event);
                }
            };
            context.registerReceiver(recentsReceiver,
                    new IntentFilter(ACTION_RECENTS_EVENT), null, mainHandler());
            Log.i(TAG, "recents receiver registered in SystemUI");
        } catch (Throwable t) {
            Log.w(TAG, "recents receiver register failed", t);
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


    /** 狀態欄窗口蓋住膠囊上半部，觸摸只到下緣；直接在狀態欄
     *  dispatchTouchEvent 截膠囊區域的按下，原生且靈敏。 */
    private static void installStatusBarTouchHook(ClassLoader cl) {
        String[] candidates = {"android.view.View"};
        for (String name : candidates) {
            try {
                Class<?> clazz = "android.view.View".equals(name)
                        ? View.class : Class.forName(name, false, cl);
                XposedBridge.hookAllMethods(clazz, "dispatchTouchEvent",
                        new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            if (expanded || hostView == null || hostParams == null) return;
                            if (hostView.getVisibility() != View.VISIBLE) return;
                            if (lastVisible != null && !lastVisible) return;
                            MotionEvent e = (MotionEvent) param.args[0];
                            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return;
                            float x = e.getRawX(), y = e.getRawY();
                            Settings s2 = readSettings();
                            Geometry g2 = computeGeometry(hostContext);
                            int cw = dp(s2.widthDp(g2));
                            int ch = dp(s2.heightDp(g2));
                            int cx = hostParams.x + (hostParams.width - cw) / 2;
                            if (x >= cx && x <= cx + cw
                                    && y >= hostParams.y
                                    && y <= hostParams.y + ch) {
                                Log.i(TAG, "capsule touch via statusbar x=" + x + " y=" + y);
                                setExpanded(true, "tap-statusbar");
                                param.setResult(true);
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "statusbar touch hook failed", t);
                        }
                    }
                });
                Log.i(TAG, "statusbar touch hook ok " + name);
                return;
            } catch (Throwable t) {
                Log.w(TAG, "statusbar touch hook candidate failed " + name);
            }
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
        Geometry g = computeGeometry(context);
        hostView = new HostView(context);
        // 最外層 + 可觸摸（無 FLAG_NOT_TOUCHABLE）才能點開大卡片；
        // NOT_TOUCH_MODAL + WATCH_OUTSIDE_TOUCH：窗口外觸摸穿透給下層，
        // 同時收到 ACTION_OUTSIDE 令展開後點卡片外收起。
        // 真因（2026-12-25 dumpsys 實證）：TYPE_APPLICATION_OVERLAY(2038)
        // baseLayer=121000（layer 12），低於 StatusBar 171000（17）/
        // NotificationShade 191000（19）/ GestureStub 281000（28）。
        // 膠囊在狀態欄窗口下面，看得見（狀態欄透明）但點不到，
        // 觸摸只收到 ACTION_OUTSIDE。
        // 窗口類型逐級回退（layer 由高到低，見 addHostViewWithFallback）：
        // SECURE_SYSTEM_OVERLAY 2015（26）> SYSTEM_DIALOG 2008（23）>
        // STATUS_BAR_PANEL 2014（19，與 shade 同層、後加入在上）>
        // SYSTEM_OVERLAY 2006（13）> APPLICATION_OVERLAY 2038（12）。
        // 注意最後兩級仍在狀態欄下面，只是「看得見點不到」的兜底，
        // 不是可點開的回退；成功類型會快取，置頂重加不再重試失敗級。
        // SystemUI 持 INTERNAL_SYSTEM_WINDOW，系統窗口類型可加。
        hostParams = new WindowManager.LayoutParams(
                dp(s.widthDp(g)), dp(s.heightDp(g)),
                2015 /* TYPE_SECURE_SYSTEM_OVERLAY */,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        hostParams.gravity = Gravity.TOP | Gravity.LEFT;
        hostParams.x = dp(g.holeCenterXDp + s.offsetXDp - s.widthDp(g) / 2f);
        hostParams.y = dp(g.holeCenterYDp - s.heightDp(g) / 2f + s.offsetYDp);
        hostParams.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        hostParams.setTitle("MaterialIslandHost");
        makeTrustedOverlay(hostParams);
        hostView.setClickable(true);
        // 第 3 步起由播放狀態決定顯隱，初始隱藏，等第一次評估。
        hostView.setVisibility(View.GONE);
        addHostViewWithFallback();
        startMediaMonitor(context);
        Log.i(TAG, "host window added in SystemUI: w=" + s.widthDp(g) + "dp h=" + s.heightDp(g)
                + "dp x=" + hostParams.x + "px y=" + hostParams.y + "px holeD=" + g.holeDiameterDp
                + "dp holeCx=" + g.holeCenterXDp + "dp holeCy=" + g.holeCenterYDp
                + "dp paused=" + s.paused);
    }

    /** 私有旗標 PRIVATE_FLAG_TRUSTED_OVERLAY(0x20000000)：反射設置，失敗只打日誌。 */
    private static void makeTrustedOverlay(WindowManager.LayoutParams p) {
        try {
            java.lang.reflect.Field f =
                    WindowManager.LayoutParams.class.getField("privateFlags");
            f.setInt(p, f.getInt(p) | 0x20000000);
            Log.i(TAG, "host window trusted overlay flag set, type=" + p.type);
        } catch (Throwable t) {
            Log.w(TAG, "trusted overlay flag failed", t);
        }
    }

    /**
     * 逐級嘗試窗口類型（layer 由高到低）。成功類型快取在 hostWindowType，
     * 之後置頂重加只用快取類型；快取失效才重新逐級試。
     * 2006/2038 在狀態欄（layer 17）下面，只是看得見的最後兜底。
     */
    private static void addHostViewWithFallback() {
        if (hostWindowType != 0 && tryAddHostView(hostWindowType)) return;
        int failedCached = hostWindowType;
        hostWindowType = 0;
        int[] types = {2008 /* SYSTEM_DIALOG, layer 23, touchable */,
                2015 /* SECURE_SYSTEM_OVERLAY, layer 26, system forces NOT_TOUCHABLE */,
                2014 /* STATUS_BAR_PANEL, layer 19 */,
                2006 /* SYSTEM_OVERLAY, layer 13 */,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY /* 2038, layer 12 */};
        for (int type : types) {
            if (type == failedCached) continue;
            if (tryAddHostView(type)) {
                hostWindowType = type;
                if (type == 2006
                        || type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) {
                    Log.w(TAG, "host window type=" + type
                            + " is below status bar: visible but NOT tappable");
                }
                return;
            }
        }
        Log.w(TAG, "host window add failed for all types, capsule not attached");
    }

    private static boolean tryAddHostView(int type) {
        try {
            hostParams.type = type;
            hostWm.addView(hostView, hostParams);
            Log.i(TAG, "host window added type=" + type);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "host window add type=" + type + " failed", t);
            try {
                if (hostView.getParent() != null) {
                    hostWm.removeViewImmediate(hostView);
                }
            } catch (Throwable ignored) {
            }
            return false;
        }
    }

    /**
     * 同層級窗口按加入順序疊放，後加入的在上面。膠囊每次由隱藏變顯示時
     * 重新加入一次，保證它在所有同層覆蓋窗口的最外層，不被後來者蓋住。
     */
    private static void bringHostToFront() {
        try {
            if (hostView == null || hostWm == null || hostParams == null) return;
            if (hostView.getParent() != null) hostWm.removeViewImmediate(hostView);
            addHostViewWithFallback();
            Log.i(TAG, "host window brought to front (topmost overlay) type="
                    + hostParams.type);
        } catch (Throwable t) {
            Log.w(TAG, "bring host to front failed", t);
            try {
                if (hostView != null && hostView.getParent() == null) {
                    addHostViewWithFallback();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * 膠囊避讓：與膠囊矩形相交的狀態欄圖標整組不顯示（alpha=0，
     * 佈局間距不變），不相交/膠囊隱藏時恢復。展開大卡片同理。
     */
    private static void updateIconAvoidance(String reason) {
        try {
            // 原生避讓：加寬挖孔佔位，狀態欄自己重新排版讓位，
            // 不再藏圖標（藏圖標會被刷新沖掉、一閃一閃、間距亂）。
            restoreAvoidanceHidden("native-spacer");
            boolean show = hostView != null
                    && hostView.getVisibility() == View.VISIBLE
                    && (lastVisible == null || lastVisible);
            if (cutoutSpace == null || !cutoutSpace.isAttachedToWindow()) {
                cutoutSpace = null;
                for (View root : findStatusBarRoots()) {
                    cutoutSpace = findByName(root, "cutout_space_view");
                    if (cutoutSpace != null) break;
                }
                if (cutoutSpace != null && cutoutOrigWidth < 0) {
                    cutoutOrigWidth = cutoutSpace.getLayoutParams() != null
                            ? cutoutSpace.getLayoutParams().width : cutoutSpace.getWidth();
                    if (cutoutOrigWidth <= 0) cutoutOrigWidth = cutoutSpace.getWidth();
                    Log.i(TAG, "native spacer found origWidth=" + cutoutOrigWidth);
                }
            }
            if (cutoutSpace != null && cutoutOrigWidth > 0 && hostParams != null) {
                int target = show ? Math.max(cutoutOrigWidth, Math.min(hostParams.width, dp(readSettings().widthDp(computeGeometry(hostContext)))))
                        : cutoutOrigWidth;
                if (target != cutoutTargetWidth) {
                    cutoutTargetWidth = target;
                    animateCutoutWidth(target);
                    Log.i(TAG, "native spacer width -> " + target + " show=" + show
                            + " reason=" + reason);
                }
            }
            return;
        } catch (Throwable t) {
            Log.w(TAG, "native spacer failed", t);
            return;
        }
    }

    private static View findByName(View v, String name) {
        if (v == null) return null;
        if (name.equals(viewName(v))) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findByName(g.getChildAt(i), name);
                if (r != null) return r;
            }
        }
        return null;
    }


    private static View statusContents;
    /** 卡片展開時狀態圖標消失不重疊，收起恢復。 */
    private static void setStatusContentsHidden(boolean hide) {
        try {
            if (statusContents == null || !statusContents.isAttachedToWindow()) {
                statusContents = null;
                for (View root : findStatusBarRoots()) {
                    statusContents = findByName(root, "status_bar_contents");
                    if (statusContents != null) break;
                }
            }
            if (statusContents != null) {
                statusContents.animate().alpha(hide ? 0f : 1f)
                        .setDuration(220L).start();
                Log.i(TAG, "status contents alpha -> " + (hide ? 0 : 1));
            }
        } catch (Throwable t) {
            Log.w(TAG, "status contents hide failed", t);
        }
    }

    private static void animateCutoutWidth(int target) {
        View v = cutoutSpace;
        if (v == null || v.getLayoutParams() == null) return;
        int from = v.getLayoutParams().width > 0
                ? v.getLayoutParams().width : v.getWidth();
        android.animation.ValueAnimator a =
                android.animation.ValueAnimator.ofInt(from, target);
        a.setDuration(300L);
        a.setInterpolator(new DecelerateInterpolator(1.6f));
        a.addUpdateListener(anim -> {
            if (v.getLayoutParams() == null) return;
            v.getLayoutParams().width = (Integer) anim.getAnimatedValue();
            v.requestLayout();
        });
        a.start();
    }

    private static void updateIconAvoidanceLegacy(String reason) {
        try {
            if (hostView == null || hostParams == null) return;
            if (hostView.getVisibility() != View.VISIBLE
                    || (lastVisible != null && !lastVisible)) {
                // 淡出動畫（220ms）期間先不滑回圖標，避免圖標滑回
                // 半透明膠囊下面重疊；掃描會在淡出後恢復。
                if (lastVisible != null && !lastVisible
                        && hostView.getVisibility() == View.VISIBLE
                        && System.currentTimeMillis() - hideStartedAtMs < 260L) {
                    return;
                }
                restoreAvoidanceHidden(reason);
                return;
            }
            Rect capsule = new Rect(hostParams.x, hostParams.y,
                    hostParams.x + hostParams.width,
                    hostParams.y + hostParams.height);
            if (hostView.getWidth() > 0 && hostView.getHeight() > 0) {
                int[] loc = new int[2];
                hostView.getLocationOnScreen(loc);
                capsule.set(loc[0], loc[1],
                        loc[0] + hostView.getWidth(),
                        loc[1] + hostView.getHeight());
            }
            Set<View> desired = new LinkedHashSet<>();
            scanBoundsCache = new IdentityHashMap<>();
            StringBuilder names = new StringBuilder();
            try {
            for (View root : findStatusBarRoots()) {
                collectAvoidanceUnits(root, root, capsule, desired, false, 0);
            }
            // 已滑移避讓中的單位：用原始邊界判定是否仍被壓，
            // 避免滑開後掃描誤以為不相交而滑回、來回閃現橫跳。
            for (Map.Entry<View, AvoidState> e
                    : new ArrayList<>(avoidanceHidden.entrySet())) {
                View unit = e.getKey();
                AvoidState st = e.getValue();
                if (unit == null || st == null) continue;
                if (!unit.isAttachedToWindow()) {
                    // 圖標已被 SystemUI 移除：清狀態，不留殭屍條目。
                    avoidanceHidden.remove(unit);
                    continue;
                }
                // 刷新原始邊界：佈局可能已移動（其他圖標出現/消失重排），
                // 用當前邊界減去避讓位移得到未避讓位置，防 stale 邊界
                // 令圖標永久被藏或誤恢復。screenBounds 含 translation，
                // 不含 scale，所以只校正 X 位移差。
                if (unit.getWidth() > 0 && unit.getHeight() > 0) {
                    Rect cur = screenBounds(unit);
                    cur.offset(Math.round(st.origTx - unit.getTranslationX()), 0);
                    st.origBounds = cur;
                }
                // 恢復動畫中途又被壓也要重新避讓，否則圖標滑回膠囊下
                // 直到恢復完成、狀態清除才會再藏，期間重疊閃現。
                if (st.origBounds != null
                        && Rect.intersects(st.origBounds, capsule)) {
                    desired.add(unit);
                }
            }
            // 不再相交的：平滑滑回 + 淡入（只在狀態翻轉時啟動動畫）
            for (View unit : new ArrayList<>(avoidanceHidden.keySet())) {
                AvoidState st = avoidanceHidden.get(unit);
                if (unit == null || st == null) continue;
                if (!desired.contains(unit) && st.targetHidden) {
                    st.targetHidden = false;
                    animateAvoidance(unit, st, false, capsule);
                }
            }
            // 整組平滑避讓相交的（只在狀態翻轉時啟動動畫，輪詢不重啟）
            // 大單位（祖先容器）先處理，後代單位會被嵌套守衛跳過，
            // 保證整組避讓而不是只藏子圖標。
            List<View> desiredSorted = new ArrayList<>(desired);
            desiredSorted.sort((a, b) -> Integer.compare(
                    b.getWidth() * b.getHeight(), a.getWidth() * a.getHeight()));
            for (View unit : desiredSorted) {
                AvoidState st = avoidanceHidden.get(unit);
                if (st == null && relatedToExistingAvoidance(unit)) {
                    // 與已避讓單位是祖先/後代關係：跳過，防嵌套狀態
                    // 捕捉到動畫中途的 alpha/位移，恢復時卡在半透明。
                    continue;
                }
                if (st == null) {
                    st = new AvoidState();
                    st.origAlpha = unit.getAlpha();
                    st.origTx = unit.getTranslationX();
                    st.origScaleX = unit.getScaleX();
                    st.origScaleY = unit.getScaleY();
                    st.origBounds = screenBounds(unit);
                    avoidanceHidden.put(unit, st);
                }
                if (!st.targetHidden) {
                    st.targetHidden = true;
                    animateAvoidance(unit, st, true, capsule);
                }
                if (names.length() > 0) names.append(',');
                names.append(viewName(unit));
            }
            // SystemUI 會在圖標刷新（網速每秒更新等）時重置 alpha/位移，
            // 令避讓不到一秒就被沖掉；每輪掃描把仍應隱藏的單位釘回目標值。
            for (Map.Entry<View, AvoidState> e
                    : new ArrayList<>(avoidanceHidden.entrySet())) {
                View unit = e.getKey();
                AvoidState st = e.getValue();
                if (unit == null || st == null || !st.targetHidden) continue;
                if (unit.getAlpha() > 0.05f
                        || Math.abs(unit.getTranslationX() - st.targetTx) > dp(2f)) {
                    unit.animate().cancel();
                    unit.setAlpha(0f);
                    unit.setTranslationX(st.targetTx);
                    unit.setScaleX(st.origScaleX * 0.82f);
                    unit.setScaleY(st.origScaleY * 0.82f);
                }
            }
            } finally {
                scanBoundsCache = null;
            }
            if (!hierarchyDumped) {
                hierarchyDumped = true;
                for (View root : findStatusBarRoots()) dumpHierarchy(root, 0);
            }
            String logLine = "icon avoidance hidden=[" + names + "] capsule="
                    + capsule.left + "," + capsule.top + "-"
                    + capsule.right + "," + capsule.bottom
                    + " expanded=" + expanded + " reason=" + reason;
            if (!logLine.equals(lastAvoidanceLog)) {
                lastAvoidanceLog = logLine;
                Log.i(TAG, logLine);
            }
        } catch (Throwable t) {
            Log.w(TAG, "icon avoidance failed", t);
        }
    }

    /**
     * 與已避讓單位有祖先/後代關係的新單位不建狀態（防嵌套卡住）。
     */
    private static boolean relatedToExistingAvoidance(View unit) {
        for (View existing : avoidanceHidden.keySet()) {
            if (existing == null || existing == unit) continue;
            if (isAncestorOf(unit, existing) || isAncestorOf(existing, unit)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAncestorOf(View ancestor, View view) {
        Object parent = view.getParent();
        while (parent instanceof View) {
            if (parent == ancestor) return true;
            parent = ((View) parent).getParent();
        }
        return false;
    }

    /**
     * 平滑避讓動畫：隱藏時向遠離膠囊中心方向滑移 + 縮小 + 淡出，
     * 恢復時滑回原位 + 淡入。300ms 減速，接近原生讓位感，不閃現。
     */
    private static void animateAvoidance(View unit, AvoidState st,
                                         boolean hide, Rect capsule) {
        try {
            unit.animate().cancel();
            if (hide) {
                Rect b = st.origBounds != null ? st.origBounds : screenBounds(unit);
                float unitCx = (b.left + b.right) / 2f;
                float capsuleCx = (capsule.left + capsule.right) / 2f;
                int overlap = Math.min(b.right, capsule.right)
                        - Math.max(b.left, capsule.left);
                float shift = Math.min(dp(48f), Math.max(dp(10f), overlap + dp(6f)));
                float targetTx = st.origTx + (unitCx < capsuleCx ? -shift : shift);
                st.targetTx = targetTx;
                unit.animate()
                        .alpha(0f)
                        .translationX(targetTx)
                        .scaleX(st.origScaleX * 0.82f)
                        .scaleY(st.origScaleY * 0.82f)
                        .setDuration(AVOID_ANIM_MS)
                        .setInterpolator(new DecelerateInterpolator(1.6f))
                        .start();
            } else {
                unit.animate()
                        .alpha(st.origAlpha)
                        .translationX(st.origTx)
                        .scaleX(st.origScaleX)
                        .scaleY(st.origScaleY)
                        .setDuration(AVOID_ANIM_MS)
                        .setInterpolator(new DecelerateInterpolator(1.6f))
                        .withEndAction(() -> {
                            // 動畫完成且仍是恢復目標才清狀態；
                            // 中途又被壓（targetHidden 翻回）則保留。
                            AvoidState cur = avoidanceHidden.get(unit);
                            if (cur == st && !st.targetHidden) {
                                avoidanceHidden.remove(unit);
                            }
                        })
                        .start();
            }
        } catch (Throwable t) {
            Log.w(TAG, "icon avoidance animate failed", t);
            // 動畫失敗兜底：直接落到目標值，絕不留半透明卡住。
            try {
                unit.setAlpha(hide ? 0f : st.origAlpha);
                if (!hide) {
                    unit.setTranslationX(st.origTx);
                    unit.setScaleX(st.origScaleX);
                    unit.setScaleY(st.origScaleY);
                }
            } catch (Throwable ignored) {
            }
        }
    }


    private static void dumpHierarchy(View v, int depth) {
        if (v == null || depth > 7) return;
        Rect b = screenBounds(v);
        StringBuilder ind = new StringBuilder();
        for (int i = 0; i < depth; i++) ind.append("  ");
        Log.i(TAG, "hierarchy " + ind + viewName(v) + " "
                + v.getClass().getSimpleName() + " bounds=" + b.left + "," + b.top
                + "-" + b.right + "," + b.bottom + " vis=" + v.getVisibility());
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dumpHierarchy(g.getChildAt(i), depth + 1);
        }
    }

    private static void restoreAvoidanceHidden(String reason) {
        if (avoidanceHidden.isEmpty()) return;
        boolean any = false;
        for (Map.Entry<View, AvoidState> e
                : new ArrayList<>(avoidanceHidden.entrySet())) {
            try {
                View unit = e.getKey();
                AvoidState st = e.getValue();
                if (unit == null || st == null) continue;
                if (st.targetHidden) {
                    st.targetHidden = false;
                    animateAvoidance(unit, st, false, new Rect());
                    any = true;
                }
            } catch (Throwable ignored) {
            }
        }
        lastAvoidanceLog = "";
        if (any) {
            Log.i(TAG, "icon avoidance smooth-restore all reason=" + reason);
        }
    }

    /** 狀態欄窗口根 view：WindowManagerGlobal 按窗口名找，兜底矮窗口。 */
    private static List<View> findStatusBarRoots() {
        long nowMs = System.currentTimeMillis();
        if (cachedStatusRoots != null && !cachedStatusRoots.isEmpty()
                && nowMs - cachedStatusRootsAtMs < 5000L) {
            boolean allAttached = true;
            for (View r : cachedStatusRoots) {
                if (!r.isAttachedToWindow()) { allAttached = false; break; }
            }
            if (allAttached) return cachedStatusRoots;
        }
        List<View> out = new ArrayList<>();
        try {
            Class<?> wmgClass = Class.forName("android.view.WindowManagerGlobal");
            Object wmg = wmgClass.getMethod("getInstance").invoke(null);
            try {
                String[] names = (String[]) wmgClass
                        .getMethod("getViewRootNames").invoke(wmg);
                Method getRootView = wmgClass.getMethod("getRootView", String.class);
                if (names != null) {
                    for (String name : names) {
                        if (name == null) continue;
                        String ln = name.toLowerCase();
                        if (ln.contains("statusbar") || ln.contains("status_bar")) {
                            try {
                                Object root = getRootView.invoke(wmg, name);
                                if (root instanceof View && root != hostView) {
                                    out.add((View) root);
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            if (out.isEmpty()) {
                Object roots = wmgClass.getMethod("getRootViews").invoke(wmg);
                if (roots instanceof List) {
                    for (Object o : (List<?>) roots) {
                        if (!(o instanceof View) || o == hostView) continue;
                        View root = (View) o;
                        // 狀態欄窗口矮而寬；全屏 shade/鎖屏不掃，避免誤藏。
                        if (root.getHeight() > 0 && root.getHeight() <= dp(90f)
                                && root.getWidth() >= dp(200f)) {
                            out.add(root);
                        }
                    }
                }
            }
            StringBuilder sb = new StringBuilder();
            for (View r : out) {
                if (sb.length() > 0) sb.append(',');
                sb.append(viewName(r)).append(' ')
                        .append(r.getWidth()).append('x').append(r.getHeight());
            }
            String rootsLog = "icon avoidance status roots=[" + sb + "]";
            if (!rootsLog.equals(lastAvoidanceRootsLog)) {
                lastAvoidanceRootsLog = rootsLog;
                Log.i(TAG, rootsLog);
            }
        } catch (Throwable t) {
            Log.w(TAG, "icon avoidance find roots failed", t);
        }
        cachedStatusRoots = out;
        cachedStatusRootsAtMs = System.currentTimeMillis();
        return out;
    }

    /**
     * 遍歷狀態欄，收集與膠囊相交的圖標單位。
     * 葉子相交 -> 向上爬到圖標單位（網速容器/電池容器等），
     * 但不爬進含膠囊外可見葉子的容器（避免連帶藏掉沒被壓的圖標）。
     */
    private static void collectAvoidanceUnits(View view, View root, Rect capsule,
                                              Set<View> desired,
                                              boolean insideHidden, int depth) {
        if (view == null || view == hostView || depth > 24) return;
        if (view.getVisibility() == View.GONE) return;
        boolean hiddenUnit = avoidanceHidden.containsKey(view);
        if (view.getVisibility() == View.INVISIBLE && !hiddenUnit && !insideHidden) {
            return;
        }
        if (view.getWidth() == 0 || view.getHeight() == 0) return;
        Rect bounds = screenBounds(view);
        // 縱向完全不在膠囊帶內的小容器剪枝（全屏容器不剪，繼續找）
        if ((bounds.bottom < capsule.top - dp(4f)
                || bounds.top > capsule.bottom + dp(4f))
                && view.getHeight() <= dp(120f)) {
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectAvoidanceUnits(group.getChildAt(i), root, capsule,
                        desired, insideHidden || hiddenUnit, depth + 1);
            }
            return;
        }
        // 已避讓單位（或其子葉子）由 origBounds 判定維持，不在這裡
        // 重複收集，防嵌套狀態捕捉動畫中途 alpha/位移。
        if (insideHidden || hiddenUnit) return;
        // 葉子候選：尺寸像圖標、與膠囊相交（哪怕只壓到一點）
        if (view.getAlpha() <= 0.05f) return;
        if (view.getWidth() < dp(6f) || view.getWidth() > dp(140f)) return;
        if (view.getHeight() < dp(6f) || view.getHeight() > dp(54f)) return;
        String name = viewName(view).toLowerCase();
        if (name.contains("background") || name.contains("divider")
                || name.contains("spacer") || name.contains("placeholder")) {
            return;
        }
        int overlapX = Math.min(bounds.right, capsule.right)
                - Math.max(bounds.left, capsule.left);
        int overlapY = Math.min(bounds.bottom, capsule.bottom)
                - Math.max(bounds.top, capsule.top);
        if (overlapX <= dp(1f) || overlapY < dp(4f)) return;
        desired.add(climbToIconUnit(view, root, capsule));
    }

    /** 葉子向上爬成整組圖標單位（整組藏，不藏一半）。 */
    private static View climbToIconUnit(View leaf, View root, Rect capsule) {
        View unit = leaf;
        Object parent = unit.getParent();
        while (parent instanceof ViewGroup && parent != root) {
            View p = (View) parent;
            if (p.getWidth() > dp(76f) || p.getHeight() > dp(54f)) break;
            if (p.getWidth() == 0 || p.getHeight() == 0) break;
            String name = viewName(p).toLowerCase();
            if (name.contains("background") || name.contains("status_bar")
                    || name.contains("system_icons")
                    || name.contains("notification_icon_area")) {
                break;
            }
            // 容器裡有膠囊外完全可見的葉子 -> 爬上去會連帶藏掉它，停。
            if (containsLeafOutsideCapsule(p, capsule)) break;
            unit = p;
            parent = unit.getParent();
        }
        return unit;
    }

    private static boolean containsLeafOutsideCapsule(View view, Rect capsule) {
        if (view.getVisibility() == View.GONE) return false;
        if (!(view instanceof ViewGroup)) {
            if (view.getWidth() < dp(6f) || view.getHeight() < dp(6f)) return false;
            if (view.getAlpha() <= 0.05f
                    && !avoidanceHidden.containsKey(view)) return false;
            Rect b = screenBounds(view);
            int overlapX = Math.min(b.right, capsule.right)
                    - Math.max(b.left, capsule.left);
            int overlapY = Math.min(b.bottom, capsule.bottom)
                    - Math.max(b.top, capsule.top);
            return overlapX <= dp(1f) || overlapY < dp(4f);
        }
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (containsLeafOutsideCapsule(group.getChildAt(i), capsule)) {
                return true;
            }
        }
        return false;
    }

    private static Rect screenBounds(View view) {
        Map<View, Rect> cache = scanBoundsCache;
        if (cache != null) {
            Rect hit = cache.get(view);
            if (hit != null) return new Rect(hit);
        }
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        Rect r = new Rect(loc[0], loc[1],
                loc[0] + view.getWidth(), loc[1] + view.getHeight());
        if (cache != null) cache.put(view, new Rect(r));
        return r;
    }

    private static String viewName(View view) {
        try {
            int id = view.getId();
            if (id != View.NO_ID) {
                return view.getResources().getResourceEntryName(id);
            }
        } catch (Throwable ignored) {
        }
        Object tag = view.getTag();
        return view.getClass().getSimpleName()
                + (tag != null ? ":" + tag : "");
    }

    /** 點膠囊展開大卡片 / 點大卡片（控制鍵以外）收起。 */
    private static boolean collapsing;
    private static boolean forceCollapse;
    private static float morphT = 1f;
    private static void setExpanded(boolean value, String reason) {
        if (expanded == value) return;
        if (!value && expanded && !collapsing && !forceCollapse && hostView != null
                && hostParams != null && hostContext != null) {
            // 卡片縮小回膠囊再切換，不從左邊滑回來。
            collapsing = true;
            setStatusContentsHidden(false);
            try {
                Settings s2 = readSettings();
                Geometry g2 = computeGeometry(hostContext);
                float sx = (float) dp(s2.widthDp(g2)) / hostParams.width;
                float sy = (float) dp(s2.heightDp(g2)) / hostParams.height;
                hostView.setPivotX(hostParams.width / 2f);
                hostView.setPivotY(0f);
                Log.i(TAG, "card scale collapse to " + sx + "," + sy);
                android.animation.ValueAnimator va =
                        android.animation.ValueAnimator.ofFloat(0f, 1f);
                va.setDuration(300L);
                va.setInterpolator(new DecelerateInterpolator(1.8f));
                va.addUpdateListener(anim -> {
                    float t = (Float) anim.getAnimatedValue();
                    morphT = 1f - t;
                    hostView.invalidate();
                });
                va.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator a) {
                        collapsing = false;
                        morphT = 0f;
                        hostView.invalidate();
                        hostView.setScaleX(1f);
                        hostView.setScaleY(1f);
                        forceCollapse = true;
                        setExpanded(false, reason);
                        forceCollapse = false;
                    }
                });
                va.start();
                return;
            } catch (Throwable t) {
                collapsing = false;
                Log.w(TAG, "card collapse scale failed", t);
            }
        }
        expanded = value;
        if (expanded) expandedAtMs = System.currentTimeMillis();
        Log.i(TAG, "capsule expanded=" + expanded + " reason=" + reason);
        Handler h = mainHandler();
        if (h != null) {
            h.removeCallbacks(autoCollapseRunnable);
            if (expanded) {
                int secs = readSettings().autoCollapseSeconds;
                if (secs > 0) h.postDelayed(autoCollapseRunnable, secs * 1000L);
            }
        }
        applyHostSettings();
        if (hostView != null) {
            hostView.invalidate();
            if (expanded) {
                // 從膠囊正上方展開：窗口直接是卡片尺寸，視圖以頂部中心
                // 為支點從膠囊比例縮放長大，不改窗口矩形、不卡幀。
                try {
                    Settings s2 = readSettings();
                    Geometry g2 = computeGeometry(hostContext);
                    float sx = (float) dp(s2.widthDp(g2)) / hostParams.width;
                    float sy = (float) dp(s2.heightDp(g2)) / hostParams.height;
                    hostView.setPivotX(hostParams.width / 2f);
                    hostView.setPivotY(0f);
                    hostView.setScaleX(1f);
                    hostView.setScaleY(1f);
                    morphT = 0f;
                    hostView.setAlpha(1f);
                    hostView.setTranslationY(0f);
                    Log.i(TAG, "card scale expand from " + sx + "," + sy);
                    android.animation.ValueAnimator va =
                            android.animation.ValueAnimator.ofFloat(0f, 1f);
                    va.setDuration(340L);
                    va.setInterpolator(new DecelerateInterpolator(1.8f));
                    va.addUpdateListener(anim -> {
                        float t = (Float) anim.getAnimatedValue();
                        morphT = t;
                        hostView.invalidate();
                    });
                    va.start();
                } catch (Throwable t) {
                    Log.w(TAG, "card scale failed", t);
                }
            } else {
                hostView.animate().cancel();
                hostView.setTranslationY(0f);
                hostView.setAlpha(1f);
            }
        }
        setStatusContentsHidden(expanded);
    }

    /** 控制鍵操作後重置自動收起計時。 */
    private static void resetAutoCollapse() {
        if (!expanded) return;
        Handler h = mainHandler();
        if (h == null) return;
        h.removeCallbacks(autoCollapseRunnable);
        int secs = readSettings().autoCollapseSeconds;
        if (secs > 0) h.postDelayed(autoCollapseRunnable, secs * 1000L);
    }

    private static void applyHostSettings() {
        try {
            if (hostView == null || hostWm == null || hostParams == null) return;
            Settings s = readSettings();
            Geometry g = computeGeometry(hostContext);
            if (true) { // 窗口恆為卡片尺寸
                float screenWDp = hostContext.getResources().getDisplayMetrics().widthPixels
                        / hostContext.getResources().getDisplayMetrics().density;
                // 原版：cardW = 屏寬 - 2*expandedMarginDp（用戶設置 10dp），
                // 不是寫死的 min(屏寬-24, 360)。
                float wDp = Math.max(200f,
                        screenWDp - 2f * Math.max(0f, s.expandedMarginDp));
                float hDp = 184f;
                hostParams.width = dp(wDp);
                hostParams.height = dp(hDp);
                hostParams.x = dp((screenWDp - wDp) / 2f);
                hostParams.y = dp(g.holeCenterYDp - s.heightDp(g) / 2f + s.offsetYDp);
            } else {
                hostParams.width = dp(s.widthDp(g));
                hostParams.height = dp(s.heightDp(g));
                hostParams.x = dp(g.holeCenterXDp + s.offsetXDp - s.widthDp(g) / 2f);
                hostParams.y = dp(g.holeCenterYDp - s.heightDp(g) / 2f + s.offsetYDp);
            }
            // 膠囊狀態窗口不可觸摸，觸摸穿透給下層應用/通知欄，
            // 膠囊點擊由狀態欄觸摸判斷；展開後才可觸摸。
            if (expanded) {
                hostParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            } else {
                hostParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            }
            try {
                if (hostView.getParent() == null) {
                    addHostViewWithFallback();
                } else {
                    hostWm.updateViewLayout(hostView, hostParams);
                }
            } catch (Throwable t) {
                // 佈局更新失敗不跳過後面的顯隱評估與重繪。
                Log.w(TAG, "host window layout update failed", t);
            }
            // 尺寸/位置變了（展開/收起/設置）：佈局落定後重新避讓。
            Handler h = mainHandler();
            if (h != null) {
                h.postDelayed(() -> updateIconAvoidance("layout-changed"), 60L);
            }
            evaluateVisibility("settings-changed");
            hostView.invalidate();
            float density = hostContext.getResources().getDisplayMetrics().density;
            Log.i(TAG, "host window updated: w=" + (hostParams.width / density)
                    + "dp h=" + (hostParams.height / density)
                    + "dp x=" + hostParams.x + "px y=" + hostParams.y
                    + "px expanded=" + expanded + " paused=" + s.paused);
        } catch (Throwable t) {
            Log.w(TAG, "host window update failed", t);
        }
    }


    // ── 第 3 步：播放狀態 + 前台隱藏 ───────────────────────────────────

    private static void startMediaMonitor(Context context) {
        if (monitorStarted) return;
        monitorStarted = true;
        try {
            mediaSessionManager =
                    (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (mediaSessionManager == null) {
                Log.w(TAG, "media monitor: no MediaSessionManager");
            } else {
                // SystemUI 持 MEDIA_CONTENT_CONTROL，listener 可傳 null，
                // 不依賴通知監聽綁定（舊路徑失效點）。
                mediaSessionManager.addOnActiveSessionsChangedListener(
                        sessionsListener, null, mainHandler());
                attachSessions(mediaSessionManager.getActiveSessions(null));
                Log.i(TAG, "media monitor started in SystemUI");
            }
        } catch (Throwable t) {
            Log.w(TAG, "media monitor start failed", t);
        }
        registerForegroundListeners();
        registerRecentsReceiver(context);
        foregroundPkg = detectForegroundPkg();
        evaluateVisibility("monitor-start");
        Handler h = mainHandler();
        if (h != null) {
            h.postDelayed(pollRunnable, 1000L);
            h.postDelayed(fastForegroundRunnable, 120L);
            h.postDelayed(waveRunnable, 150L);
            h.postDelayed(avoidanceRunnable, 250L);
        } else {
            Log.w(TAG, "media monitor: main looper not ready, polling not started");
        }
    }


    /**
     * 即時前台事件：替代無障礙 TYPE_WINDOW_STATE_CHANGED 的跟手響應。
     * ProcessObserver.onForegroundActivitiesChanged 在 Activity 前後台切換當下觸發
     * （手勢滑出、桌面接管前台時），TaskStackListener 在任務棧變化時觸發。
     * 兩者以 Proxy 實作隱藏 AIDL 接口供反射註冊，asBinder() 返回真 CallbackBinder，
     * 系統側回調經 Binder.onTransact 分發（AIDL oneway 接口，事務碼按宣告順序）。
     */
    private static void registerForegroundListeners() {
        // IProcessObserver：前台 Activity 變化即時通知，uid 可直接映射包名。
        try {
            processObserverBinder = new CallbackBinder("android.app.IProcessObserver", true);
            Class<?> observerClass = Class.forName("android.app.IProcessObserver");
            InvocationHandler handler = (proxy, method, args) -> {
                String name = method.getName();
                if ("asBinder".equals(name)) return processObserverBinder;
                if ("onForegroundActivitiesChanged".equals(name)
                        && args != null && args.length == 3) {
                    onForegroundActivitiesChanged(
                            (Integer) args[0], (Integer) args[1], (Boolean) args[2]);
                }
                return defaultReturn(method.getReturnType());
            };
            processObserver = Proxy.newProxyInstance(
                    ModuleEntry.class.getClassLoader(),
                    new Class<?>[]{observerClass}, handler);
            Class<?> amClass = Class.forName("android.app.ActivityManager");
            Object amService = amClass.getMethod("getService").invoke(null);
            Method register = null;
            for (Method m : amService.getClass().getMethods()) {
                if ("registerProcessObserver".equals(m.getName())
                        && m.getParameterTypes().length == 1) {
                    register = m;
                    break;
                }
            }
            if (register != null) {
                register.invoke(amService, processObserver);
                Log.i(TAG, "process observer registered binder="
                        + processObserverBinder.isBinderAlive());
            } else {
                Log.w(TAG, "process observer: register method not found");
            }
        } catch (Throwable t) {
            Log.w(TAG, "process observer register failed", t);
        }
        // ITaskStackListener：任務棧/前台任務變化即時通知。
        try {
            taskStackBinder = new CallbackBinder("android.app.ITaskStackListener", false);
            Class<?> listenerClass = Class.forName("android.app.ITaskStackListener");
            InvocationHandler handler = (proxy, method, args) -> {
                if ("asBinder".equals(method.getName())) return taskStackBinder;
                String name = method.getName();
                if (name.startsWith("onTask") || name.startsWith("onActivity")) {
                    scheduleForegroundBurst("task-stack");
                }
                return defaultReturn(method.getReturnType());
            };
            taskStackListener = Proxy.newProxyInstance(
                    ModuleEntry.class.getClassLoader(),
                    new Class<?>[]{listenerClass}, handler);
            Object service = atmService();
            Method register = null;
            if (service != null) {
                for (Method m : service.getClass().getMethods()) {
                    if ("registerTaskStackListener".equals(m.getName())
                            && m.getParameterTypes().length == 1) {
                        register = m;
                        break;
                    }
                }
            }
            if (register != null) {
                register.invoke(service, taskStackListener);
                Log.i(TAG, "task stack listener registered binder="
                        + taskStackBinder.isBinderAlive());
            } else {
                Log.w(TAG, "task stack listener: register method not found");
            }
        } catch (Throwable t) {
            Log.w(TAG, "task stack listener register failed", t);
        }
    }

    /**
     * 前台 Activity 變化（滑出手勢開始、桌面接管前台的瞬間觸發）：
     * foreground=false 立刻記覆寫並評估，不等 topActivity 切換/動畫結束；
     * foreground=true 更新前台包名並清覆寫，膠囊即時藏起。
     */
    private static void onForegroundActivitiesChanged(int pid, int uid, boolean foreground) {
        try {
            String pkg = pkgForUid(uid);
            Log.i(TAG, "foreground-activities pkg=" + pkg + " uid=" + uid
                    + " foreground=" + foreground + " playing=" + playingPkg);
            if (pkg == null) {
                scheduleForegroundBurst("process-observer");
                return;
            }
            if (foreground) {
                if (pkg.equals(fgActivitiesOffPkg)) fgActivitiesOffPkg = null;
                if (!SELF_PACKAGE.equals(pkg) && !"com.android.systemui".equals(pkg)
                        && !pkg.contains("inputmethod")) {
                    foregroundPkg = pkg;
                }
            } else {
                fgActivitiesOffPkg = pkg;
                fgActivitiesOffAtMs = System.currentTimeMillis();
                if (pkg.equals(foregroundPkg)) foregroundPkg = null;
            }
            Handler h = mainHandler();
            if (h != null) h.post(() -> evaluateVisibility("process-observer"));
            scheduleForegroundBurst("process-observer");
        } catch (Throwable t) {
            Log.w(TAG, "foreground activities handler failed", t);
        }
    }

    /**
     * 系統側回調的真 Binder。IProcessObserver（Android 12 AIDL 宣告順序）：
     * 事務碼 1=onForegroundActivitiesChanged(pid,uid,foreground)，
     * 2=onForegroundServicesChanged，3=onProcessDied，均 oneway。
     * ITaskStackListener 不解析參數，任何事務都觸發前台爆發檢查。
     */
    static final class CallbackBinder extends Binder {
        private final String descriptor;
        private final boolean processObserverKind;

        CallbackBinder(String descriptor, boolean processObserverKind) {
            this.descriptor = descriptor;
            this.processObserverKind = processObserverKind;
            attachInterface(null, descriptor);
        }

        @Override
        public String getInterfaceDescriptor() {
            return descriptor;
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code == IBinder.INTERFACE_TRANSACTION) {
                if (reply != null) reply.writeString(descriptor);
                return true;
            }
            if (code < IBinder.FIRST_CALL_TRANSACTION
                    || code > IBinder.LAST_CALL_TRANSACTION) {
                return super.onTransact(code, data, reply, flags);
            }
            try {
                data.enforceInterface(descriptor);
                if (processObserverKind) {
                    if (code == IBinder.FIRST_CALL_TRANSACTION) {
                        int pid = data.readInt();
                        int uid = data.readInt();
                        boolean foreground = data.readInt() != 0;
                        onForegroundActivitiesChanged(pid, uid, foreground);
                    }
                } else {
                    scheduleForegroundBurst("task-stack-binder");
                }
            } catch (Throwable t) {
                Log.w(TAG, "callback binder transact failed code=" + code, t);
            }
            return true;
        }
    }

    private static Object defaultReturn(Class<?> type) {
        if (!type.isPrimitive() || type == void.class) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return (char) 0;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        return null;
    }

    private static String pkgForUid(int uid) {
        try {
            if (hostContext == null) return null;
            String[] pkgs = hostContext.getPackageManager().getPackagesForUid(uid);
            if (pkgs != null && pkgs.length == 1) return pkgs[0];
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Object atmService() {
        try {
            if (atmService == null) {
                Class<?> atmClass = Class.forName("android.app.ActivityTaskManager");
                atmService = atmClass.getMethod("getService").invoke(null);
            }
        } catch (Throwable ignored) {
            atmService = null;
        }
        return atmService;
    }

    private static void attachSessions(List<MediaController> controllers) {
        try {
            List<MediaController> list = controllers != null ? controllers : new ArrayList<>();
            // 移除已消失的會話。
            List<MediaController> stale = new ArrayList<>();
            for (MediaController c : mediaCallbacks.keySet()) {
                boolean alive = false;
                for (MediaController n : list) {
                    if (n.getSessionToken().equals(c.getSessionToken())) { alive = true; break; }
                }
                if (!alive) stale.add(c);
            }
            for (MediaController c : stale) {
                MediaController.Callback cb = mediaCallbacks.remove(c);
                if (cb != null) {
                    try { c.unregisterCallback(cb); } catch (Throwable ignored) { }
                }
            }
            // 新增會話掛回調，播放狀態變化即時評估。
            for (MediaController c : list) {
                boolean known = false;
                for (MediaController k : mediaCallbacks.keySet()) {
                    if (k.getSessionToken().equals(c.getSessionToken())) { known = true; break; }
                }
                if (known) continue;
                MediaController.Callback cb = new MediaController.Callback() {
                    @Override
                    public void onPlaybackStateChanged(PlaybackState state) {
                        evaluateVisibility("playback-state");
                    }

                    @Override
                    public void onMetadataChanged(MediaMetadata metadata) {
                        evaluateVisibility("metadata");
                    }

                    @Override
                    public void onSessionDestroyed() {
                        mediaCallbacks.remove(c);
                        evaluateVisibility("session-destroyed");
                    }
                };
                c.registerCallback(cb, mainHandler());
                mediaCallbacks.put(c, cb);
            }
        } catch (Throwable t) {
            Log.w(TAG, "attach sessions failed", t);
        }
    }

    private static boolean isPlaying(MediaController c) {
        if (c == null) return false;
        PlaybackState st;
        try {
            st = c.getPlaybackState();
        } catch (Throwable t) {
            return false;
        }
        if (st == null) return false;
        int state = st.getState();
        return state == PlaybackState.STATE_PLAYING
                || state == PlaybackState.STATE_BUFFERING
                || state == PlaybackState.STATE_CONNECTING;
    }

    /** 當前正在播放、未被封鎖、帶元數據的會話包名；無則 null（暫停/停止即隱藏）。 */
    private static String computePlayingPkg(Settings s) {
        if (!s.media) {
            playingController = null;
            return null;
        }
        // 第一輪只認正在播放的會話；展開大卡片時第二輪才接受暫停會話
        // （控制鍵要能繼續播放）。避免暫停會話排在前面時搶走控制權。
        String pkg = pickSession(s, true);
        if (pkg == null) pkg = pickSession(s, false);
        if (pkg == null) playingController = null;
        return pkg;
    }

    private static String pickSession(Settings s, boolean requirePlaying) {
        // IdentityHashMap 迭代順序不確定：多會話同時播放時每輪可能挑到
        // 不同會話，歌名/專輯/前台判定來回跳。優先保留當前會話。
        List<MediaController> ordered = new ArrayList<>();
        if (playingController != null
                && mediaCallbacks.containsKey(playingController)) {
            ordered.add(playingController);
        }
        for (MediaController c : mediaCallbacks.keySet()) {
            if (c != playingController) ordered.add(c);
        }
        for (MediaController c : ordered) {
            try {
                String pkg = c.getPackageName();
                if (pkg == null || s.blockedApps.contains(pkg)) continue;
                if (requirePlaying && !isPlaying(c)) continue;
                MediaMetadata md = c.getMetadata();
                if (md == null) continue;
                playingController = c;
                playingTitle = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                if (playingTitle == null) {
                    playingTitle = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
                }
                playingArtist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                if (playingArtist == null) {
                    playingArtist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
                }
                Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
                if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                if (art != playingArt) {
                    playingArt = art;
                    playingAccent = accentFromArt(art);
                    if (hostView != null) hostView.invalidate();
                }
                return pkg;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static void evaluateVisibility(String reason) {
        try {
            if (hostView == null) return;
            Settings s = readSettings();
            playingPkg = computePlayingPkg(s);
            // 滑出覆寫：播放應用已報告 foregroundActivities=false 且在有效期內，
            // 即使 topActivity 轉場期間仍指向它，也視為已離開前台，膠囊立刻跳出。
            boolean playingLeftForeground = playingPkg != null
                    && playingPkg.equals(fgActivitiesOffPkg)
                    && System.currentTimeMillis() - fgActivitiesOffAtMs < 5000L;
            // Recents 手勢進行中：應用已脫離全屏開始縮小，立刻顯示，不等轉場結束。
            // 10 秒兜底失效（之後前台已是桌面/最近任務，靠常規判定維持顯示）。
            if (recentsGestureActive
                    && System.currentTimeMillis() - recentsGestureAtMs < 10000L) {
                playingLeftForeground = true;
            }
            boolean landscape = hostContext != null
                    && hostContext.getResources().getConfiguration().orientation
                            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            boolean locked = false;
            try {
                android.app.KeyguardManager km = hostContext == null ? null
                        : (android.app.KeyguardManager) hostContext
                                .getSystemService(Context.KEYGUARD_SERVICE);
                locked = km != null && km.isKeyguardLocked();
            } catch (Throwable ignored) {
            }
            boolean visible = !s.paused
                    && playingPkg != null
                    && !(s.hideInLandscape && landscape)
                    && !(s.hideOnLockscreen && locked)
                    && !(s.hideMediaWhenAppOpen && playingPkg.equals(foregroundPkg)
                            && !playingLeftForeground);
            // 應顯示但窗口已被移除（加入失敗/被系統清掉）：重新加入，
            // 不等下一次顯隱翻轉，否則膠囊會一直消失到暫停再播放。
            if (visible && lastVisible != null && lastVisible
                    && hostView.getParent() == null
                    && System.currentTimeMillis() - lastReaddAtMs > 5000L) {
                lastReaddAtMs = System.currentTimeMillis();
                Log.w(TAG, "capsule visible but window detached, re-adding");
                bringHostToFront();
                // 重加時淡入動畫可能已在 detached 狀態丟失，alpha 卡 0
                // 會令膠囊永久隱形；重加後強制落到可見值。
                if (hostView.getParent() != null) {
                    hostView.setAlpha(1f);
                    hostView.setScaleX(1f);
                    hostView.setScaleY(1f);
                }
            }
            if (lastVisible == null || lastVisible != visible) {
                lastVisible = visible;
                if (!visible && expanded) {
                    expanded = false;
                    applyHostSettings();
                }
                // 平滑顯隱：淡入+微放大 / 淡出後才 GONE，不瞬間閃現。
                hostView.animate().cancel();
                if (visible) {
                    hostView.setAlpha(0f);
                    hostView.setScaleX(0.92f);
                    hostView.setScaleY(0.92f);
                    hostView.setVisibility(View.VISIBLE);
                    // 每次重新顯示都置最外層，避免被期間加入的覆蓋窗口蓋住。
                    bringHostToFront();
                    if (hostView.getParent() == null) {
                        // 窗口沒加上：detached view 的動畫不會跑，
                        // alpha 會卡在 0；先落可見值，重加路徑再顯示。
                        hostView.setAlpha(1f);
                        hostView.setScaleX(1f);
                        hostView.setScaleY(1f);
                    }
                    hostView.animate().alpha(1f).scaleX(1f).scaleY(1f)
                            .setDuration(260L)
                            .setInterpolator(new DecelerateInterpolator(1.6f))
                            .start();
                } else if (hostView.getVisibility() == View.VISIBLE) {
                    hideStartedAtMs = System.currentTimeMillis();
                    hostView.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f)
                            .setDuration(220L)
                            .setInterpolator(new DecelerateInterpolator(1.6f))
                            .withEndAction(() -> {
                                if (lastVisible == null || !lastVisible) {
                                    hostView.setVisibility(View.GONE);
                                    hostView.setAlpha(1f);
                                    hostView.setScaleX(1f);
                                    hostView.setScaleY(1f);
                                }
                            })
                            .start();
                } else {
                    hostView.setVisibility(View.GONE);
                }
                // 避讓：顯示即藏被壓圖標整組，隱藏即全部恢復。
                updateIconAvoidance("visibility-" + visible);
                Log.i(TAG, "capsule visibility=" + visible + " reason=" + reason
                        + " playing=" + playingPkg + " foreground=" + foregroundPkg
                        + " paused=" + s.paused + " media=" + s.media
                        + " hideWhenOpen=" + s.hideMediaWhenAppOpen);
            }
        } catch (Throwable t) {
            Log.w(TAG, "evaluate visibility failed", t);
        }
    }

    /**
     * 前台包名偵測（替代無障礙 TYPE_WINDOW_STATE_CHANGED）。
     * 主路徑：ActivityTaskManager.getService().getTasks 反射讀 topActivity；
     * 兜底：UsageStats 最近前台事件、進程列表 IMPORTANCE_FOREGROUND。
     * 忽略自身、SystemUI、輸入法，與舊無障礙邏輯一致。
     */
    private static String detectForegroundPkg() {
        String pkg = foregroundViaActivityTaskManager();
        if (pkg == null) pkg = foregroundViaUsageStats();
        if (pkg == null) pkg = foregroundViaRunningProcesses();
        if (pkg == null) return foregroundPkg;
        if (SELF_PACKAGE.equals(pkg) || "com.android.systemui".equals(pkg)
                || pkg.contains("inputmethod")) {
            return foregroundPkg;
        }
        return pkg;
    }

    private static String foregroundViaActivityTaskManager() {
        try {
            Object service = atmService();
            if (service == null) return null;
            if (atmGetTasks == null) {
                for (Method m : service.getClass().getMethods()) {
                    if (!"getTasks".equals(m.getName())) continue;
                    Class<?>[] types = m.getParameterTypes();
                    if (types.length >= 1 && types.length <= 3 && types[0] == int.class) {
                        atmGetTasks = m;
                        break;
                    }
                }
                if (atmGetTasks == null) return null;
            }
            Class<?>[] types = atmGetTasks.getParameterTypes();
            Object result;
            if (types.length == 1) {
                result = atmGetTasks.invoke(service, 1);
            } else if (types.length == 2) {
                result = atmGetTasks.invoke(service, 1, false);
            } else {
                result = atmGetTasks.invoke(service, 1, false, false);
            }
            if (result instanceof List && !((List<?>) result).isEmpty()) {
                Object task = ((List<?>) result).get(0);
                Object top = task.getClass().getField("topActivity").get(task);
                if (top instanceof ComponentName) {
                    return ((ComponentName) top).getPackageName();
                }
            }
        } catch (Throwable ignored) {
            atmService = null;
            atmGetTasks = null;
        }
        return null;
    }

    private static String foregroundViaUsageStats() {
        try {
            if (hostContext == null) return null;
            UsageStatsManager usm = (UsageStatsManager)
                    hostContext.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return null;
            long now = System.currentTimeMillis();
            UsageEvents events = usm.queryEvents(now - 60_000L, now);
            if (events == null) return null;
            UsageEvents.Event event = new UsageEvents.Event();
            String pkg = null;
            while (events.hasNextEvent()) {
                events.getNextEvent(event);
                if (event.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    pkg = event.getPackageName();
                }
            }
            return pkg;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String foregroundViaRunningProcesses() {
        try {
            if (hostContext == null) return null;
            ActivityManager am = (ActivityManager)
                    hostContext.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return null;
            List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
            if (procs == null) return null;
            for (ActivityManager.RunningAppProcessInfo p : procs) {
                if (p.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                        && p.processName != null && !p.processName.contains(":")) {
                    return p.processName;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static int dp(float value) {
        float density = hostContext != null
                ? hostContext.getResources().getDisplayMetrics().density : 2.75f;
        return Math.round(value * density);
    }

    /** 從參數橋 JSON 讀宿主需要的幾個字段；缺失用 IslandSettings 預設值。 */
    private static Settings readSettings() {
        Settings cached = cachedSettings;
        if (cached != null
                && System.currentTimeMillis() - cachedSettingsAtMs < 1000L) {
            return cached;
        }
        Settings s = new Settings();
        try {
            if (bridgePrefs == null) return s;
            bridgePrefs.reload();
            String json = bridgePrefs.getString(KEY_SETTINGS_JSON, null);
            if (json == null) return s;
            s.offsetXDp = floatField(json, "offsetXDp", s.offsetXDp);
            s.offsetYDp = floatField(json, "offsetYDp", 5.3f) - 1.02f;
            s.pillPaddingDp = floatField(json, "pillPaddingDp", s.pillPaddingDp);
            s.wingDp = floatField(json, "wingDp", s.wingDp);
            s.paused = boolField(json, "paused", s.paused);
            s.media = boolField(json, "media", s.media);
            s.hideMediaWhenAppOpen =
                    boolField(json, "hideMediaWhenAppOpen", s.hideMediaWhenAppOpen);
            s.blockedApps = stringSetField(json, "blockedApps");
            s.expandedMarginDp = floatField(json, "expandedMarginDp", s.expandedMarginDp);
            s.expandedCornerDp = floatField(json, "expandedCornerDp", s.expandedCornerDp);
            s.autoCollapseSeconds = (int) floatField(json, "autoCollapseSeconds",
                    s.autoCollapseSeconds);
            s.hideInLandscape = boolField(json, "hideInLandscape", s.hideInLandscape);
            s.hideOnLockscreen = boolField(json, "hideOnLockscreen", s.hideOnLockscreen);
            s.outline = boolField(json, "outline", s.outline);
            s.calibration = boolField(json, "calibration", s.calibration);
            s.albumTint = boolField(json, "albumTint", s.albumTint);
            s.morphingArt = boolField(json, "morphingArt", s.morphingArt);
            s.backgroundBlack = !"CUSTOM".equals(stringField(json, "background", "BLACK"));
            s.customBackground = longField(json, "customBackground", s.customBackground);
        } catch (Throwable t) {
            Log.w(TAG, "host settings parse failed, using defaults", t);
        }
        cachedSettings = s;
        cachedSettingsAtMs = System.currentTimeMillis();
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

    private static Set<String> stringSetField(String json, String key) {
        Set<String> out = new HashSet<>();
        Matcher section = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*\\[(.*?)\\]",
                Pattern.DOTALL).matcher(json);
        if (section.find()) {
            Matcher item = Pattern.compile("\"([^\"]+)\"").matcher(section.group(1));
            while (item.find()) out.add(item.group(1));
        }
        return out;
    }

    private static String stringField(String json, String key, String fallback) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : fallback;
    }

    private static long longField(String json, String key, long fallback) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(-?\\d+)").matcher(json);
        if (m.find()) {
            try { return Long.parseLong(m.group(1)); } catch (NumberFormatException ignored) { }
        }
        return fallback;
    }

    /** 與舊路徑 Geometry.kt 相同：cutout path bounds，d=min(w,h)，中心為 hole 中心。 */
    private static final class Geometry {
        float holeCenterXDp, holeCenterYDp, holeDiameterDp;
    }

    private static Geometry computeGeometry(Context ctx) {
        Geometry g = new Geometry();
        float density = ctx.getResources().getDisplayMetrics().density;
        int widthPx = ctx.getResources().getDisplayMetrics().widthPixels;
        g.holeCenterXDp = widthPx / density / 2f;
        g.holeCenterYDp = 14f;
        g.holeDiameterDp = 28f;
        try {
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            WindowMetrics metrics = wm.getMaximumWindowMetrics();
            Rect bounds = metrics.getBounds();
            g.holeCenterXDp = bounds.width() / density / 2f;
            WindowInsets insets = metrics.getWindowInsets();
            DisplayCutout cutout = insets != null ? insets.getDisplayCutout() : null;
            if (cutout != null) {
                RectF r = new RectF();
                Path path = cutout.getCutoutPath();
                if (path != null && !path.isEmpty()) {
                    path.computeBounds(r, true);
                } else {
                    Rect top = cutout.getBoundingRectTop();
                    if (top != null && !top.isEmpty()) r.set(top);
                }
                if (!r.isEmpty() && r.top < bounds.height() / 4f) {
                    g.holeCenterXDp = r.centerX() / density;
                    g.holeCenterYDp = r.centerY() / density;
                    g.holeDiameterDp = Math.min(r.width(), r.height()) / density;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "geometry compute failed, using fallback", t);
        }
        return g;
    }

    /** 近似舊 Palette vibrant + tone(lightness=0.72)：取飽和像素均值再調亮度。 */
    private static int accentFromArt(Bitmap art) {
        if (art == null) return Color.WHITE;
        try {
            Bitmap small = Bitmap.createScaledBitmap(art, 24, 24, true);
            long rSum = 0, gSum = 0, bSum = 0, n = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
                int c = small.getPixel(x, y);
                Color.colorToHSV(c, hsv);
                if (hsv[1] > 0.35f && hsv[2] > 0.25f) {
                    rSum += Color.red(c); gSum += Color.green(c); bSum += Color.blue(c); n++;
                }
            }
            if (n == 0) return Color.WHITE;
            int avg = Color.rgb((int) (rSum / n), (int) (gSum / n), (int) (bSum / n));
            float[] hsl = new float[3];
            // RGB->HSL 近似：用 HSV 調 value 至亮色
            Color.colorToHSV(avg, hsv);
            hsv[1] = Math.min(hsv[1], 0.9f);
            hsv[2] = 0.92f;
            return Color.HSVToColor(hsv);
        } catch (Throwable ignored) {
            return Color.WHITE;
        }
    }

    private static final class Settings {
        float offsetXDp = 0f;
        float offsetYDp = 4.28f; // 定版默認：備份 5.3 - 1.02 修正，prefs 未讀到時也不偏
        float pillPaddingDp = 3.96f; // 定版默認
        float wingDp = 36.4f; // 定版默認
        boolean paused = false;
        boolean media = true;
        boolean hideMediaWhenAppOpen = true;
        boolean outline = false;
        boolean calibration = false;
        boolean albumTint = true;
        boolean morphingArt = true;
        float expandedMarginDp = 10f;
        float expandedCornerDp = 38f;
        int autoCollapseSeconds = 8;
        boolean hideInLandscape = true;
        boolean hideOnLockscreen = false;
        boolean backgroundBlack = true;
        long customBackground = 0xFF000000L;
        Set<String> blockedApps = new HashSet<>();

        /** 舊 Compact：width = wing*2 + cameraW，cameraW = holeDiameter + 12。 */
        float widthDp(Geometry g) {
            return wingDp * 2f + g.holeDiameterDp + 12f;
        }

        /** 舊 pillH = holeDiameter + 2*pillPadding。 */
        float heightDp(Geometry g) {
            return g.holeDiameterDp + pillPaddingDp * 2f;
        }
    }

    /**
     * 膠囊繪製，按舊路徑 Compact 還原：
     * 黑底（background=BLACK）、outline=false 無描邊、圓角 pillH/2；
     * 左翼 edgePad=6dp 處專輯圖（icon=pillH-12，morphingArt 播放時旋轉），
     * 中央 cameraW 留攝像頭孔不畫，右翼 Visualizer 五根 1.5dp 細線、
     * 間距 3dp、高 16dp、右邊距 edgePad+6=12dp、顏色 album accent。
     */
    static final class HostView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint artPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private int wavePhase = 0;

        void advanceWave() {
            wavePhase++;
        }

        HostView(Context context) {
            super(context);
            fill.setColor(Color.BLACK);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(1f));
            bar.setStyle(Paint.Style.FILL);
            setClickable(true);
        }

        private float downX, downY;
        private long downAt;

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            try {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_OUTSIDE:
                        // 展開後抬手會觸發一次 outside，1 秒內忽略防誤收起。
                        if (expanded && System.currentTimeMillis() - expandedAtMs > 1000L)
                            setExpanded(false, "outside-touch");
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_POINTER_DOWN:
                        downAt = 0L;
                        return true;
                    case MotionEvent.ACTION_DOWN:
                        Log.i(TAG, "capsule touch down x=" + e.getX()
                                + " y=" + e.getY() + " expanded=" + expanded);
                        downX = e.getX();
                        downY = e.getY();
                        downAt = System.currentTimeMillis();
                        // 按下即展開，跟手不遲鈍；展開狀態等抬起判控制鍵。
                        if (!expanded) handleTap(e.getX(), e.getY());
                        return true;
                    case MotionEvent.ACTION_UP:
                        float dx = Math.abs(e.getX() - downX);
                        float dy = Math.abs(e.getY() - downY);
                        if (downAt > 0L && dx < dp(24f) && dy < dp(24f)
                                && System.currentTimeMillis() - downAt < 600L) {
                            if (expanded) handleTap(e.getX(), e.getY());
                        }
                        return true;
                    default:
                        return true;
                }
            } catch (Throwable t) {
                Log.w(TAG, "capsule touch failed", t);
                return true;
            }
        }

        private void handleTap(float x, float y) {
            if (!expanded) {
                setExpanded(true, "tap-capsule");
                return;
            }
            // 展開大卡片：底部三個控制鍵（上一首/播放暫停/下一首），其餘位置收起。
            float cy = getHeight() - dp(38f);
            float[] centers = {getWidth() / 2f - dp(72f), getWidth() / 2f,
                    getWidth() / 2f + dp(72f)};
            for (int i = 0; i < 3; i++) {
                if (Math.abs(x - centers[i]) < dp(30f) && Math.abs(y - cy) < dp(30f)) {
                    mediaControl(i);
                    return;
                }
            }
            // 點卡片（控制鍵以外）跳轉正在播放的應用前台。
            try {
                if (playingPkg != null && hostContext != null) {
                    Intent launch = hostContext.getPackageManager()
                            .getLaunchIntentForPackage(playingPkg);
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                        hostContext.startActivity(launch);
                        Log.i(TAG, "card tap launch " + playingPkg);
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "card tap launch failed", t);
            }
            setExpanded(false, "tap-card-launch");
        }

        private void mediaControl(int which) {
            try {
                MediaController c = playingController;
                if (c == null) return;
                if (which == 0) {
                    c.getTransportControls().skipToPrevious();
                } else if (which == 2) {
                    c.getTransportControls().skipToNext();
                } else if (isPlaying(c)) {
                    c.getTransportControls().pause();
                } else {
                    c.getTransportControls().play();
                }
                Log.i(TAG, "capsule media control=" + which + " pkg=" + playingPkg);
                resetAutoCollapse();
                Handler h = mainHandler();
                if (h != null) h.postDelayed(() -> {
                    evaluateVisibility("media-control");
                    invalidate();
                }, 350L);
            } catch (Throwable t) {
                Log.w(TAG, "media control failed", t);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (expanded && morphT > 0.01f) {
                if (morphT < 1f) {
                    Settings s2 = readSettings();
                    Geometry g2 = computeGeometry(getContext());
                    float cw = dp(s2.widthDp(g2));
                    float ch = dp(s2.heightDp(g2));
                    float w2 = cw + (hostParams.width - cw) * morphT;
                    float h2 = ch + (hostParams.height - ch) * morphT;
                    float left = (hostParams.width - w2) / 2f;
                    Path clip = new Path();
                    float r = Math.min(h2 / 2f, dp(s2.expandedCornerDp)
                            + (h2 / 2f - dp(s2.expandedCornerDp)) * (1f - morphT));
                    clip.addRoundRect(new RectF(left, 0f, left + w2, h2),
                            r, r, Path.Direction.CW);
                    if (morphT < 0.3f) {
                        // 膠囊黑底同步淡入，與卡片淡出交叉，一步縮成膠囊。
                        fill.setColor(Color.BLACK);
                        fill.setAlpha((int) (255 * (1f - morphT / 0.3f)));
                        canvas.drawRoundRect(new RectF(left, 0f, left + w2, h2),
                                h2 / 2f, h2 / 2f, fill);
                        fill.setAlpha(255);
                    }
                    canvas.save();
                    canvas.clipPath(clip);
                    if (morphT < 0.3f) {
                        canvas.saveLayerAlpha(0f, 0f, hostParams.width,
                                hostParams.height, (int) (255 * morphT / 0.3f));
                    }
                    // 內容跟著形變整體縮放，支點屏幕正中心頂部。
                    canvas.scale(w2 / hostParams.width, h2 / hostParams.height,
                            hostParams.width / 2f, 0f);
                    drawExpanded(canvas);
                    canvas.restore();
                } else {
                    drawExpanded(canvas);
                }
                return;
            }
            Settings s = readSettings();
            Geometry g = computeGeometry(getContext());
            float w = dp(s.widthDp(g));
            float h = dp(s.heightDp(g));
            canvas.translate((getWidth() - w) / 2f, 0f);
            float radius = h / 2f;
            fill.setColor(s.backgroundBlack ? Color.BLACK : (int) s.customBackground);
            RectF rect = new RectF(0f, 0f, w, h);
            canvas.drawRoundRect(rect, radius, radius, fill);
            if (s.outline || s.calibration) {
                stroke.setColor(s.calibration ? 0xFFFF5449
                        : Color.argb(89, Color.red(playingAccent),
                                Color.green(playingAccent), Color.blue(playingAccent)));
                float inset = dp(0.5f);
                canvas.drawRoundRect(new RectF(inset, inset, w - inset, h - inset),
                        radius, radius, stroke);
            }
            float icon = h - dp(12f);
            float cy = h / 2f;
            // 左翼專輯圖
            float artCx = dp(6f) + icon / 2f;
            Bitmap art = playingArt;
            canvas.save();
            Path clip = new Path();
            clip.addCircle(artCx, cy, icon / 2f, Path.Direction.CW);
            canvas.clipPath(clip);
            if (art != null) {
                if (s.morphingArt) {
                    float angle = (System.currentTimeMillis() % 14000L) / 14000f * 360f;
                    canvas.rotate(angle, artCx, cy);
                    // 旋轉時放大避免露角
                    float diag = icon * 1.42f;
                    RectF dst = new RectF(artCx - diag / 2f, cy - diag / 2f,
                            artCx + diag / 2f, cy + diag / 2f);
                    canvas.drawBitmap(art, null, dst, artPaint);
                } else {
                    RectF dst = new RectF(artCx - icon / 2f, cy - icon / 2f,
                            artCx + icon / 2f, cy + icon / 2f);
                    canvas.drawBitmap(art, null, dst, artPaint);
                }
            } else {
                fill.setColor(Color.argb(255, 60, 60, 70));
                canvas.drawCircle(artCx, cy, icon / 2f, fill);
            }
            canvas.restore();
            // 右翼 Visualizer：五根細線，舊 durations 與 0.25..1 反向線性動畫
            int accent = s.albumTint ? playingAccent : Color.WHITE;
            bar.setColor(accent);
            float barW = dp(1.5f);
            float gap = dp(3f);
            float vizH = dp(16f);
            float totalW = barW * 5f + gap * 4f;
            float startX = w - dp(12f) - totalW;
            int[] durations = {420, 560, 380, 640, 500};
            long now = System.currentTimeMillis();
            boolean playing = playingController != null && isPlaying(playingController);
            for (int i = 0; i < 5; i++) {
                float frac;
                if (playing) {
                    float phase = (now % (durations[i] * 2L)) / (float) durations[i];
                    float tri = phase <= 1f ? phase : 2f - phase;
                    frac = 0.25f + 0.75f * tri;
                } else {
                    frac = 0.25f;
                }
                float bh = vizH * Math.max(0.2f, Math.min(1f, frac));
                float x = startX + i * (barW + gap);
                canvas.drawRoundRect(new RectF(x, cy - bh / 2f, x + barW, cy + bh / 2f),
                        barW / 2f, barW / 2f, bar);
            }
        }

        /** 展開大卡片：黑底圓角、左專輯圖、歌名/歌手、五根波形線、底部控制鍵。 */
        private void drawExpanded(Canvas canvas) {
            Settings s = readSettings();
            float w = getWidth();
            float h = getHeight();
            fill.setColor(s.backgroundBlack ? Color.BLACK : (int) s.customBackground);
            canvas.drawRoundRect(new RectF(0f, 0f, w, h),
                    dp(s.expandedCornerDp), dp(s.expandedCornerDp), fill);
            // 左專輯圖（圓角方圖）
            float artSize = dp(72f);
            float artX = dp(18f);
            float artY = dp(18f);
            canvas.save();
            Path clip = new Path();
            clip.addRoundRect(new RectF(artX, artY, artX + artSize, artY + artSize),
                    dp(14f), dp(14f), Path.Direction.CW);
            canvas.clipPath(clip);
            if (playingArt != null) {
                canvas.drawBitmap(playingArt, null,
                        new RectF(artX, artY, artX + artSize, artY + artSize), artPaint);
            } else {
                fill.setColor(Color.argb(255, 60, 60, 70));
                canvas.drawRect(artX, artY, artX + artSize, artY + artSize, fill);
            }
            canvas.restore();
            // 歌名 / 歌手（過長截斷加省略號）
            Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
            float textX = artX + artSize + dp(14f);
            float textMaxW = w - textX - dp(18f);
            text.setColor(Color.WHITE);
            text.setTextSize(dp(17f));
            text.setFakeBoldText(true);
            String title = playingTitle != null && !playingTitle.isEmpty()
                    ? playingTitle : "正在播放";
            canvas.drawText(ellipsize(text, title, textMaxW), textX, artY + dp(28f), text);
            text.setFakeBoldText(false);
            text.setTextSize(dp(14f));
            text.setColor(Color.argb(200, 255, 255, 255));
            String artist = playingArtist != null ? playingArtist : "";
            if (!artist.isEmpty()) {
                canvas.drawText(ellipsize(text, artist, textMaxW),
                        textX, artY + dp(52f), text);
            }
            // 五根波形線（與膠囊同款）
            int accent = s.albumTint ? playingAccent : Color.WHITE;
            bar.setColor(accent);
            float barW = dp(2f);
            float gap = dp(4f);
            float vizH = dp(20f);
            float startX = textX;
            float vizCy = artY + dp(74f);
            int[] durations = {420, 560, 380, 640, 500};
            long now = System.currentTimeMillis();
            boolean playing = playingController != null && isPlaying(playingController);
            for (int i = 0; i < 5; i++) {
                float frac;
                if (playing) {
                    float phase = (now % (durations[i] * 2L)) / (float) durations[i];
                    float tri = phase <= 1f ? phase : 2f - phase;
                    frac = 0.25f + 0.75f * tri;
                } else {
                    frac = 0.25f;
                }
                float bh = vizH * Math.max(0.2f, Math.min(1f, frac));
                float x = startX + i * (barW + gap);
                canvas.drawRoundRect(new RectF(x, vizCy - bh / 2f, x + barW, vizCy + bh / 2f),
                        barW / 2f, barW / 2f, bar);
            }
            // 底部控制鍵：上一首 / 播放暫停 / 下一首（命中區與 handleTap 一致）
            float cy = h - dp(38f);
            float[] centers = {w / 2f - dp(72f), w / 2f, w / 2f + dp(72f)};
            Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
            icon.setColor(Color.WHITE);
            icon.setStyle(Paint.Style.FILL);
            // 上一首：豎線 + 左三角
            canvas.drawRect(centers[0] - dp(11f), cy - dp(10f),
                    centers[0] - dp(8f), cy + dp(10f), icon);
            Path prev = new Path();
            prev.moveTo(centers[0] + dp(10f), cy - dp(11f));
            prev.lineTo(centers[0] - dp(5f), cy);
            prev.lineTo(centers[0] + dp(10f), cy + dp(11f));
            prev.close();
            canvas.drawPath(prev, icon);
            // 下一首：右三角 + 豎線
            Path next = new Path();
            next.moveTo(centers[2] - dp(10f), cy - dp(11f));
            next.lineTo(centers[2] + dp(5f), cy);
            next.lineTo(centers[2] - dp(10f), cy + dp(11f));
            next.close();
            canvas.drawPath(next, icon);
            canvas.drawRect(centers[2] + dp(8f), cy - dp(10f),
                    centers[2] + dp(11f), cy + dp(10f), icon);
            // 播放/暫停：圓底 + 圖標
            icon.setColor(Color.WHITE);
            canvas.drawCircle(centers[1], cy, dp(24f), icon);
            icon.setColor(Color.BLACK);
            if (playing) {
                canvas.drawRect(centers[1] - dp(8f), cy - dp(10f),
                        centers[1] - dp(2.5f), cy + dp(10f), icon);
                canvas.drawRect(centers[1] + dp(2.5f), cy - dp(10f),
                        centers[1] + dp(8f), cy + dp(10f), icon);
            } else {
                Path play = new Path();
                play.moveTo(centers[1] - dp(6f), cy - dp(11f));
                play.lineTo(centers[1] + dp(11f), cy);
                play.lineTo(centers[1] - dp(6f), cy + dp(11f));
                play.close();
                canvas.drawPath(play, icon);
            }
        }

        private String ellipsize(Paint p, String str, float maxW) {
            // onDraw 20fps 呼叫：先截長防 O(n^2) measure 卡 SystemUI。
            if (str.length() > 80) str = str.substring(0, 80);
            if (p.measureText(str) <= maxW) return str;
            String ellipsis = "…";
            int end = str.length();
            while (end > 0 && p.measureText(str.substring(0, end) + ellipsis) > maxW) {
                end--;
            }
            return str.substring(0, Math.max(0, end)) + ellipsis;
        }
    }

}
