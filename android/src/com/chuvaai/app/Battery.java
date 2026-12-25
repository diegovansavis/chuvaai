package com.chuvaai.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.Toast;

/**
 * Bateria sem restrições: o Android não deixa o app ativar sozinho na
 * instalação, mas permite pedir com um toque no diálogo oficial do sistema.
 * Isso evita o Android fechar o acompanhamento de chegada pelo Android.
 */
public final class Battery {
    private static final String PREFS = "chuvaai";
    private static final String KEY_ASKED = "battery_asked_once";

    private Battery() {}

    public static boolean isUnrestricted(Context c) {
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    /** Abre o diálogo oficial "permitir uso sem restrições" para este app. */
    public static void requestUnrestricted(Activity a) {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + a.getPackageName()));
            a.startActivity(i);
        } catch (Exception e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e2) {
                // Último atalho: detalhes do app, onde toda marca
                // (Samsung, Motorola, Xiaomi/POCO, Android puro) tem
                // a opção Bateria. O reconhecimento continua pelo
                // isIgnoringBatteryOptimizations, que é do Android e
                // vale igual quando a pessoa marca "Sem restrições" /
                // "Nenhuma restrição" na tela da marca.
                try {
                    a.startActivity(new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + a.getPackageName())));
                } catch (Exception e3) {
                    Toast.makeText(a, "Abra Configurações > Apps > ChuvaAí > Bateria "
                            + "e marque Sem restrições.", Toast.LENGTH_LONG).show();
                }
            }
        }
    }

    /**
     * Na primeira abertura (uma vez só), se a bateria ainda estiver restrita,
     * oferece liberar com um toque. Não trava o uso e não repete depois.
     */
    public static void maybeAskOnce(Activity a) {
        SharedPreferences sp = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (sp.getBoolean(KEY_ASKED, false)) return;
        sp.edit().putBoolean(KEY_ASKED, true).apply();
        if (isUnrestricted(a)) return;
        new AlertDialog.Builder(a)
                .setTitle("Bateria sem restrições 🔋")
                .setMessage("Para o alerta de chuva não ser atrasado "
                        + "pelo Android pelo Android, libere a bateria do "
                        + "ChuvaAí sem restrições.\n\n"
                        + "É um toque só, no diálogo oficial do Android, e "
                        + "precisa fazer uma única vez.")
                .setPositiveButton("Liberar agora", (d, w) -> requestUnrestricted(a))
                .setNegativeButton("Agora não", null)
                .show();
    }
}
