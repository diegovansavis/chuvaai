package com.chuvaai.app;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;

/**
 * ChuvaAí nativo: WebView com a interface da Cloudflare (atualiza
 * sozinha ao abrir), ponte para o alerta de chuva em segundo plano,
 * localização e atualização automática do APK.
 */
public class MainActivity extends Activity {
    private WebView web;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setGeolocationEnabled(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onGeolocationPermissionsShowPrompt(
                    String origin, GeolocationPermissions.Callback callback) {
                if (Build.VERSION.SDK_INT >= 23
                        && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, 7);
                }
                callback.invoke(origin, true, false);
            }
        });
        web.addJavascriptInterface(new Ponte(), "ChuvaNative");
        // Dentro do APK nada de service worker segurando versão velha.
        web.evaluateJavascript(
                "if('serviceWorker' in navigator){navigator.serviceWorker.getRegistrations()"
                        + ".then(rs=>rs.forEach(r=>r.unregister()));}", null);
        web.loadUrl(Config.APP_URL);
        pedirNotificacao();
        ChuvaWidget.atualizarTodos(this);
        Updater.agendar(this);
        if (!tratarToqueAtualizar(getIntent())) Updater.check(this);
        Battery.maybeAskOnce(this);
    }

    @Override protected void onResume() {
        super.onResume();
        Updater.check(this);
    }

    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        tratarToqueAtualizar(intent);
    }

    /** Toque na notificação fixa de atualização: baixa e abre o instalador. */
    private boolean tratarToqueAtualizar(android.content.Intent intent) {
        if (intent == null || !intent.getBooleanExtra(Updater.EXTRA_ATUALIZAR, false)) return false;
        intent.removeExtra(Updater.EXTRA_ATUALIZAR);
        Updater.atualizarAgora(this, intent.getStringExtra(Updater.EXTRA_APK_URL));
        return true;
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    private void pedirNotificacao() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 8);
        }
    }

    /** Ponte chamada pela interface web (window.ChuvaNative). */
    public class Ponte {
        @JavascriptInterface public boolean isNative() { return true; }

        @JavascriptInterface public String versionName() {
            return Config.installedVersionName(MainActivity.this);
        }

        @JavascriptInterface public void setAlertEnabled(boolean ligado,
                double lat, double lon, String cidade) {
            SharedPreferences sp = getSharedPreferences(Config.PREFS, MODE_PRIVATE);
            sp.edit().putBoolean("alerta_ligado", ligado)
                    .putLong("lat", Double.doubleToLongBits(lat))
                    .putLong("lon", Double.doubleToLongBits(lon))
                    .putString("cidade", cidade).apply();
            runOnUiThread(() -> {
                if (ligado) { pedirNotificacao(); RainWatchService.ligar(MainActivity.this); }
                else RainWatchService.desligar(MainActivity.this);
            });
        }

        @JavascriptInterface public void setAlertPlace(double lat, double lon, String cidade) {
            getSharedPreferences(Config.PREFS, MODE_PRIVATE).edit()
                    .putLong("lat", Double.doubleToLongBits(lat))
                    .putLong("lon", Double.doubleToLongBits(lon))
                    .putString("cidade", cidade).apply();
        }

        @JavascriptInterface public void setAlertSound(boolean som) {
            getSharedPreferences(Config.PREFS, MODE_PRIVATE).edit()
                    .putBoolean("alerta_som", som).apply();
        }

        @JavascriptInterface public void setWidgetPlace(double lat, double lon, String local) {
            getSharedPreferences(Config.PREFS, MODE_PRIVATE).edit()
                    .putLong("widget_lat", Double.doubleToLongBits(lat))
                    .putLong("widget_lon", Double.doubleToLongBits(lon))
                    .putString("widget_local", local).apply();
            ChuvaWidget.atualizarTodos(MainActivity.this);
        }

        /** Abre o fluxo do Android para fixar o widget na tela inicial. */
        @JavascriptInterface public boolean pinWidget() {
            AppWidgetManager m = AppWidgetManager.getInstance(MainActivity.this);
            if (Build.VERSION.SDK_INT < 26 || !m.isRequestPinAppWidgetSupported()) return false;
            return m.requestPinAppWidget(
                    new ComponentName(MainActivity.this, ChuvaWidget.class), null, null);
        }

        @JavascriptInterface public boolean widgetAdded() {
            AppWidgetManager m = AppWidgetManager.getInstance(MainActivity.this);
            return m.getAppWidgetIds(
                    new ComponentName(MainActivity.this, ChuvaWidget.class)).length > 0;
        }

        @JavascriptInterface public void setWidgetTransparent(boolean transparente) {
            getSharedPreferences(Config.PREFS, MODE_PRIVATE).edit()
                    .putBoolean("widget_transparente", transparente).apply();
            ChuvaWidget.atualizarTodos(MainActivity.this);
        }

        @JavascriptInterface public boolean batteryRestricted() {
            return !Battery.isUnrestricted(MainActivity.this);
        }

        @JavascriptInterface public void requestBattery() {
            runOnUiThread(() -> Battery.requestUnrestricted(MainActivity.this));
        }
    }
}
