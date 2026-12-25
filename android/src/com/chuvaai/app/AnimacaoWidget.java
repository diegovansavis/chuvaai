package com.chuvaai.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.widget.RemoteViews;

/**
 * Animação do widget em quadros desenhados pelo próprio app:
 * sol com raios girando, nuvem se mexendo, pingos caindo,
 * nuvem escura com raio piscando e lua à noite.
 *
 * Quem anima de verdade é o RainWatchService (serviço em primeiro
 * plano, Handler de 250 ms): alarme nesse ritmo é estrangulado pelo
 * Android/HyperOS e o desenhinho mal mudava no POCO. Este receiver é
 * só reserva pra quando o vigia está desligado — alarme RTC que não
 * acorda o celular, redesenhando só o desenhinho (parcial).
 */
public class AnimacaoWidget extends BroadcastReceiver {

    private static final String ACAO = "com.chuvaai.app.ANIM_TICK";
    private static final long INTERVALO_MS = 250; // 4 quadros por segundo
    private static final int QUADROS = 8; // ciclo de 2 segundos

    @Override public void onReceive(Context context, Intent intent) {
        // Se o vigia (serviço em primeiro plano) está animando, ele manda:
        // este alarme vira só vigia de reserva, conferindo de 5 em 5 s.
        // Alarme de 250 ms é estrangulado pelo HyperOS e a animação
        // ficava lenta de verdade no aparelho.
        if (System.currentTimeMillis() - RainWatchService.ultimoQuadroMs < 2000) {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.setAndAllowWhileIdle(AlarmManager.RTC,
                    System.currentTimeMillis() + 5000, pending(context));
            return;
        }
        // Tela acesa = oportunidade de conferir versão nova sem abrir o
        // app; a trava de 5 min do Updater limita a rede de verdade.
        // Só 1x por ciclo da animação, para não pesar a cada quadro.
        if ((SystemClock.elapsedRealtime() / INTERVALO_MS) % QUADROS == 0) {
            Updater.checkBackground(context, false);
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, ChuvaWidget.class));
        if (ids.length == 0) return;
        SharedPreferences sp = context.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE);
        int codigo = sp.getInt("widget_codigo", 0);
        boolean dia = sp.getBoolean("widget_dia", true);
        int quadro = (int) ((SystemClock.elapsedRealtime() / INTERVALO_MS) % QUADROS);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_chuva);
        views.setImageViewBitmap(R.id.widget_anim, desenhar(codigo, dia, quadro));
        views.setTextViewText(R.id.widget_relogio, ChuvaWidget.relogioAgora());
        for (int id : ids) manager.partiallyUpdateAppWidget(id, views);
        agendar(context);
    }

    /** Agenda o próximo quadro (não acorda o aparelho). */
    public static void agendar(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long quando = System.currentTimeMillis() + INTERVALO_MS;
        // RTC sem WAKEUP: dispara no ritmo com a tela acesa e não
        // acorda o celular com a tela apagada.
        am.setAndAllowWhileIdle(AlarmManager.RTC, quando, pending(context));
    }

    public static void cancelar(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(context));
    }

    private static PendingIntent pending(Context context) {
        Intent i = new Intent(context, AnimacaoWidget.class).setAction(ACAO);
        return PendingIntent.getBroadcast(context, 77, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Desenha um quadro da cena do tempo (240x240, fundo transparente). */
    public static Bitmap desenhar(int codigo, boolean dia, int quadro) {
        Bitmap b = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean tempestade = codigo >= 95;
        boolean chuva = (codigo >= 51 && codigo <= 67) || (codigo >= 80 && codigo <= 82);
        if (tempestade || chuva) {
            nuvem(c, p, 120, 92, tempestade ? 0xFF37404C : 0xFF5B6B7D, quadro);
            pingos(c, p, quadro);
            if (tempestade && quadro % 4 != 3) raio(c, p, quadro);
        } else if (codigo == 3 || codigo == 45 || codigo == 48) {
            float dx = (float) Math.sin(quadro * Math.PI / 4) * 7;
            nuvem(c, p, 120 + dx, 105, 0xFF8FA3B8, quadro);
            nuvem(c, p, 95 - dx, 140, 0xFF6E8299, quadro);
        } else if (codigo >= 1 && codigo <= 2) {
            if (dia) sol(c, p, 82, 78, 34, quadro);
            else lua(c, p, 82, 74, quadro);
            float dx = (float) Math.sin(quadro * Math.PI / 4) * 6;
            nuvem(c, p, 135 + dx, 128, 0xFFD7E3EE, quadro);
        } else {
            if (dia) sol(c, p, 120, 118, 52, quadro);
            else lua(c, p, 120, 112, quadro);
        }
        return b;
    }

    private static void sol(Canvas c, Paint p, float cx, float cy, float r, int quadro) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(11);
        p.setColor(0xFFFFB300);
        double giro = Math.toRadians(quadro * 5.625);
        for (int i = 0; i < 8; i++) {
            double a = giro + i * Math.PI / 4;
            float x1 = cx + (float) Math.cos(a) * (r + 12);
            float y1 = cy + (float) Math.sin(a) * (r + 12);
            float x2 = cx + (float) Math.cos(a) * (r + 30);
            float y2 = cy + (float) Math.sin(a) * (r + 30);
            c.drawLine(x1, y1, x2, y2, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFC400);
        c.drawCircle(cx, cy, r, p);
        p.setColor(0xFFFFD54F);
        c.drawCircle(cx - r * 0.25f, cy - r * 0.25f, r * 0.62f, p);
    }

    private static void lua(Canvas c, Paint p, float cx, float cy, int quadro) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFE082);
        c.drawCircle(cx, cy, 46, p);
        p.setColor(Color.TRANSPARENT);
        // Recorta a crescente usando o modo CLEAR via camada simples:
        p.setXfermode(new android.graphics.PorterDuffXfermode(
                android.graphics.PorterDuff.Mode.CLEAR));
        c.drawCircle(cx + 26, cy - 14, 40, p);
        p.setXfermode(null);
        p.setColor(0xFFFFFFFF);
        float[][] estrelas = {{cx + 62, cy - 38}, {cx + 78, cy + 6}, {cx + 48, cy + 44}};
        for (int i = 0; i < estrelas.length; i++) {
            float s = 4.5f + (float) Math.sin((quadro + i * 3) * Math.PI / 4) * 2f;
            c.drawCircle(estrelas[i][0], estrelas[i][1], s, p);
        }
    }

    private static void nuvem(Canvas c, Paint p, float cx, float cy, int cor, int quadro) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(cor);
        c.drawCircle(cx - 44, cy + 8, 34, p);
        c.drawCircle(cx, cy - 14, 46, p);
        c.drawCircle(cx + 46, cy + 8, 36, p);
        c.drawRoundRect(new RectF(cx - 78, cy, cx + 82, cy + 40), 20, 20, p);
        p.setColor(0x33FFFFFF);
        c.drawCircle(cx - 8, cy - 24, 30, p);
    }

    private static void pingos(Canvas c, Paint p, int quadro) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(9);
        p.setColor(0xFF4FC3F7);
        float[] xs = {54, 82, 110, 138, 166, 190};
        for (int i = 0; i < xs.length; i++) {
            float y = 142 + ((quadro + i * 3) % QUADROS) * 10;
            c.drawLine(xs[i], y, xs[i] - 6, y + 22, p);
        }
    }

    private static void raio(Canvas c, Paint p, int quadro) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(quadro % 2 == 0 ? 0xFFFFD600 : 0xFFFFF59D);
        Path path = new Path();
        path.moveTo(128, 138);
        path.lineTo(98, 196);
        path.lineTo(120, 196);
        path.lineTo(104, 234);
        path.lineTo(152, 178);
        path.lineTo(128, 178);
        path.lineTo(148, 138);
        path.close();
        c.drawPath(path, p);
    }
}
