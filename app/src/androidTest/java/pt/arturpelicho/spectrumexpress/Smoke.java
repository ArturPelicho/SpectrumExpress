package pt.arturpelicho.spectrumexpress;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;

/** Abre todos os separadores num emulador, carrega nos botões principais e guarda capturas. */
public class Smoke extends Instrumentation {
    private Activity act;
    private File dir;

    @Override public void onCreate(Bundle b) { super.onCreate(b); start(); }

    @Override public void onStart() {
        Bundle r = new Bundle();
        try {
            dir = getTargetContext().getExternalFilesDir("shots");
            act = startActivitySync(new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            wait(12); shot("1_wifi");
            tap("5 GHz"); wait(2);
            tap("Bluetooth"); wait(6); shot("2_bluetooth");
            tap("Móvel"); wait(6); shot("3_movel");
            tap("Vibração"); wait(9); shot("4_vibracao");
            tap("Guardar fundo"); wait(3); tap("Fino"); wait(12);
            tap("Microfone"); wait(6); shot("5_microfone");
            tap("Magnetómetro"); wait(5); tap("Giroscópio"); wait(5);
            tap("SDR USB"); wait(2); shot("6_sdr");
            tap("Simulação"); wait(50); shot("7_simulacao");
            String t = text(act.getWindow().getDecorView(), "LoRa a ocupar o canal");
            r.putString("analise", String.valueOf(t));
            tap("2 ms"); wait(3); tap("Pausa"); shot("8_rapido");
            tap("Info"); tap("Procurar updates"); wait(8); shot("9_info");
            if (t == null) throw new AssertionError("a simulação não foi reconhecida como LoRa");
            r.putString("resultado", "SEM FALHAS");
            finish(Activity.RESULT_OK, r);
        } catch (Throwable e) {
            r.putString("resultado", "FALHOU " + android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED, r);
        }
    }

    private static void wait(int s) { SystemClock.sleep(s * 1000L); }

    private void tap(String s) {
        boolean[] ok = {false};
        runOnMainSync(() -> { View v = find(act.getWindow().getDecorView(), s); if (v != null) ok[0] = v.performClick(); });
        if (!ok[0]) throw new AssertionError("não encontrei o botão " + s);
    }

    private static View find(View v, String s) {
        if (v instanceof TextView && v.isClickable() && v.isShown() && s.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = find(((ViewGroup) v).getChildAt(i), s);
            if (f != null) return f;
        }
        return null;
    }

    private static String text(View v, String s) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(s)) return ((TextView) v).getText().toString();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            String f = text(((ViewGroup) v).getChildAt(i), s);
            if (f != null) return f;
        }
        return null;
    }

    private void shot(String name) throws Exception {
        Bitmap b = getUiAutomation().takeScreenshot();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true).compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
