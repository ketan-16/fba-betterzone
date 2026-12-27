"""Plays a whole workout on the emulator with the release app and a pretend band, and checks what is spoken.

usage: workout.py <path to apk>     (an emulator with Bluetooth must be running)
"""
import re
import subprocess
import sys
import time

from phone import APP, RESULTS, adb, find, log, on_screen, shell, snap, tap, wait_log

SPOKEN = ["zone1", "zone2", "zone3", "zone4", "lost", "back", "zone2", "lost", "back", "zone3"]
api = int(shell("getprop ro.build.version.sdk"))
print("Android API", api)

adb("install", "-r", sys.argv[1])
shell("cmd bluetooth_manager enable", check=False)
shell("svc power stayon false")
if api >= 37:   # Sound from the background that Android would silence now fails loudly.
    print(shell("cmd audio set-enable-hardening throw"))
adb("logcat", "-c")
band_log = open(RESULTS / "band.txt", "w")
band = subprocess.Popen([sys.executable, "Tests/band.py"], stdout=band_log, stderr=subprocess.STDOUT)

try:
    # First use: enter the zones by hand.
    shell(f"am start -W -n {APP}/.MainActivity")
    for zone, bpm in ((2, 114), (3, 135), (4, 160)):
        tap(rf"^Zone {zone} \(.*starts at")
        shell(f"input text {bpm}")
    snap("1-zones")
    tap("^Save$")
    find("Connect your Fitbit to start")
    wait_log("VOICE ready", 60)

    # The emulator has no headphones, so allow the speaker.
    tap("^Settings$")
    find("Phone speaker")
    tap("^Only through headphones$")
    tap("^Test voice$")
    wait_log("VOICE zone2 -> clip", 5)
    snap("2-settings")
    tap("^Done$")

    tap("^Connect Fitbit$")
    if api >= 31:
        tap("^Allow$")
    if api >= 33:
        tap("^Allow$")
    find("^Choose a sensor$")
    find("^Fitbit Air$", 40)
    snap("3-sensors")
    tap("^Fitbit Air$")
    adb("logcat", "-c")
    shell("input keyevent KEYCODE_SLEEP")   # The whole workout happens with the screen off.

    wait_log("VOICE zone3 -> ", 90)
    time.sleep(2)
    assert "Asleep" in shell("dumpsys power | grep mWakefulness="), "the screen should be off"
    shell("input keyevent KEYCODE_WAKEUP")
    time.sleep(2)
    snap("4-lock-screen")
    (RESULTS / "notification.txt").write_text(shell(f"dumpsys notification --noredact | grep -A 60 'pkg={APP}'", check=False))
    shell("input keyevent KEYCODE_SLEEP")

    end = time.time() + 150
    while "WORKOUT DONE" not in (RESULTS / "band.txt").read_text() and time.time() < end:
        assert band.poll() is None, "the pretend band stopped"
        time.sleep(1)
    heard = re.findall(r"VOICE (\w+) -> (.+)", log().replace("\r", ""))
    print("Heard:", heard)
    assert heard == [(name, "clip") for name in SPOKEN], f"expected {SPOKEN}"

    shell("input keyevent KEYCODE_WAKEUP")
    shell("wm dismiss-keyguard")
    shell(f"am start -n {APP}/.MainActivity")
    find("^Zone 3 · Vigorous")
    snap("5-main")
    tap("^Disconnect$")
    find("^Not connected$")
    time.sleep(2)
    snap("6-disconnected")
    assert (RESULTS / "band.txt").read_text().rstrip().endswith(("unsubscribed", "disconnected")), "the band is still being listened to"
    assert "HeartRateService" not in shell(f"dumpsys activity services {APP}"), "the service is still running"
    print("The whole workout was spoken in the right order, with the screen off")
finally:
    band.kill()
    system = adb("logcat", "-d", "-v", "threadtime")
    (RESULTS / "logcat.txt").write_text(system)
    print("--- app log\n" + log())
    print("--- band\n" + (RESULTS / "band.txt").read_text()[-3000:])
    crash = re.findall(r".*(?:AndroidRuntime|AudioHardening).*", system)
    print("--- crashes and blocked sound\n" + "\n".join(crash[-40:]))
assert not re.search(rf"Process: {APP}|AudioHardening.*{APP}", system), "the app crashed or its sound was blocked"
