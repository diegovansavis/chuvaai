package com.chuvaai.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
 * Widget de tela inicial do ChuvaAí: temperatura grande, condição,
 * rua/bairro onde a pessoa está e o veredito de chuva.
 * Atualiza a cada 30 min (updatePeriodMillis) e ao abrir o app.
 */
public class ChuvaWidget extends AppWidgetProvider {

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        // Junto do ciclo do widget (30 min): tem versão nova do app?
        Updater.checkBackground(context, false);
        // O vigia em primeiro plano é quem anima o widget rápido;
        // se o alerta está ligado, garante ele de pé.
        try {
            if (context.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE)
                    .getBoolean("alerta_ligado", false)) RainWatchService.ligar(context);
        } catch (Exception ignored) {}
        AnimacaoWidget.agendar(context);
        final PendingResult resultado = goAsync();
        new Thread(() -> {
            try {
                RemoteViews views = montar(context);
                for (int id : ids) manager.updateAppWidget(id, views);
            } finally {
                resultado.finish();
            }
        }).start();
    }

    @Override public void onDisabled(Context context) {
        AnimacaoWidget.cancelar(context);
    }

    /** Chamado pelo app ao abrir/trocar de lugar: atualiza todos os widgets. */
    public static void atualizarTodos(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, ChuvaWidget.class));
        if (ids.length == 0) return;
        AnimacaoWidget.agendar(context);
        new Thread(() -> {
            RemoteViews views = montar(context);
            for (int id : ids) manager.updateAppWidget(id, views);
        }).start();
    }

    /** Relógio do widget: HH:MM:SS em 24h, contando os segundos. */
    public static String relogioAgora() {
        return new SimpleDateFormat("HH:mm:ss", Locale.forLanguageTag("pt-BR"))
                .format(new Date());
    }

    /** Data de hoje: dia e mês abreviado, ex. "26 dez". */
    public static String dataAgora() {
        return new SimpleDateFormat("dd MMM", new Locale("pt", "BR"))
                .format(new Date());
    }

    private static RemoteViews montar(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_chuva);
        Intent abrir = new Intent(context, MainActivity.class);
        abrir.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        views.setOnClickPendingIntent(R.id.widget_raiz, PendingIntent.getActivity(
                context, 0, abrir,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        SharedPreferences sp = context.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE);
        // Fundo transparente com borda laranja é o padrão (pedido de Diego);
        // escuro com borda só se a pessoa desligar a opção no app.
        boolean transparente = sp.getBoolean("widget_transparente", true);
        views.setInt(R.id.widget_raiz, "setBackgroundResource",
                transparente ? R.drawable.widget_fundo_transparente
                        : R.drawable.widget_fundo);
        double lat = Double.longBitsToDouble(sp.getLong("widget_lat",
                Double.doubleToLongBits(-23.42528)));
        double lon = Double.longBitsToDouble(sp.getLong("widget_lon",
                Double.doubleToLongBits(-51.93861)));
        String local = sp.getString("widget_local", "Maringá, PR");
        views.setTextViewText(R.id.widget_local, local);
        views.setTextViewText(R.id.widget_relogio, relogioAgora());
        try {
            String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat
                    + "&longitude=" + lon
                    + "&current=temperature_2m,precipitation,weather_code,is_day"
                    + "&minutely_15=precipitation,precipitation_probability,weather_code"
                    + "&hourly=uv_index"
                    + "&timezone=auto&forecast_days=2";
            JSONObject d = new JSONObject(baixar(url));
            JSONObject atual = d.getJSONObject("current");
            int codigo = atual.optInt("weather_code", 0);
            boolean dia = atual.optInt("is_day", 1) == 1;
            sp.edit().putInt("widget_codigo", codigo).putBoolean("widget_dia", dia).apply();
            views.setImageViewBitmap(R.id.widget_anim,
                    AnimacaoWidget.desenhar(codigo, dia, 0));
            views.setTextViewText(R.id.widget_temp,
                    Math.round(atual.optDouble("temperature_2m", 0)) + "°");
            views.setTextViewText(R.id.widget_condicao, icone(codigo) + " " + texto(codigo));
            views.setTextViewText(R.id.widget_data, dataAgora());
            views.setTextViewText(R.id.widget_veredito, veredito(d, atual));
            String hora = new SimpleDateFormat("HH:mm", Locale.forLanguageTag("pt-BR"))
                    .format(new Date());
            double uv = uvDeHoje(d, atual);
            boolean solForte = dia && uv >= 6
                    && atual.optDouble("precipitation", 0) <= 0 && !ehChuva(codigo) && codigo != 3;
            views.setTextViewText(R.id.widget_hora, "Atualizado às " + hora
                    + (solForte ? " · ☀️ UV " + Math.round(uv) + " — protetor!"
                                : " · ChuvaAí"));
        } catch (Exception e) {
            views.setTextViewText(R.id.widget_veredito, "Sem internet — toque para abrir");
        }
        return views;
    }

    private static String veredito(JSONObject d, JSONObject atual) throws Exception {
        boolean chovendo = atual.optDouble("precipitation", 0) > 0
                || ehChuva(atual.optInt("weather_code", 0));
        if (chovendo) return "🌧️ Chovendo agora — guarda-chuva!";
        long agora = parseIso(atual.getString("time"));
        JSONObject m = d.getJSONObject("minutely_15");
        JSONArray tempos = m.getJSONArray("time");
        JSONArray mm = m.getJSONArray("precipitation");
        JSONArray chance = m.getJSONArray("precipitation_probability");
        JSONArray codigos = m.getJSONArray("weather_code");
        int chanceMax = 0;
        for (int i = 0; i < tempos.length(); i++) {
            long t = parseIso(tempos.getString(i));
            if (t < agora || t > agora + 3 * 3600 * 1000L) continue;
            chanceMax = Math.max(chanceMax, chance.optInt(i, 0));
            if (mm.optDouble(i, 0) >= 0.1
                    || (chance.optInt(i, 0) >= 60 && ehChuva(codigos.optInt(i, 0)))) {
                String hora = tempos.getString(i).substring(11, 16);
                return ehTempestade(codigos.optInt(i, 0))
                        ? "⛈️ Tempestade às " + hora + " — atenção!"
                        : "🌦️ Chuva às " + hora + " — levar guarda-chuva";
            }
        }
        return chanceMax >= 30
                ? "🌤️ Talvez chova (" + chanceMax + "%) — guarda-chuva na bolsa"
                : "☀️ Sem chuva nas próximas horas";
    }

    /** Maior UV de hoje daqui pra frente (ou o da hora atual). */
    private static double uvDeHoje(JSONObject d, JSONObject atual) {
        try {
            JSONObject h = d.optJSONObject("hourly");
            if (h == null) return 0;
            JSONArray tempos = h.optJSONArray("time");
            JSONArray uvs = h.optJSONArray("uv_index");
            if (tempos == null || uvs == null) return 0;
            String hoje = atual.getString("time").substring(0, 10);
            long agora = parseIso(atual.getString("time"));
            double maior = 0;
            for (int i = 0; i < tempos.length() && i < uvs.length(); i++) {
                if (!tempos.getString(i).startsWith(hoje)) continue;
                if (parseIso(tempos.getString(i)) < agora - 3600 * 1000L) continue;
                maior = Math.max(maior, uvs.optDouble(i, 0));
            }
            return maior;
        } catch (Exception e) {
            return 0;
        }
    }

    private static boolean ehChuva(int c) {
        return c == 51 || c == 53 || c == 55 || c == 56 || c == 57
                || c == 61 || c == 63 || c == 65 || c == 66 || c == 67
                || c == 80 || c == 81 || c == 82 || c == 95 || c == 96 || c == 99;
    }

    private static boolean ehTempestade(int c) { return c == 95 || c == 96 || c == 99; }

    private static String icone(int c) {
        if (c == 0) return "☀️"; if (c <= 2) return "🌤️"; if (c == 3) return "☁️";
        if (c == 45 || c == 48) return "🌫️";
        if (c >= 51 && c <= 57) return "🌦️";
        if (c >= 61 && c <= 67) return "🌧️";
        if (c >= 80 && c <= 82) return "🌦️";
        if (c >= 95) return "⛈️";
        return "🌡️";
    }

    private static String texto(int c) {
        if (c == 0) return "Céu limpo"; if (c <= 2) return "Parcialmente nublado";
        if (c == 3) return "Nublado"; if (c == 45 || c == 48) return "Neblina";
        if (c >= 51 && c <= 57) return "Garoa";
        if (c >= 61 && c <= 67) return "Chuva";
        if (c >= 80 && c <= 82) return "Pancadas de chuva";
        if (c >= 95) return "Tempestade";
        return "Tempo variável";
    }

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
             BufferedReader r = new BufferedReader(
                     new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String linha;
            while ((linha = r.readLine()) != null) sb.append(linha);
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }
}
