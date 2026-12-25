package com.chuvaai.app;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

/** Configuração central do ChuvaAí */
public final class Config {
    private Config() {}

    public static final String APP_URL = "https://chuvaai.diegovansaviscabal.workers.dev";
    public static final String UPDATE_URL =
            "https://chuvaai.diegovansaviscabal.workers.dev/version.json";
    public static final String PREFS = "chuvaai";

    /** Versão instalada de verdade (PackageManager), nunca constante manual. */
    public static long installedVersionCode(Context ctx) {
        try {
            PackageInfo info = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception e) {
            return Long.MAX_VALUE;
        }
    }

    public static String installedVersionName(Context ctx) {
        try {
            PackageInfo info = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return info.versionName != null ? info.versionName : "";
        } catch (Exception e) {
            return "";
        }
    }
}
