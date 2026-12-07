package br.com.astralprime;

import android.app.Application;

/** Aplicação: liga o diagnóstico de falhas antes de qualquer tela. */
public class AstralApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        CrashReporter.install(this);
    }
}
