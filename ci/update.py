"""Atualiza a app de uma versão publicada para a seguinte, só com toques no ecrã."""
import re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = "pt.arturpelicho.spectrumexpress"
apk, want = sys.argv[1], sys.argv[2].lstrip("v")


def adb(*a):
    return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=120).stdout


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    x = adb("shell", "cat", "/sdcard/u.xml")
    return list(ET.fromstring(x).iter("node")) if x.startswith("<?xml") else []


def tap(pattern, tries=30):
    seen = []
    for _ in range(tries):
        for n in nodes():
            seen.append(n.get("text"))
            if re.fullmatch(pattern, n.get("text") or "", re.I):
                a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
                adb("shell", "input", "tap", str((a + c) // 2), str((b + d) // 2))
                print("carreguei em", n.get("text"), flush=True)
                return
        time.sleep(1)
    raise SystemExit(f"não encontrei {pattern}: {seen[-25:]}")


def version():
    return re.search(r"versionName=(\S+)", adb("shell", "dumpsys", "package", PKG)).group(1)


adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
print(adb("install", "-g", apk))
adb("shell", "appops", "set", PKG, "REQUEST_INSTALL_PACKAGES", "allow")
print("antes:", version())
adb("shell", "am", "start", "-W", "-n", PKG + "/.MainActivity")
time.sleep(8)
w = int(re.search(r"(\d+)x\d+", adb("shell", "wm", "size")).group(1))
adb("shell", "input", "tap", str(int(w * 0.95)), "195")   # separador Info
time.sleep(2)
tap("Procurar updates")
tap("Descarregar e instalar")
tap("Update|Install|Atualizar|Instalar")
for _ in range(40):
    time.sleep(1)
    if version() == want:
        print("depois:", want, "UPDATE CORRETO")
        raise SystemExit(0)
raise SystemExit("a versão continua " + version())
