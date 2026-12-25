package pt.arturpelicho.spectrumexpress;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.ParcelUuid;
import android.util.SparseArray;
import android.view.View;
import android.widget.LinearLayout;

import java.util.Locale;

import pt.arturpelicho.spectrumexpress.core.DeviceGuess;

@SuppressLint("MissingPermission")
final class BluetoothPage extends SourcePage {
    private BluetoothAdapter bt;
    private BluetoothLeScanner scanner;
    private String error = "";
    private boolean registered;

    BluetoothPage(MainActivity a) {
        super(a);
        BluetoothManager m = (BluetoothManager) a.getSystemService(Context.BLUETOOTH_SERVICE);
        if (m != null) bt = m.getAdapter();
    }

    @Override String pageName() { return "bluetooth"; }
    @Override long expiryMs() { return 15000; }

    @Override String[] permissions() {
        return Build.VERSION.SDK_INT >= 31
                ? new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
    }

    private boolean allowed() {
        for (String p : permissions()) if (!p.equals(Manifest.permission.ACCESS_COARSE_LOCATION) && !act.has(p)) return false;
        return true;
    }

    @Override View controls() {
        LinearLayout r = Ui.row(act);
        r.addView(Ui.button(act, "Procurar Bluetooth clássico", v -> {
            if (bt == null || !bt.isEnabled() || !allowed()) { act.toast("Bluetooth desligado ou sem permissão."); return; }
            act.toast(bt.startDiscovery() ? "A procurar durante cerca de 12 s…" : "Não foi possível iniciar a procura.");
        }));
        r.addView(Ui.button(act, "Pausa", v -> wf.togglePause()));
        return r;
    }

    @Override void ready() {
        useSlots(48);
        wf.setRowHeight(4);
        wf.setRange(-105, -35, "dBm");
        wf.setNote("intensidade por dispositivo");
    }

    private final ScanCallback cb = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) { ble(r); }
        @Override public void onScanFailed(int code) { error = "A pesquisa falhou (código " + code + "). Espera 30 s e volta a abrir."; }
    };

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @SuppressWarnings("deprecation")
        @Override public void onReceive(Context c, Intent i) {
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d == null || !allowed()) return;
            Source s = get(d.getAddress());
            String n = i.getStringExtra(BluetoothDevice.EXTRA_NAME);
            if (n != null) s.name = n;
            BluetoothClass k = i.getParcelableExtra(BluetoothDevice.EXTRA_CLASS);
            s.type = DeviceGuess.classic(k == null ? 0 : k.getMajorDeviceClass());
            s.freqText = "2402–2480 MHz, salta entre 79 canais";
            s.mhz = 2441; s.widthMHz = 79;
            s.details = "Bluetooth clássico (BR/EDR)";
            s.update(i.getShortExtra(BluetoothDevice.EXTRA_RSSI, (short) -100));
        }
    };

    @Override void start() {
        error = "";
        if (bt == null || !bt.isEnabled() || !allowed()) return;
        IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_FOUND);
        act.registerReceiver(rx, f);
        registered = true;
        begin();
    }

    private void begin() {
        scanner = bt.getBluetoothLeScanner();
        if (scanner == null) return;
        ScanSettings.Builder b = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY);
        if (bt.isLeExtendedAdvertisingSupported()) b.setLegacy(false).setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED);
        try { scanner.startScan(null, b.build(), cb); }
        catch (RuntimeException e) { error = "Não foi possível pesquisar: " + e.getMessage(); scanner = null; }
    }

    @Override void stop() {
        if (registered) { act.unregisterReceiver(rx); registered = false; }
        try {
            if (scanner != null) scanner.stopScan(cb);
            if (bt != null && allowed() && bt.isDiscovering()) bt.cancelDiscovery();
        } catch (RuntimeException ignored) { }
        scanner = null;
    }

    private void ble(ScanResult r) {
        ScanRecord rec = r.getScanRecord();
        Source s = get(r.getDevice().getAddress());
        int company = -1;
        byte[] data = null;
        StringBuilder uu = new StringBuilder();
        String n = null;
        if (rec != null) {
            n = rec.getDeviceName();
            SparseArray<byte[]> m = rec.getManufacturerSpecificData();
            if (m != null && m.size() > 0) { company = m.keyAt(0); data = m.valueAt(0); }
            if (rec.getServiceUuids() != null) for (ParcelUuid u : rec.getServiceUuids()) uu.append(u).append(' ');
            if (rec.getServiceData() != null) for (ParcelUuid u : rec.getServiceData().keySet()) uu.append(u).append(' ');
        }
        String maker = DeviceGuess.company(company);
        if (n != null && !n.isEmpty()) s.name = n;
        else if (s.name.isEmpty() && !maker.isEmpty() && !maker.startsWith("0x")) s.name = maker + " (sem nome)";
        s.type = DeviceGuess.ble(s.name, company, data, uu.toString());
        s.mhz = 2441; s.widthMHz = 80;
        s.freqText = "anúncios em 2402, 2426 e 2480 MHz";
        StringBuilder d = new StringBuilder("Bluetooth LE");
        if (!maker.isEmpty()) d.append("\nFabricante: ").append(maker);
        d.append("\nPode ligar: ").append(r.isConnectable() ? "sim" : "não");
        d.append("\nPHY: ").append(r.getPrimaryPhy() == 3 ? "Coded (longo alcance)" : "1M").append(r.getSecondaryPhy() == 2 ? " + 2M" : "");
        int tx = r.getTxPower();
        if (tx == ScanResult.TX_POWER_NOT_PRESENT && rec != null && rec.getTxPowerLevel() != Integer.MIN_VALUE) tx = rec.getTxPowerLevel();
        if (tx != ScanResult.TX_POWER_NOT_PRESENT && tx > -60 && tx < 30)
            d.append(String.format(Locale.US, "\nPotência anunciada: %d dBm\nDistância muito aproximada: %.1f m", tx, Math.pow(10, (tx - 41 - r.getRssi()) / 22.0)));
        if (uu.length() > 0) d.append("\nServiços: ").append(uu);
        if (data != null) {
            d.append("\nDados: ");
            for (int i = 0; i < Math.min(24, data.length); i++) d.append(String.format("%02X", data[i]));
        }
        s.details = d.toString();
        s.update(r.getRssi());
    }

    @Override void tick() {
        if (bt == null) { status.setText("Este telemóvel não tem Bluetooth."); return; }
        if (!bt.isEnabled()) { status.setText("O Bluetooth está desligado."); return; }
        if (!allowed()) { status.setText("Faltam permissões de Bluetooth e localização."); return; }
        if (!registered) start();
        if (!error.isEmpty()) { status.setText(error); return; }
        if (all.size() > 600) all.values().removeIf(s -> !fresh(s) && s.slot < 0);
        pushSlots();
        status.setText(shown.size() + " dispositivos ativos. Muitos mudam de endereço a cada ~15 min."
                + (WifiPage.locationOn(act) ? "" : " Liga a Localização."));
    }
}
