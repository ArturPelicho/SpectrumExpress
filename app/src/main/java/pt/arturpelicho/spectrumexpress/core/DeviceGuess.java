package pt.arturpelicho.spectrumexpress.core;

import java.util.Locale;

/** Tipo provável de redes Wi-Fi e dispositivos Bluetooth, a partir do que eles próprios anunciam. */
public final class DeviceGuess {
    public static String wifi(String ssid, boolean droneId) {
        if (droneId) return "Drone (Remote ID)";
        if (ssid == null || ssid.isEmpty()) return "Rede oculta";
        String s = ssid.toLowerCase(Locale.ROOT);
        if (s.startsWith("dji") || s.startsWith("tello") || s.contains("drone") || s.startsWith("mavic")) return "Drone";
        if (s.startsWith("direct-")) return s.matches(".*(hp|epson|canon|brother|laserjet|deskjet|envy).*") ? "Impressora (Wi-Fi Direct)" : "Wi-Fi Direct (TV, impressora…)";
        if (s.matches("^(esp|shelly|tasmota|sonoff|tuya|smartlife|wled|ewelink).*")) return "Dispositivo IoT";
        if (s.matches(".*(iphone|androidap|galaxy|redmi|pixel|xiaomi|oneplus|huawei p|hotspot).*")) return "Hotspot de telemóvel";
        if (s.matches("^(meo|nos|vodafone|nowo|digi|thomson|zon).*")) return s.contains("wifi") || s.contains("wi-fi") || s.contains("free") ? "Hotspot do operador" : "Router do operador";
        if (s.contains("eduroam")) return "Rede académica";
        if (s.matches(".*(gopro|cam|ipc).*")) return "Câmara (pelo nome)";
        return "Router ou ponto de acesso";
    }

    /** companyId = -1 se ausente; services = UUIDs em texto. */
    public static String ble(String name, int companyId, byte[] data, String services) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String u = services == null ? "" : services.toLowerCase(Locale.ROOT);
        if (u.contains("0000fffa-")) return "Drone (Remote ID)";
        if (n.contains("meshcore") || u.contains("6ba1b218-15a8-461f-9fa8-5dcae273eafd") || n.startsWith("meshtastic")) return "Nó LoRa (Meshtastic/MeshCore)";
        if (companyId == 0x004C && data != null && data.length > 0) {
            switch (data[0] & 0xff) {
                case 0x02: return "iBeacon";
                case 0x07: return "Auriculares Apple/Beats";
                case 0x09: return "Apple TV / AirPlay";
                case 0x12: return "Localizador ou aparelho na rede Encontrar";
                default: return "Aparelho Apple";
            }
        }
        if (u.contains("0000feed-") || u.contains("0000fd84-")) return "Localizador Tile";
        if (u.contains("0000fd5a-")) return "Localizador Samsung SmartTag";
        if (u.contains("0000feaa-")) return "Baliza Eddystone / localizador Google";
        if (u.contains("0000180d-")) return "Sensor cardíaco";
        if (u.contains("00001812-")) return "Teclado, rato ou comando";
        if (u.contains("00001816-") || u.contains("00001818-")) return "Sensor de ciclismo";
        if (n.matches(".*(buds|airpods|headphone|wh-|wf-|jbl|soundcore|bose|speaker).*")) return "Áudio";
        if (n.matches(".*(watch|band|fit|garmin|amazfit).*")) return "Relógio ou pulseira";
        if (n.matches(".*(tv|bravia|chromecast).*")) return "Televisão";
        if (u.contains("0000fe2c-")) return "Acessório Google Fast Pair";
        if (u.contains("0000fcf1-") || u.contains("0000fef3-")) return "Telemóvel Android";
        if (companyId == 0x0006) return "Aparelho Windows/Microsoft";
        return "Dispositivo Bluetooth LE";
    }

    public static String company(int id) {
        switch (id) {
            case 0x004C: return "Apple";
            case 0x0006: return "Microsoft";
            case 0x0075: return "Samsung";
            case 0x00E0: return "Google";
            case 0x0087: return "Garmin";
            case 0x0059: return "Nordic Semiconductor";
            case 0x02E5: return "Espressif";
            case 0x012D: return "Sony";
            case 0x009E: return "Bose";
            case 0x0157: return "Huami/Amazfit";
            case 0x038F: return "Xiaomi";
            default: return id < 0 ? "" : String.format("0x%04X", id);
        }
    }

    public static String classic(int major) {
        switch (major) {
            case 0x0100: return "Computador";
            case 0x0200: return "Telefone";
            case 0x0300: return "Ponto de rede";
            case 0x0400: return "Áudio ou vídeo";
            case 0x0500: return "Periférico (teclado, rato, comando)";
            case 0x0600: return "Impressora ou câmara";
            case 0x0700: return "Relógio ou vestível";
            case 0x0800: return "Brinquedo";
            case 0x0900: return "Equipamento de saúde";
            default: return "Bluetooth clássico";
        }
    }
}
