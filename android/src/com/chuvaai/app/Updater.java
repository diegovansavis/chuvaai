package com.chuvaai.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Atualização do ChuvaAí.
 *
 * Diego não quer ficar abrindo o app pra descobrir versão nova: a
 * conferência roda em segundo plano (alarme a cada 15 min, vigia de chuva,
 * widget e ao ligar o celular) e, achando versão nova no version.json
 * da Cloudflare dele, mostra notificação FIXA com ação "Atualizar".
 * Android/HyperOS novos deixam dispensar até notificação ongoing,
 * então o aviso é republicado na hora se for deslizado (deleteIntent)
 * e em toda conferência periódica, até a versão nova estar instalada.
 * Só some de vez ao atualizar. Ideia de Diego (25/12/2026): redisparar
 * o aviso a cada 1 minuto enquanto houver versão nova não instalada —
 * se dispensar deslizando, em até 1 minuto ele volta (o deleteIntent
 * traz na hora quando o sistema avisa; o ciclo de 1 min cobre quando
 * o HyperOS não avisa). Já na tela, não empilha nem repete o som.
 * Um toque de som só na primeira vez por versão; depois fica quieta.
 *
 * O Android SEMPRE pede a confirmação do usuário para instalar fora da
 * Play Store — não existe instalação silenciosa, e este código não
 * tenta contornar isso. Tocar em Atualizar baixa o APK e abre o
 * instalador do Android.
 */
public final class Updater {
    private Updater() {}

    // Canal novo (v2): o canal antigo nasceu com importância padrão e o
    // Android não deixa o app subir a importância de canal já criado.
    static final String CANAL = "atualizacao_v2";
    static final int NOTIF_ID = 43;
    private static final long INTERVALO_BG_MS = 15 * 60 * 1000L;
    private static final long TRAVA_BG_MS = 5 * 60 * 1000L;
    private static final long TRAVA_FALHA_MS = 2 * 60 * 1000L;
    public static final String EXTRA_ATUALIZAR = "chuvaai_atualizar";
    private static volatile boolean baixando = false;
    public static final String EXTRA_APK_URL = "chuvaai_apk_url";
    public static final String EXTRA_CODE = "chuvaai_update_code";
    public static final String EXTRA_VERSION_NAME = "chuvaai_version_name";
    // Depois de tocar em Atualizar, não republicar por um tempo: a pessoa
    // está baixando/instalando. Se cancelar a instalação, o aviso volta
    // sozinho depois dessa folga (ninguém fica desatualizado).
    // Folga curta depois de tocar em Atualizar: pausa enquanto baixa/
    // instala; se a pessoa cancelar, o ciclo de 1 min traz o aviso de
    // volta logo (antes eram 10 min e parecia que tinha sumido).
    private static final long FOLGA_APOS_TOCAR_MS = 2 * 60 * 1000L;
    static final long INTERVALO_REDISPARO_MS = 60 * 1000L;
    public static final String EXTRA_REDISPARO = "chuvaai_redisparo";

    /**
     * Agenda a próxima conferência em segundo plano (15 min).
     * Alarme único encadeado com setAndAllowWhileIdle: o repetido
     * inexato era atrasado demais pelo Doze/HyperOS e a notificação
     * não chegava. Este acorda mesmo em repouso (cota do sistema
     * permite) e o receiver agenda o próximo ao disparar.
     */
    public static void agendar(Context ctx) {
        agendarEm(ctx, INTERVALO_BG_MS);
    }

