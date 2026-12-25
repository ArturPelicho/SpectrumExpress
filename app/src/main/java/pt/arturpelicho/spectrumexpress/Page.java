package pt.arturpelicho.spectrumexpress;

import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

abstract class Page {
    final MainActivity act;
    final Handler ui = new Handler(Looper.getMainLooper());
    private View view;

    Page(MainActivity a) { act = a; }

    abstract View build();
    /** Permissões necessárias antes de abrir (pode ser vazio). */
    String[] permissions() { return new String[0]; }
    void onShow() { }
    void onHide() { }
    /** A app saiu do ecrã. */
    void onStop() { }
    void onResult(int request, int result, Intent data) { }

    final View view() {
        if (view == null) view = build();
        return view;
    }
}
