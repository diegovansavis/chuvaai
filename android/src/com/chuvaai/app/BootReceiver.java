package com.chuvaai.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** Religa o vigia de chuva ao reiniciar o celular, se o alerta estava ligado. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        // Conferência de versão nova em segundo plano + alarme periódico.
        // Vale também pro MY_PACKAGE_REPLACED (logo após atualizar o app).
        Updater.agendar(context);
        final PendingResult resultado = goAsync();
        Updater.checkBackground(context, true, resultado::finish);
        SharedPreferences sp = context.getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE);
        if (sp.getBoolean("alerta_ligado", false)) {
            try { RainWatchService.ligar(context); } catch (Exception ignored) {}
        }
    }
}