    private static void agendarEm(Context ctx, long daquiMs) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(ctx, UpdateCheckReceiver.class);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 43, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + daquiMs, pi);
        } catch (Exception ignored) {}
    }

    /**
     * Agenda o próximo redisparo do aviso (1 min), só enquanto houver
     * versão nova pendente. Alarme ELAPSED_REALTIME SEM wakeup: não
     * acorda o celular com a tela apagada (dispara ao acordar/acender),
     * e com a tela acesa o vigia em primeiro plano também redispara
     * de minuto em minuto pelo Handler dele, sem estrangulamento.
     */
    public static void agendarRedisparo(Context ctx) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE);
            int code = sp.getInt("update_pendente_code", 0);
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(ctx, UpdateCheckReceiver.class);
            i.putExtra(EXTRA_REDISPARO, true);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 46, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            if (code <= Config.installedVersionCode(ctx)) { am.cancel(pi); return; }
            long espera = INTERVALO_REDISPARO_MS;
            long tocou = sp.getLong("update_tocou_ms", 0);
            if (tocou > 0) { // pausa do baixar/instalar: acorda no fim da folga
                long falta = tocou + FOLGA_APOS_TOCAR_MS - System.currentTimeMillis();
                if (falta > espera) espera = falta;
            }
            am.set(AlarmManager.ELAPSED_REALTIME,
                    SystemClock.elapsedRealtime() + espera, pi);
        } catch (Exception ignored) {}
    }

    /** Ciclo de 1 minuto: republica se dispensado e agenda o próximo. */
    public static void tickRedisparo(Context ctx) {
        republicarSePendente(ctx);
        agendarRedisparo(ctx);
    }

    /** Conferência ao abrir o app: diálogo + notificação fixa se houver nova. */
    public static void check(Activity activity) {
        if (baixando) return;
        new Thread(() -> {
            try {
                JSONObject remote = fetchJson(activity);
                int remoteCode = remote.optInt("versionCode", 0);
                String apkUrl = remote.optString("apkUrl", "");
                String notes = remote.optString("notes", "");
                String versionName = remote.optString("versionName", "");
                if (remoteCode <= Config.installedVersionCode(activity) || apkUrl.isEmpty()) {
                    limparNotificacao(activity);
                    return;
                }
                mostrarNotificacao(activity, remoteCode, versionName, apkUrl);
                boolean avisosOff = !notificacoesLigadas(activity);
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()) return;
                    AlertDialog.Builder dlg = new AlertDialog.Builder(activity)
                            .setTitle("Atualização do ChuvaAí")
                            .setMessage("Tem versão nova do aplicativo"
                                    + (versionName.isEmpty() ? "" : " (" + versionName + ")") + "."
                                    + (notes.isEmpty() ? "" : "\n\n" + notes)
                                    + "\n\nBaixar e instalar agora? O Android vai pedir sua confirmação."
                                    + (avisosOff ? "\n\n⚠️ As notificações do ChuvaAí estão desligadas, "
                                            + "por isso o aviso de versão nova não aparece. "
                                            + "Toque em Permitir avisos pra ligar." : ""))
                            .setPositiveButton("Atualizar", (d, w) -> {
                                ocultarParaAtualizar(activity);
                                downloadAndInstall(activity, apkUrl);
                            })
                            .setNegativeButton("Depois", null);
                    if (avisosOff) dlg.setNeutralButton("Permitir avisos", (d, w) -> {
                        try {
                            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
                            activity.startActivity(i);
                        } catch (Exception ignored) {}
                    });
                    dlg.show();
                });
            } catch (Exception ignored) {
                // Sem internet ou version.json indisponível: segue normal.
            }
        }).start();
    }

    /**
     * Conferência em segundo plano, com trava curta de 15 min só pra
     * não repetir rede à toa (a trava antiga de 6h atrasava a
     * notificação por horas). Chamado pelo alarme (15 min), vigia de
     * chuva, widget (30 min), boot e logo após atualizar o app
     * (esses forçam, sem trava).
     */
    public static void checkBackground(Context ctx, boolean forcar) {
        checkBackground(ctx, forcar, null);
    }

    /**
     * aoTerminar roda no fim (receivers usam com goAsync pra o processo
     * não ser morto pelo HyperOS antes da conferência terminar).
     * A trava só é marcada DEPOIS de conferir com sucesso: antes ela
     * era marcada antes da rede e uma falha bloqueava por 15 min.
     */
    public static void checkBackground(Context ctx, boolean forcar, Runnable aoTerminar) {
        SharedPreferences sp = ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE);
        long agora = System.currentTimeMillis();
        if (!forcar && agora - sp.getLong("update_ultima_checagem_ms", 0) < TRAVA_BG_MS) {
            // Sem rede, mas se a pessoa dispensou o aviso ele volta já:
            // o HyperOS/Android novo deixa deslizar notificação ongoing.
            republicarSePendente(ctx);
            if (aoTerminar != null) aoTerminar.run();
            return;
        }
        new Thread(() -> {
            try {
                JSONObject remote = fetchJson(ctx);
                sp.edit().putLong("update_ultima_checagem_ms",
                        System.currentTimeMillis()).apply();
                int remoteCode = remote.optInt("versionCode", 0);
                String apkUrl = remote.optString("apkUrl", "");
                String versionName = remote.optString("versionName", "");
                if (remoteCode <= Config.installedVersionCode(ctx) || apkUrl.isEmpty()) {
                    limparNotificacao(ctx);
                } else if (!tocouAtualizarRecente(ctx)) {
                    mostrarNotificacao(ctx, remoteCode, versionName, apkUrl);
                } else {
                    agendarRedisparo(ctx); // volta sozinho ao fim da folga
                }
            } catch (Exception ignored) {
                // Sem rede: libera nova tentativa em 2 min, sem inventar.
                sp.edit().putLong("update_ultima_checagem_ms",
                        System.currentTimeMillis() - TRAVA_BG_MS + TRAVA_FALHA_MS).apply();
                republicarSePendente(ctx);
            } finally {
                if (aoTerminar != null) aoTerminar.run();
            }
        }).start();
    }

    /** Notificação fixa: fica até tocar em Atualizar ou já estar atualizado. */
    private static void mostrarNotificacao(Context ctx, int remoteCode,
                                           String versionName, String apkUrl) {
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel canal = new NotificationChannel(
                    CANAL, "Atualização do aplicativo",
                    NotificationManager.IMPORTANCE_HIGH);
            canal.setDescription("Avisa quando tem versão nova do ChuvaAí pra instalar.");
            canal.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(canal);
        }
        SharedPreferences sp = ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE);
        boolean jaAvisou = sp.getInt("update_notificado_code", 0) == remoteCode;
        // Guarda a atualização pendente: se o aviso for dispensado
        // deslizando, ele é republicado na hora (deleteIntent) e nas
        // conferências periódicas, até a versão nova estar instalada.
        sp.edit().putInt("update_notificado_code", remoteCode)
                .putInt("update_pendente_code", remoteCode)
                .putString("update_pendente_name", versionName)
                .putString("update_pendente_url", apkUrl).apply();

        Intent abrir = new Intent(ctx, MainActivity.class);
        abrir.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        abrir.putExtra(EXTRA_ATUALIZAR, true);
        abrir.putExtra(EXTRA_APK_URL, apkUrl);
        PendingIntent pi = PendingIntent.getActivity(ctx, 44, abrir,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Android/HyperOS novos permitem dispensar até notificação
        // ongoing. O deleteIntent avisa o app na hora e o aviso volta,
        // quieto (sem som de novo), até tocar em Atualizar.
        Intent dispensou = new Intent(ctx, UpdateDismissReceiver.class);
        dispensou.putExtra(EXTRA_CODE, remoteCode);
        dispensou.putExtra(EXTRA_VERSION_NAME, versionName);
        dispensou.putExtra(EXTRA_APK_URL, apkUrl);
        PendingIntent piDispensou = PendingIntent.getBroadcast(ctx, 45, dispensou,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String texto = "Toque em Atualizar pra instalar"
                + (versionName.isEmpty() ? "" : " a versão " + versionName) + ".";
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CANAL)
                : new Notification.Builder(ctx);
        b.setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("🌦️ Nova versão do ChuvaAí disponível")
                .setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto))
                .setContentIntent(pi)
                .setDeleteIntent(piDispensou)
                .setOngoing(true)
                .setAutoCancel(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_STATUS)
                .setPriority(Notification.PRIORITY_HIGH)
                .setOnlyAlertOnce(jaAvisou)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.stat_sys_download, "Atualizar", pi).build());
        nm.notify(NOTIF_ID, b.build());
        sp.edit().putLong("update_ultimo_disparo_ms", System.currentTimeMillis()).apply();
        agendarRedisparo(ctx); // ciclo de 1 min enquanto não atualizar
    }

    /** Notificação desligada = aviso de versão nova nunca aparece. */
    public static boolean notificacoesLigadas(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm != null && nm.areNotificationsEnabled();
        } catch (Exception e) {
            return true;
        }
    }

    /** Sem versão nova (ou já instalada): some de vez e não volta. */
    public static void limparNotificacao(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
            ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE).edit()
                    .remove("update_notificado_code")
                    .remove("update_pendente_code")
                    .remove("update_pendente_name")
                    .remove("update_pendente_url")
                    .remove("update_tocou_ms").apply();
            agendarRedisparo(ctx); // sem pendência: cancela o ciclo
        } catch (Exception ignored) {}
    }

    /**
     * Tocou em Atualizar: esconde o aviso enquanto baixa/instala, mas
     * mantém a pendência guardada. Se a instalação for cancelada, o
     * aviso volta sozinho depois da folga.
     */
    private static void ocultarParaAtualizar(Context ctx) {
        try {
            ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE).edit()
                    .putLong("update_tocou_ms", System.currentTimeMillis()).apply();
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
            agendarRedisparo(ctx); // se cancelar a instalação, volta
        } catch (Exception ignored) {}
    }

    private static boolean tocouAtualizarRecente(Context ctx) {
        long tocou = ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE)
                .getLong("update_tocou_ms", 0);
        return tocou > 0 && System.currentTimeMillis() - tocou < FOLGA_APOS_TOCAR_MS;
    }

    private static boolean avisoNaTela(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            for (android.service.notification.StatusBarNotification ativa
                    : nm.getActiveNotifications()) {
                if (ativa.getId() == NOTIF_ID) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    /**
     * Se há versão nova pendente e o aviso não está na tela (foi
     * dispensado deslizando), republica quieto, sem rede e sem som.
     * Chamado pelo deleteIntent e por toda conferência periódica
     * (alarme, widget, vigia, tick da animação).
     */
    public static void republicarSePendente(Context ctx) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE);
            int code = sp.getInt("update_pendente_code", 0);
            String url = sp.getString("update_pendente_url", "");
            if (code <= Config.installedVersionCode(ctx) || url == null || url.isEmpty()) {
                if (code > 0) limparNotificacao(ctx);
                return;
            }
            if (tocouAtualizarRecente(ctx) || avisoNaTela(ctx)) {
                agendarRedisparo(ctx); // já na tela: só confere no próximo minuto
                return;
            }
            mostrarNotificacao(ctx, code,
                    sp.getString("update_pendente_name", ""), url);
        } catch (Exception ignored) {}
    }

    /** A pessoa dispensou o aviso deslizando: ele volta na hora. */
    public static void aoDispensar(Context ctx, int code, String versionName, String apkUrl) {
        try {
            if (code <= Config.installedVersionCode(ctx)) {
                limparNotificacao(ctx);
                return;
            }
            // Garante a pendência guardada mesmo se as prefs se perderam.
            ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE).edit()
                    .putInt("update_pendente_code", code)
                    .putString("update_pendente_name", versionName == null ? "" : versionName)
                    .putString("update_pendente_url", apkUrl == null ? "" : apkUrl).apply();
            republicarSePendente(ctx);
        } catch (Exception ignored) {}
    }

    /** Toque na notificação: fecha a notificação e baixa/instala. */
    public static void atualizarAgora(Activity activity, String apkUrl) {
        ocultarParaAtualizar(activity);
        if (apkUrl == null || apkUrl.isEmpty()) {
            check(activity);
            return;
        }
        downloadAndInstall(activity, apkUrl);
    }

    private static JSONObject fetchJson(Context ctx) throws Exception {
        String url = Config.UPDATE_URL + "?t=" + System.currentTimeMillis();
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        conn.setRequestProperty("User-Agent", "ChuvaAi-Android/" + Config.installedVersionName(ctx));
        conn.setRequestProperty("Cache-Control", "no-cache");
        if (conn.getResponseCode() != 200) throw new Exception("HTTP " + conn.getResponseCode());
        try (InputStream in = conn.getInputStream();
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            return new JSONObject(sb.toString());
        } finally {
            conn.disconnect();
        }
    }

    private static void toast(Context ctx, String msg, int duracao) {
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(ctx, msg, duracao).show());
    }

    private static void downloadAndInstall(Context ctx, String apkUrl) {
        baixando = true;
        toast(ctx, "Baixando atualização…", Toast.LENGTH_SHORT);
        new Thread(() -> {
            try {
                File dir = new File(ctx.getCacheDir(), "updates");
                if (!dir.exists()) dir.mkdirs();
                File apk = new File(dir, "ChuvaAi.apk");
                HttpURLConnection conn = (HttpURLConnection) new URL(apkUrl).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setInstanceFollowRedirects(true);
                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(apk)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                } finally {
                    conn.disconnect();
                }
                baixando = false;
                new Handler(Looper.getMainLooper()).post(() -> openInstaller(ctx, apk));
            } catch (Exception e) {
                baixando = false;
                toast(ctx, "Não consegui baixar a atualização. Tenta de novo com internet boa.",
                        Toast.LENGTH_LONG);
                ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE)
                        .edit().remove("update_tocou_ms").apply();
                checkBackground(ctx, true);
            }
        }).start();
    }

    private static void openInstaller(Context ctx, File apk) {
        if (Build.VERSION.SDK_INT >= 26
                && !ctx.getPackageManager().canRequestPackageInstalls()) {
            toast(ctx, "Permita instalar aplicativos por aqui para concluir a atualização.",
                    Toast.LENGTH_LONG);
            Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + ctx.getPackageName()));
            settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(settings);
            ctx.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE)
                    .edit().remove("update_tocou_ms").apply();
            checkBackground(ctx, true);
            return;
        }
        Uri uri = ApkFileProvider.uriForFile(ctx, apk);
        Intent install = new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(uri, "application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(install);
    }
}
