package com.chuvaai.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Alarme encadeado (15 em 15 minutos) que confere se tem versão nova do
 * ChuvaAí em segundo plano, sem a pessoa precisar abrir o aplicativo.
 * goAsync segura o processo vivo até a conferência terminar — sem isso
 * o HyperOS matava o app ao fim do onReceive e a notificação não vinha.
 */
public class UpdateCheckReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        Updater.agendar(context);
        final PendingResult resultado = goAsync();
        Updater.checkBackground(context, false, resultado::finish);
    }
}
