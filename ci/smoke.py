"""Instala o APK num emulador, abre todos os separadores e falha se a app rebentar."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = "pt.arturpelicho.spectrumexpress"
os.makedirs("shots", exist_ok=True)


def adb(*a, check=True):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, timeout=120)
    if check and r.returncode:
        raise SystemExit(f"adb {a}: {r.stdout}{r.stderr}")
    return r.stdout


def nodes():
    for _ in range(5):
        adb("shell", "uiautomator", "dump", "/sdcard/u.xml", check=False)
        x = adb("shell", "cat", "/sdcard/u.xml", check=False)
        if x.startswith("<?xml"):
            return list(ET.fromstring(x).iter("node"))
        time.sleep(1)
    return []


def tap(text, swipe_y=None):
    for _ in range(4):
        for n in nodes():
            if n.get("text") == text:
                a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
                if c - a > 20:
                    adb("shell", "input", "tap", str((a + c) // 2), str((b + d) // 2))
                    time.sleep(2)
                    return
                swipe_y = (b + d) // 2
        adb("shell", "input", "swipe", "900", str(swipe_y or 150), "200", str(swipe_y or 150), "300")
        time.sleep(1)
    raise SystemExit(f"não encontrei «{text}» no ecrã: {[n.get('text') for n in nodes() if n.get('text')]}")


def shot(name):
    with open(f"shots/{name}.png", "wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=60)
    with open(f"shots/{name}.txt", "w") as f:
        f.write("\n".join(n.get("text") for n in nodes() if n.get("text")))
    log = adb("logcat", "-d", "-s", "AndroidRuntime:E")
    if "FATAL EXCEPTION" in log:
        open("shots/crash.txt", "w").write(log)
        raise SystemExit("A app rebentou em " + name + "\n" + log)


adb("logcat", "-c")
adb("install", "-g", sys.argv[1])
adb("shell", "am", "start", "-W", "-n", PKG + "/.MainActivity")
time.sleep(12)
shot("1_wifi")
tap("Bluetooth"); time.sleep(5); shot("2_bluetooth")
tap("Móvel"); time.sleep(6); shot("3_movel")
tap("Vibração"); time.sleep(8); shot("4_vibracao")
tap("Microfone"); time.sleep(6); shot("5_microfone")
tap("SDR USB"); shot("6_sdr")
tap("Simulação"); time.sleep(45); shot("7_sdr_simulacao")
if not adb("shell", "pidof", PKG, check=False).strip():
    raise SystemExit("a app fechou-se")
tap("2 ms"); time.sleep(4); shot("8_sdr_rapido")
tap("Info"); tap("Procurar updates"); time.sleep(6); shot("9_info")
print("Sem falhas")
