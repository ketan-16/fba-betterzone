"""Drives the emulator like a person would: finds things on the screen by their text and taps them."""
import pathlib
import re
import subprocess
import time
import xml.etree.ElementTree as ET

APP = "com.fba.betterzone"
RESULTS = pathlib.Path("results")
RESULTS.mkdir(exist_ok=True)


def adb(*args, check=True, binary=False):
    run = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    if check and run.returncode:
        raise RuntimeError(f"adb {' '.join(args)}: {run.stderr.decode()} {run.stdout.decode()}")
    return run.stdout if binary else run.stdout.decode(errors="replace")


def shell(command, check=True):
    return adb("shell", command, check=check)


def prepare():
    """A real lock screen, and no "isn't responding" windows from other apps on a slow machine."""
    shell("settings put global hide_error_dialogs 1")
    shell("locksettings set-disabled false", check=False)
    shell("settings put secure lock_screen_lock_after_timeout 0")


def lock():
    shell("input keyevent KEYCODE_SLEEP")
    for _ in range(20):
        time.sleep(1)
        if re.search(r"mWakefulness=(Asleep|Dozing)", shell("dumpsys power")):
            return
    raise AssertionError("the screen did not turn off")


def snap(name):
    path = RESULTS / f"{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def color_share(name, color, box):
    """How much of a part of a screenshot has a color. The box is in shares of the width and height."""
    from PIL import Image
    image = Image.open(RESULTS / f"{name}.png").convert("RGB")
    w, h = image.size
    part = image.crop((int(box[0] * w), int(box[1] * h), int(box[2] * w), int(box[3] * h)))
    same = sum(n for n, pixel in part.getcolors(part.width * part.height) if all(abs(a - b) < 24 for a, b in zip(pixel, color)))
    return same / (part.width * part.height)


def screen():
    """Every element on the screen as (text, center x, center y, attributes)."""
    for _ in range(5):
        xml = adb("exec-out", "uiautomator dump /dev/tty", check=False)
        start, end = xml.find("<?xml"), xml.rfind("</hierarchy>")
        if start >= 0 and end > 0:
            break
        time.sleep(1)
    else:
        return []
    found = []
    for node in ET.fromstring(xml[start:end + len("</hierarchy>")]).iter("node"):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
        for text in {node.get("text"), node.get("content-desc")} - {""}:
            found.append((text, (x1 + x2) // 2, (y1 + y2) // 2, node.attrib))
    return found


def find(pattern, seconds=20):
    """Waits for text that matches the pattern."""
    end = time.time() + seconds
    while True:
        seen = screen()
        for item in seen:
            if re.search(pattern, item[0]):
                return item
        if any(s[0].endswith("isn't responding") and "BetterZone" not in s[0] for s in seen):
            # Another app froze on a slow emulator, and Android's message about it covers BetterZone.
            for text, x, y, _ in seen:
                if text == "Close app":
                    print("Closed:", [s[0] for s in seen][0])
                    shell(f"input tap {x} {y}")
        if time.time() > end:
            snap("not-found")
            raise AssertionError(f"'{pattern}' is not on the screen. It shows: {[s[0] for s in seen]}")
        time.sleep(0.5)


def tap(pattern, seconds=20):
    _, x, y, _ = find(pattern, seconds)
    shell(f"input tap {x} {y}")
    time.sleep(0.8)


def on_screen(pattern):
    return any(re.search(pattern, s[0]) for s in screen())


def log(tag="BetterZone"):
    return adb("logcat", "-d", "-v", "tag", "-s", f"{tag}:*")


def wait_log(pattern, seconds):
    end = time.time() + seconds
    while time.time() < end:
        if re.search(pattern, log()):
            return
        time.sleep(1)
    raise AssertionError(f"'{pattern}' never appeared in the log:\n{log()}")
