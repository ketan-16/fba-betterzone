"""Takes the README screenshots on an emulator, in dark and light mode, with the demo mode of the debug build.

usage: screenshots.py <path to debug apk>
"""
import pathlib
import sys
import time

sys.path.insert(0, str(pathlib.Path(__file__).parents[1] / "Tests"))
from phone import APP, adb, find, shell, snap, tap, wait_log  # noqa: E402

adb("install", "-r", sys.argv[1])
api = int(shell("getprop ro.build.version.sdk"))
for permission in ["BLUETOOTH_CONNECT", "BLUETOOTH_SCAN"] * (api >= 31) + ["POST_NOTIFICATIONS"] * (api >= 33):
    shell(f"pm grant {APP} android.permission.{permission}")
shell("cmd bluetooth_manager enable", check=False)
shell("svc power stayon true")


def clean_status_bar():
    shell("settings put global sysui_demo_allowed 1")
    for command in ("enter", "clock -e hhmm 0941", "battery -e level 100 -e plugged false",
                    "network -e wifi show -e level 4 -e fully true", "network -e mobile hide"):
        shell(f"am broadcast -a com.android.systemui.demo -e command {command}")


def start(name, extras="", wait="SCREEN READY"):
    shell(f"am force-stop {APP}")
    adb("logcat", "-c")
    shell(f"am start -W -n {APP}/.MainActivity --es zoneLimits 114,135,160 {extras}")
    wait_log(wait, 60)
    time.sleep(1.5)
    if name:
        snap(name)


for look, night in (("dark", "yes"), ("light", "no")):
    shell(f"am force-stop {APP}")
    shell(f"pm clear {APP}")
    for permission in ["BLUETOOTH_CONNECT", "BLUETOOTH_SCAN"] * (api >= 31) + ["POST_NOTIFICATIONS"] * (api >= 33):
        shell(f"pm grant {APP} android.permission.{permission}")
    shell(f"cmd uimode night {night}")
    clean_status_bar()
    shell(f"am start -W -n {APP}/.MainActivity")
    find("^Heart rate zones$")
    time.sleep(1)
    snap(f"{look}/setup")
    start(f"{look}/connect")
    tap("^Connect Fitbit$")
    find("^Choose a sensor$")
    time.sleep(1)
    snap(f"{look}/sensors")
    for zone, bpm in ((2, 126), (3, 148), (4, 168)):
        start(f"{look}/zone{zone}", f"--ei demoBPM {bpm}", "DEMO READY")
    shell("input swipe 540 1700 540 600 300")
    time.sleep(1)
    snap(f"{look}/scrolled")
    start(f"{look}/settings", "--ei demoBPM 126 --ez demoSettings true", "DEMO READY")
    start(None, "--ei demoBPM 148", "DEMO READY")
    shell("input keyevent KEYCODE_HOME")
    time.sleep(2)
    snap(f"{look}/home")
    shell("cmd statusbar expand-notifications")
    time.sleep(2)
    snap(f"{look}/shade")
    shell("cmd statusbar collapse")
    shell("input keyevent KEYCODE_SLEEP")
    time.sleep(1)
    shell("input keyevent KEYCODE_WAKEUP")
    time.sleep(3)
    snap(f"{look}/lock")
    shell("wm dismiss-keyguard")
