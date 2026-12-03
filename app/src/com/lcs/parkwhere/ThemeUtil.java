package com.lcs.parkwhere;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;

/**
 * Resolves dark/light mode from Settings ("system" | "dark" | "light") and applies
 * the matching Material theme plus status/navigation bar contrast flags.
 */
public final class ThemeUtil {

    private ThemeUtil() {
    }

    public static boolean isDark(Context c) {
        String mode = new Settings(c).themeMode();
        if ("dark".equals(mode)) {
            return true;
        }
        if ("light".equals(mode)) {
            return false;
        }
        int uiMode = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Must be called before super.onCreate() / setContentView(). */
    public static boolean apply(Activity a) {
        boolean dark = isDark(a);
        a.setTheme(dark ? R.style.AppTheme_Dark : R.style.AppTheme_Light);
        applySystemBars(a, dark);
        return dark;
    }

    public static void applySystemBars(Activity a, boolean dark) {
        if (Build.VERSION.SDK_INT < 23 || a.getWindow() == null) {
            return;
        }
        View decor = a.getWindow().getDecorView();
        if (decor == null) {
            return;
        }
        int flags = decor.getSystemUiVisibility();
        if (dark) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        decor.setSystemUiVisibility(flags);
    }

    public static int attrColor(Context c, int attr) {
        TypedValue tv = new TypedValue();
        if (c.getTheme().resolveAttribute(attr, tv, true)) {
            return tv.data;
        }
        return 0xFFF2F6FA;
    }

    public static int attrRes(Context c, int attr) {
        TypedValue tv = new TypedValue();
        if (c.getTheme().resolveAttribute(attr, tv, true)) {
            return tv.resourceId;
        }
        return 0;
    }
}
