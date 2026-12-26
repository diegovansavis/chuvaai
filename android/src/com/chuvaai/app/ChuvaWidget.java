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
        // Widget na tela = animacao e relogio precisam do vigia de pe,
        // mesmo com o alerta de chuva desligado. Sem isso o desenhinho
        // e os segundos congelavam (relato de Diego, 25/12/2026).
        try { RainWatchService.ligar(context); } catch (Exception ignored) {}
        AnimacaoWidget.agendar(context);
        VigiaWidgetReceiver.agendar(context);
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

    @Override public void onEnabled(Context context) {
        atualizarTodos(context);
    }

    /** Mudou o tamanho do widget: reconstrucao completa na hora. */
    @Override public void onAppWidgetOptionsChanged(Context context,
            AppWidgetManager manager, int id, android.os.Bundle opcoes) {
        super.onAppWidgetOptionsChanged(context, manager, id, opcoes);
        atualizarTodos(context);
    }

    @Override public void onDisabled(Context context) {
        AnimacaoWidget.cancelar(context);
    }

    /** Chamado pelo app ao abrir/trocar de lugar: atualiza todos os widgets. */
    public static void atualizarTodos(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, ChuvaWidget.class));
        if (ids.length == 0) return;
        try { RainWatchService.ligar(context); } catch (Exception ignored) {}
        AnimacaoWidget.agendar(context);
        VigiaWidgetReceiver.agendar(context);
        // Reconstrucao completa imediata com o ultimo conteudo
        // guardado: e isso que troca o layout velho pelo novo logo
        // apos atualizar o app, sem esperar a rede e sem remover
        // o widget da tela. Depois a rede refresca os numeros.
        try {
            RemoteViews imediatas = montarDoCache(context);
            for (int id : ids) manager.updateAppWidget(id, imediatas);
        } catch (Exception ignored) {}
        new Thread(() -> {
            RemoteViews views = montar(context);
            for (int id : ids) manager.updateAppWidget(id, views);
        }).start();
    }

    /**
     * Reconstrucao COMPLETA de todos os widgets com o cache, sem
     * rede. E a limpeza do rastro: o redesenho parcial sobre fundo
     * transparente deixava digito fantasma do relogio e rastro do
     * desenhinho no launcher do HyperOS (video de Diego, 18h12).
     * Chamado 1x por segundo pelo vigia, junto da virada do relogio.
     */
    public static void reconstruirTodos(Context context) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(
                    new ComponentName(context, ChuvaWidget.class));
            if (ids.length == 0) return;
            RemoteViews views = montarDoCache(context);
            for (int id : ids) manager.updateAppWidget(id, views);
        } catch (Exception ignored) {}
    }

    /** Data de hoje (dia e mês, ex. "26 dez") no espaço entre a
     *  condição do céu e o bairro/cidade (pedido de Diego). */
    public static String dataAgora() {
        return new SimpleDateFormat("dd MMM", Locale.forLanguageTag("pt-BR"))
                .format(new Date()).replace(".", "");
    }

    /** Relógio do widget: HH:MM:SS em 24h, contando os segundos. */
    public static String relogioAgora() {
        return new SimpleDateFormat("HH:mm:ss", Locale.forLanguageTag("pt-BR"))
                .format(new Date());
    }

    private static RemoteViews montar(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_chuva_data);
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
        views.setTextViewText(R.id.widget_local, localCurto(local));
        views.setTextViewText(R.id.widget_data, dataAgora());
        // Sem bairro no texto guardado (ex.: reinstalou e o lugar
        // voltou pra cidade padrao): busca o bairro das coordenadas
        // guardadas e guarda, pra linha voltar "Bairro - Cidade".
        if (!local.contains("\u2014") && !local.contains(" \u00b7 ")) {
            /* Sem bairro e coordenadas padrao (reinstalou): se a
               localizacao ja esta liberada, usa a ultima conhecida
               do aparelho pra achar o bairro sem abrir o app. */
            if (Math.abs(lat - -23.42528) < 0.0005
                    && Math.abs(lon - -51.93861) < 0.0005) {
                double[] ultima = ultimaLocalizacao(context);
                if (ultima != null) { lat = ultima[0]; lon = ultima[1]; }
            }
            String comBairro = bairroDasCoordenadas(lat, lon);
            if (comBairro != null) {
                sp.edit().putString("widget_local", comBairro)
                        .putLong("widget_lat", Double.doubleToLongBits(lat))
                        .putLong("widget_lon", Double.doubleToLongBits(lon)).apply();
                views.setTextViewText(R.id.widget_local, localCurto(comBairro));
            }
        }
        aplicarCache(context, sp, views);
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
            aplicarQuadros(views, codigo, dia);
            views.setTextViewText(R.id.widget_temp,
                    Math.round(atual.optDouble("temperature_2m", 0)) + "°");
            views.setTextViewText(R.id.widget_condicao, texto(codigo, dia));
            views.setTextViewText(R.id.widget_veredito, veredito(d, atual));
            String hora = new SimpleDateFormat("HH:mm", Locale.forLanguageTag("pt-BR"))
                    .format(new Date());
            double uv = uvDeHoje(d, atual);
            boolean solForte = dia && uv >= 6
                    && atual.optDouble("precipitation", 0) <= 0 && !ehChuva(codigo) && codigo != 3;
            String linhaHora = hora
                    + (solForte ? " · ☀️ UV " + Math.round(uv) + " protetor!"
                                : " · ChuvaAí");
            views.setTextViewText(R.id.widget_hora, linhaHora);
            sp.edit()
                    .putString("widget_cache_temp",
                            Math.round(atual.optDouble("temperature_2m", 0)) + "°")
                    .putString("widget_cache_condicao", texto(codigo, dia))
                    .putString("widget_cache_veredito", veredito(d, atual))
                    .putString("widget_cache_hora", linhaHora)
                    .apply();
        } catch (Exception e) {
            if (sp.getString("widget_cache_veredito", null) == null) {
                views.setTextViewText(R.id.widget_veredito,
                        "Sem internet — toque para abrir");
            }
        }
        return views;
    }

    /** Views completas so com o cache: troca o layout na hora. */
    private static RemoteViews montarDoCache(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.widget_chuva_data);
        Intent abrir = new Intent(context, MainActivity.class);
        abrir.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        views.setOnClickPendingIntent(R.id.widget_raiz,
                PendingIntent.getActivity(context, 0, abrir,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE));
        SharedPreferences sp = context.getSharedPreferences(
                Config.PREFS, Context.MODE_PRIVATE);
        boolean transparente = sp.getBoolean("widget_transparente", true);
        views.setInt(R.id.widget_raiz, "setBackgroundResource",
                transparente ? R.drawable.widget_fundo_transparente
                        : R.drawable.widget_fundo);
        views.setTextViewText(R.id.widget_local,
                localCurto(sp.getString("widget_local", "Maringá, PR")));
        views.setTextViewText(R.id.widget_data, dataAgora());
        aplicarCache(context, sp, views);
        return views;
    }

    private static void aplicarCache(Context context,
            SharedPreferences sp, RemoteViews views) {
        int codigo = sp.getInt("widget_codigo", 0);
        boolean dia = sp.getBoolean("widget_dia", true);
        aplicarQuadros(views, codigo, dia);
        String temp = sp.getString("widget_cache_temp", null);
        if (temp != null) views.setTextViewText(R.id.widget_temp, temp);
        String cond = sp.getString("widget_cache_condicao", null);
        if (cond != null) views.setTextViewText(R.id.widget_condicao, cond);
        String ver = sp.getString("widget_cache_veredito", null);
        if (ver != null) views.setTextViewText(R.id.widget_veredito, ver);
        String hora = sp.getString("widget_cache_hora", null);
        if (hora != null) views.setTextViewText(R.id.widget_hora, hora);
    }

    /** 24 quadros no ViewFlipper do launcher a 60 ms (~16,7 fps,
     *  o mais rapido que o launcher sustenta sem travar; anima sem
     *  o app e pausa com a tela apagada). Pedido de Diego 18h31. */
    private static void aplicarQuadros(RemoteViews views, int codigo, boolean dia) {
        int[] ids = {R.id.widget_frame0, R.id.widget_frame1, R.id.widget_frame2, R.id.widget_frame3,
                R.id.widget_frame4, R.id.widget_frame5, R.id.widget_frame6, R.id.widget_frame7,
                R.id.widget_frame8, R.id.widget_frame9, R.id.widget_frame10, R.id.widget_frame11,
                R.id.widget_frame12, R.id.widget_frame13, R.id.widget_frame14, R.id.widget_frame15,
                R.id.widget_frame16, R.id.widget_frame17, R.id.widget_frame18, R.id.widget_frame19,
                R.id.widget_frame20, R.id.widget_frame21, R.id.widget_frame22, R.id.widget_frame23};
        for (int i = 0; i < ids.length; i++) {
            views.setImageViewBitmap(ids[i],
                    AnimacaoWidget.desenhar(codigo, dia, i));
        }
    }

    private static String veredito(JSONObject d, JSONObject atual) throws Exception {
        boolean chovendo = atual.optDouble("precipitation", 0) > 0
                || ehChuva(atual.optInt("weather_code", 0));
        if (chovendo) return "🌧️ Chovendo agora!";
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
                        ? "⛈️ Tempestade às " + hora + "!"
                        : "🌦️ Chuva às " + hora;
            }
        }
        return chanceMax >= 30
                ? "🌤️ Talvez chova (" + chanceMax + "%)"
                : "☀️ Sem chuva por enquanto";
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

    /** Condicao curta, pra caber sem cortar no widget. */
    private static String texto(int c, boolean dia) {
        if (c == 0) return dia ? "Céu limpo" : "Noite limpa";
        if (c == 1) return "Quase limpo";
        if (c == 2) return dia ? "Sol e nuvens" : "Lua e nuvens";
        if (c == 3) return "Nublado";
        if (c == 45 || c == 48) return "Neblina";
        if (c >= 51 && c <= 57) return "Garoa";
        if (c >= 61 && c <= 67) return "Chuva";
        if (c >= 80 && c <= 82) return "Pancadas";
        if (c >= 95) return "Tempestade";
        return "Tempo variável";
    }

    /** So bairro e cidade no widget; rua longa espremia tudo. */
    static String localCurto(String local) {
        if (local == null || local.trim().isEmpty()) return "Minha localização";
        String[] partes = local.split("\\s*[\u2014\u2013-]\\s*");
        String ultimo = partes[partes.length - 1].replaceAll(",\\s*[A-Z]{2}$", "").trim();
        if (partes.length >= 2) {
            String bairro = partes[partes.length - 2].trim();
            if (!bairro.isEmpty() && bairro.length() <= 30) return bairro + " \u00b7 " + ultimo;
            return ultimo;
        }
        return local.replaceAll(",\\s*[A-Z]{2}$", "").trim();
    }


    /** Bairro/cidade das coordenadas via Nominatim; null se nao achar
     *  ou se forem as coordenadas padrao do centro de Maringa. */
    private static String bairroDasCoordenadas(double lat, double lon) {
        if (Math.abs(lat - -23.42528) < 0.0005
                && Math.abs(lon - -51.93861) < 0.0005) return null;
        try {
            String url = "https://nominatim.openstreetmap.org/reverse?lat=" + lat
                    + "&lon=" + lon + "&format=jsonv2&zoom=18&addressdetails=1";
            JSONObject a = new JSONObject(baixar(url)).optJSONObject("address");
            if (a == null) return null;
            String bairro = a.optString("suburb",
                    a.optString("neighbourhood", a.optString("quarter", "")));
            String cidade = a.optString("city",
                    a.optString("town", a.optString("village",
                            a.optString("municipality", ""))));
            if (bairro.isEmpty() || cidade.isEmpty()) return null;
            return bairro + " \u2014 " + cidade;
        } catch (Exception e) {
            return null;
        }
    }


    /** Ultima localizacao conhecida, se a permissao estiver liberada. */
    private static double[] ultimaLocalizacao(Context context) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 23
                    && context.checkSelfPermission(
                            android.Manifest.permission.ACCESS_FINE_LOCATION)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED
                    && context.checkSelfPermission(
                            android.Manifest.permission.ACCESS_COARSE_LOCATION)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED)
                return null;
            android.location.LocationManager lm =
                    (android.location.LocationManager) context.getSystemService(
                            Context.LOCATION_SERVICE);
            if (lm == null) return null;
            android.location.Location melhor = null;
            String[] provs = {android.location.LocationManager.GPS_PROVIDER,
                    android.location.LocationManager.NETWORK_PROVIDER,
                    android.location.LocationManager.PASSIVE_PROVIDER};
            for (String prov : provs) {
                try {
                    android.location.Location l = lm.getLastKnownLocation(prov);
                    if (l != null && (melhor == null || l.getTime() > melhor.getTime()))
                        melhor = l;
                } catch (Exception ignored) {}
            }
            if (melhor == null) return null;
            return new double[]{melhor.getLatitude(), melhor.getLongitude()};
        } catch (Exception e) { return null; }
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
