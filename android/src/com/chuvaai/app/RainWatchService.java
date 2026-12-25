package com.chuvaai.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Vigia de chuva: a cada 10 minutos consulta o Open-Meteo (grátis, sem
 * chave) e avisa se a chuva começar nos próximos ~20 minutos onde a pessoa
 * está. Não repete o mesmo alerta: cada início de chuva avisa uma vez só,
 * com trava de 2 horas entre alertas.
 */
public class RainWatchService extends Service {
    private static final String CANAL_VIGIA = "vigia-chuva";
    private static final String CANAL_ALERTA = "alerta-chuva";
    private static final long INTERVALO_MS = 10 * 60 * 1000L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    // Animação do widget roda aqui dentro: alarme de 250 ms é
    // estrangulado pelo Android/HyperOS (setAndAllowWhileIdle tem cota
    // e é agrupado), e o desenhinho mal mudava de um segundo pro outro
    // no POCO. No serviço em primeiro plano o Handler mantém 4 quadros
    // por segundo de verdade com a tela acesa; tela apagada, não desenha.
    static volatile long ultimoQuadroMs = 0;
    private int quadro = 0;
    private final Runnable animacao = new Runnable() {
        @Override public void run() {
            desenharQuadro();
            handler.postDelayed(this, 250);
        }
    };

