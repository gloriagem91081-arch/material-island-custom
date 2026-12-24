package dev.jotnar.materialisland.xposed;

import android.util.Log;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * LSPosed 模塊入口骨架（第 1 步：骨架與參數橋接）。
 *
 * 這一版只做最小驗證：在 SystemUI / system_server 進程打日誌，
 * 並嘗試讀取參數橋（island_module 鏡像 prefs），確認作用域與橋接通路。
 * 不 hook 任何方法、不改現有功能邏輯；舊路徑（無障礙 + 通知監聽）保持原樣作回退。
 * 後續步驟才逐個把宿主/播放/通知/系統功能搬進來。
 */
public class ModuleEntry implements IXposedHookLoadPackage {

    private static final String TAG = "MaterialIslandModule";
    private static final String SELF_PACKAGE = "dev.jotnar.materialisland";
    private static final String BRIDGE_PREFS = "island_module";
    private static final String KEY_SETTINGS_JSON = "settings_json";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        String pkg = lpparam.packageName;
        if (!"com.android.systemui".equals(pkg) && !"android".equals(pkg)) {
            return;
        }
        // 只在主進程驗證，避免 SystemUI 子進程重複刷日誌。
        if (!pkg.equals(lpparam.processName)) {
            return;
        }
        Log.i(TAG, "skeleton loaded in " + pkg + " process=" + lpparam.processName);

        // 參數橋驗證：只報告是否存在與長度，不把設置內容寫進日誌。
        // 註冊檔案變更監聽，應用鏡像更新時即時重讀（key 恆為 null，見 LSPosed wiki）。
        try {
            final XSharedPreferences prefs = new XSharedPreferences(SELF_PACKAGE, BRIDGE_PREFS);
            logBridge(prefs);
            prefs.registerOnSharedPreferenceChangeListener((sharedPreferences, key) -> {
                prefs.reload();
                logBridge(prefs);
            });
        } catch (Throwable t) {
            Log.w(TAG, "param bridge read failed", t);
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
}
