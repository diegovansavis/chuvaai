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
    /* Cascata do botão "Desativar avisos do Google" (correção 1.16):
       o atalho direto pro canal usa IDs não documentados; no HyperOS
       a tela de Configurações abre e fecha na hora quando o canal não
       existe, e o botão parecia morto. Agora, se voltar rápido demais,
       cai sozinho na lista de notificações do Google. */
    private static final int REQ_CANAL_GOOGLE = 42;
    private long canalGoogleAbertoEm = 0;
    private boolean canalGoogleTentado = false;

    @Override protected void onActivityResult(int requestCode, int resultCode,
            android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_CANAL_GOOGLE || !canalGoogleTentado) return;
        canalGoogleTentado = false;
        long ficou = System.currentTimeMillis() - canalGoogleAbertoEm;
        /* Voltou em menos de 1,5s: a tela do canal não existia (ou a
           pessoa voltou correndo) — abre a lista, que sempre funciona. */
        if (ficou < 1500) abrirGoogleEtapa(1);
    }

    /** Tenta abrir um intent; false se o aparelho recusar. Nunca mudo. */
    private boolean tentarAbrir(android.content.Intent i) {
        try { startActivity(i); return true; }
        catch (Exception e) { return false; }
    }

    private void avisoCurto(String texto) {
        android.widget.Toast.makeText(this, texto,
                android.widget.Toast.LENGTH_LONG).show();
    }

    /**
     * Cascata do Google, uma etapa por vez, sempre abrindo alguma
     * tela útil: 0 = canal de clima direto, 1 = lista de
     * notificações do Google, 2 = detalhes do app Google,
     * 3 = mensagem curta com o caminho manual. Botão morto, nunca.
     */
    private void abrirGoogleEtapa(int etapa) {
        final String google = "com.google.android.googlequicksearchbox";
        if (etapa == 0 && Build.VERSION.SDK_INT >= 26) {
            final String[] canaisClima = {
                "weather", "weather_forecast", "current_weather_conditions",
                "weather_current_conditions", "current_conditions",
            };
            for (String canal : canaisClima) {
                android.content.Intent direto = new android.content.Intent(
                        android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, google)
                        .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, canal);
                if (direto.resolveActivity(getPackageManager()) == null) continue;
                try {
                    canalGoogleAbertoEm = System.currentTimeMillis();
                    canalGoogleTentado = true;
                    startActivityForResult(direto, REQ_CANAL_GOOGLE);
                    return;
                } catch (Exception e) {
                    canalGoogleTentado = false;
                    break; /* recusou na hora: cai pra lista */
                }
            }
            etapa = 1;
        }
        if (etapa <= 1) {
            android.content.Intent lista = new android.content.Intent(
                    android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, google);
            if (tentarAbrir(lista)) return;
            etapa = 2;
        }
        if (etapa == 2) {
            android.content.Intent detalhes = new android.content.Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + google));
            if (tentarAbrir(detalhes)) {
                avisoCurto("Toque em Notificações e desligue "
                        + "\"Previsão do tempo\".");
                return;
            }
        }
        avisoCurto("Abra Configurações > Apps > Google > Notificações "
                + "e desligue \"Previsão do tempo\".");
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setGeolocationEnabled(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        web.setWebViewClient(new WebViewClient() {
            /* Links externos (whatsapp://, tel:, mailto:...) abrem no
               aplicativo certo pelo intent nativo. Sem isso a WebView
               mostra a página crua ERR_UNKNOWN_URL_SCHEME (bug 1.16). */
            @Override public boolean shouldOverrideUrlLoading(WebView view,
                    android.webkit.WebResourceRequest request) {
                return tratarUrlExterna(request.getUrl().toString());
            }
            @Override @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return tratarUrlExterna(url);
            }
        });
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

    /** true = tratou fora da WebView; false = deixa carregar (http/https). */
    private boolean tratarUrlExterna(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        if (u.startsWith("http://") || u.startsWith("https://")
                || u.startsWith("about:") || u.startsWith("data:")
                || u.startsWith("blob:") || u.startsWith("javascript:")) return false;
        try {
            android.content.Intent i;
            if (u.startsWith("intent://")) {
                i = android.content.Intent.parseUri(url,
                        android.content.Intent.URI_INTENT_SCHEME);
            } else {
                i = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(url));
            }
            i.addCategory(android.content.Intent.CATEGORY_BROWSABLE);
            if (tentarAbrir(i)) return true;
        } catch (Exception e) { /* cai no aviso abaixo */ }
        avisoCurto("Não consegui abrir esse link neste celular.");
        return true; /* nunca a página crua de erro da WebView */
    }

    /** Compartilhar texto: WhatsApp direto, senão o geral do Android. */
    private boolean compartilharTexto(String texto, boolean soWhatsApp) {
        android.content.Intent send = new android.content.Intent(
                android.content.Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, texto);
        if (soWhatsApp) {
            android.content.Intent zap = new android.content.Intent(send)
                    .setPackage("com.whatsapp");
            if (tentarAbrir(zap)) return true;
            android.content.Intent zapBiz = new android.content.Intent(send)
                    .setPackage("com.whatsapp.w4b");
            if (tentarAbrir(zapBiz)) return true;
        }
        try {
            startActivity(android.content.Intent.createChooser(send,
                    "Compartilhar o ChuvaAí"));
            return true;
        } catch (Exception e) { return false; }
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

        /**
         * Marca/modelo/versão do Android, para o tutorial usar o
         * caminho certo de cada fabricante (Samsung, Motorola,
         * Xiaomi/POCO/Redmi ou Android puro/genérico).
         * Formato: fabricante|marca|modelo|sdk|versão.
         */
        @JavascriptInterface public String deviceInfo() {
            return Build.MANUFACTURER + "|" + Build.BRAND + "|" + Build.MODEL
                    + "|" + Build.VERSION.SDK_INT + "|" + Build.VERSION.RELEASE;
        }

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
            try {
                AppWidgetManager m = AppWidgetManager.getInstance(MainActivity.this);
                if (Build.VERSION.SDK_INT < 26 || !m.isRequestPinAppWidgetSupported()) return false;
                return m.requestPinAppWidget(
                        new ComponentName(MainActivity.this, ChuvaWidget.class), null, null);
            } catch (Exception e) {
                return false; /* a interface mostra o caminho manual */
            }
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

        /**
         * Leva o mais direto possível até a tela do canal de clima do
         * app Google ("Previsão do tempo" / "Condições climáticas
         * atuais" -> "Mostrar notificações"), para a pessoa desligar
         * e ficar só com os avisos do ChuvaAí.
         *
         * O ID do canal de clima do Google não é público nem
         * documentado, e o Android não deixa um app listar os canais
         * de outro app. Então tentamos o atalho direto
         * (ACTION_CHANNEL_NOTIFICATION_SETTINGS) com os IDs de clima
         * mais prováveis; se o aparelho não reconhecer, as
         * Configurações caem na lista de notificações do Google e a
         * interface mostra os nomes exatos pra procurar. Se nem isso
         * abrir, cai nos detalhes do app Google.
         *
         * Retorna "canal" (atalho direto tentado), "lista" (lista de
         * notificações do Google), "detalhes" ou "" se o Google não
         * estiver no aparelho (a interface mostra o passo a passo
         * manual).
         */
        @JavascriptInterface public String openGoogleWeatherNotifications() {
            final String google = "com.google.android.googlequicksearchbox";
            try {
                getPackageManager().getPackageInfo(google, 0);
            } catch (PackageManager.NameNotFoundException e) {
                return ""; /* sem Google: a interface mostra o manual */
            }
            runOnUiThread(() -> abrirGoogleEtapa(0));
            return "ok";
        }
        /** Tutorial guiado: notificações do ChuvaAí estão ligadas? */
        @JavascriptInterface public boolean notificationsEnabled() {
            return Updater.notificacoesLigadas(MainActivity.this);
        }

        /** Abre direto a tela certa: permissão ou ajustes de notificação. */
        @JavascriptInterface public void requestNotifications() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(
                            new String[]{Manifest.permission.POST_NOTIFICATIONS}, 8);
                    return;
                }
                android.content.Intent lista = new android.content.Intent(
                        android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,
                                getPackageName());
                if (tentarAbrir(lista)) return;
                android.content.Intent detalhes = new android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + getPackageName()));
                if (tentarAbrir(detalhes)) {
                    avisoCurto("Toque em Notificações e ligue as do ChuvaAí.");
                    return;
                }
                avisoCurto("Abra Configurações > Apps > ChuvaAí > "
                        + "Notificações e ligue.");
            });
        }
        /** Compartilhar no WhatsApp de verdade (intent nativo). */
        @JavascriptInterface public boolean shareWhatsApp(String texto) {
            return compartilharTexto(texto, true);
        }

        /** Compartilhar geral (log de erros, etc.). */
        @JavascriptInterface public boolean shareText(String texto) {
            return compartilharTexto(texto, false);
        }

        /** Copiar texto pra área de transferência do Android. */
        @JavascriptInterface public boolean copyText(String texto) {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("ChuvaAí", texto));
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface public boolean batteryRestricted() {
            return !Battery.isUnrestricted(MainActivity.this);
        }

        @JavascriptInterface public void requestBattery() {
            runOnUiThread(() -> Battery.requestUnrestricted(MainActivity.this));
        }
    }
}