    private void desenharQuadro() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) return; // tela apagada: nada
            AppWidgetManager manager = AppWidgetManager.getInstance(this);
            int[] ids = manager.getAppWidgetIds(new ComponentName(this, ChuvaWidget.class));
            if (ids.length == 0) return;
            SharedPreferences sp = getSharedPreferences(Config.PREFS, MODE_PRIVATE);
            int codigo = sp.getInt("widget_codigo", 0);
            boolean dia = sp.getBoolean("widget_dia", true);
            quadro = (quadro + 1) % 8;
            RemoteViews views = new RemoteViews(getPackageName(), R.layout.widget_chuva);
            views.setImageViewBitmap(R.id.widget_anim,
                    AnimacaoWidget.desenhar(codigo, dia, quadro));
            // Relógio com segundos contando (pedido de Diego): mesmo
            // redesenho parcial do desenhinho, só com a tela acesa.
            views.setTextViewText(R.id.widget_relogio, ChuvaWidget.relogioAgora());
            for (int id : ids) manager.partiallyUpdateAppWidget(id, views);
            ultimoQuadroMs = System.currentTimeMillis();
            // 1x por ciclo (2 s): republica aviso de update dispensado.
            if (quadro == 0) Updater.checkBackground(this, false);
        } catch (Exception ignored) {}
    }
    // Redisparo do aviso de atualização a cada 1 minuto (ideia de
    // Diego): no serviço em primeiro plano o Handler não é
    // estrangulado pelo HyperOS. Tela apagada não republica nem
    // acorda o celular — ao acender, o próximo minuto traz o aviso
    // (e o deleteIntent/alarme sem wakeup reforçam).
    private final Runnable redisparoUpdate = new Runnable() {
        @Override public void run() {
            try {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm == null || pm.isInteractive()) Updater.tickRedisparo(RainWatchService.this);
            } catch (Exception ignored) {}
            handler.postDelayed(this, Updater.INTERVALO_REDISPARO_MS);
        }
    };
    private final Runnable ronda = new Runnable() {
        @Override public void run() {
            new Thread(RainWatchService.this::conferir).start();
            handler.postDelayed(this, INTERVALO_MS);
        }
    };

    public static void ligar(Context c) {
        Intent i = new Intent(c, RainWatchService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void desligar(Context c) {
        c.stopService(new Intent(c, RainWatchService.class));
    }

    @Override public void onCreate() {
        super.onCreate();
        criarCanais();
        startForeground(41, notificacaoVigia());
        handler.post(ronda);
        handler.post(animacao);
        handler.postDelayed(redisparoUpdate, Updater.INTERVALO_REDISPARO_MS);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(ronda);
        handler.removeCallbacks(animacao);
        handler.removeCallbacks(redisparoUpdate);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private void criarCanais() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel vigia = new NotificationChannel(
                CANAL_VIGIA, "Vigia de chuva", NotificationManager.IMPORTANCE_LOW);
        vigia.setDescription("Mostra que o ChuvaAí está vigiando o céu.");
        nm.createNotificationChannel(vigia);
        NotificationChannel alerta = new NotificationChannel(
                CANAL_ALERTA, "Alerta de chuva chegando", NotificationManager.IMPORTANCE_HIGH);
        alerta.setDescription("Avisa minutos antes de a chuva começar.");
        alerta.enableVibration(true);
        nm.createNotificationChannel(alerta);
    }

    private PendingIntent abrirApp() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification notificacaoVigia() {
        SharedPreferences sp = getSharedPreferences(Config.PREFS, MODE_PRIVATE);
        String cidade = sp.getString("cidade", "Maringá, PR");
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CANAL_VIGIA)
                : new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("🌦️ ChuvaAí vigiando o céu")
                .setContentText("Aviso antes de chover em " + cidade)
                .setContentIntent(abrirApp())
                .setOngoing(true)
                .build();
    }

    private void conferir() {
        // Junto da ronda da chuva: versão nova? (trava curta de 15 min no Updater)
        Updater.checkBackground(this, false);
        SharedPreferences sp = getSharedPreferences(Config.PREFS, MODE_PRIVATE);
        if (!sp.getBoolean("alerta_ligado", false)) { stopSelf(); return; }
        double lat = Double.longBitsToDouble(sp.getLong("lat", Double.doubleToLongBits(-23.42528)));
        double lon = Double.longBitsToDouble(sp.getLong("lon", Double.doubleToLongBits(-51.93861)));
        try {
            String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat
                    + "&longitude=" + lon
                    + "&current=precipitation,weather_code"
                    + "&minutely_15=precipitation,precipitation_probability,weather_code"
                    + "&timezone=auto&forecast_days=2";
            JSONObject d = new JSONObject(baixar(url));
            JSONObject atual = d.getJSONObject("current");
            String agoraIso = atual.getString("time");
            long agora = parseIso(agoraIso);
            boolean chovendo = atual.optDouble("precipitation", 0) > 0
                    || ehChuva(atual.optInt("weather_code", 0));
            JSONObject m = d.getJSONObject("minutely_15");
            JSONArray tempos = m.getJSONArray("time");
            JSONArray mm = m.getJSONArray("precipitation");
            JSONArray chance = m.getJSONArray("precipitation_probability");
            JSONArray codigos = m.getJSONArray("weather_code");
            for (int i = 0; i < tempos.length(); i++) {
                long t = parseIso(tempos.getString(i));
                long faltaMin = (t - agora) / 60000L;
                if (faltaMin < 0 || faltaMin > 20) continue;
                boolean vemChuva = mm.optDouble(i, 0) >= 0.1
                        || (chance.optInt(i, 0) >= 60 && ehChuva(codigos.optInt(i, 0)));
                if (!vemChuva || chovendo) continue;
                avisar(sp, tempos.getString(i), ehTempestade(codigos.optInt(i, 0)),
                        mm.optDouble(i, 0), chance.optInt(i, 0));
                return;
            }
        } catch (Exception e) {
            // Sem rede ou fonte fora: tenta de novo na próxima ronda, sem inventar.
        }
    }

    private void avisar(SharedPreferences sp, String inicioIso, boolean tempestade,
                        double mm, int chance) {
        long ultimo = sp.getLong("ultimo_alerta_ms", 0);
        String ultimoInicio = sp.getString("ultimo_alerta_inicio", "");
        if (inicioIso.equals(ultimoInicio)) return;
        if (System.currentTimeMillis() - ultimo < 2 * 3600 * 1000L) return;
        sp.edit().putLong("ultimo_alerta_ms", System.currentTimeMillis())
                .putString("ultimo_alerta_inicio", inicioIso).apply();
        String hora = inicioIso.length() >= 16 ? inicioIso.substring(11, 16) : "";
        String cidade = sp.getString("cidade", "sua cidade");
        String titulo = tempestade ? "⛈️ Tempestade chegando!" : "🌧️ Chuva chegando!";
        String texto = "Deve começar por volta das " + hora + " em " + cidade
                + " (chance de " + chance + "%). Pega o guarda-chuva!";
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CANAL_ALERTA)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto))
                .setContentIntent(abrirApp())
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH);
        if (sp.getBoolean("alerta_som", true)) {
            Uri som = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            b.setSound(som).setVibrate(new long[]{0, 350, 150, 350});
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(42, b.build());
    }

    private static boolean ehChuva(int c) {
        return c == 51 || c == 53 || c == 55 || c == 56 || c == 57
                || c == 61 || c == 63 || c == 65 || c == 66 || c == 67
                || c == 80 || c == 81 || c == 82 || c == 95 || c == 96 || c == 99;
    }

    private static boolean ehTempestade(int c) { return c == 95 || c == 96 || c == 99; }

    private static long parseIso(String iso) throws Exception {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("America/Sao_Paulo"));
        Date d = f.parse(iso);
        return d != null ? d.getTime() : 0;
    }

    private static String baixar(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setRequestProperty("User-Agent", "ChuvaAi-Android");
        try (InputStream in = conn.getInputStream();
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String linha;
            while ((linha = r.readLine()) != null) sb.append(linha);
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }
}
