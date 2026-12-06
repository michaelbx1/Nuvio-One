"""Exercise a freshly installed mobile APK on a portrait Android emulator."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.nuvio.livetv.mobile"


def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], text=True, timeout=30)


def tree():
    adb("shell", "uiautomator", "dump", "/data/local/tmp/nuvio-window.xml")
    return ET.fromstring(adb("shell", "cat", "/data/local/tmp/nuvio-window.xml"))


def find(root, label, bottom_tab):
    for node in root.iter("node"):
        if label in (node.get("text"), node.get("content-desc")):
            bounds = [int(v) for v in re.findall(r"\d+", node.get("bounds", ""))]
            if len(bounds) == 4 and (not bottom_tab or bounds[1] >= 1050):
                return bounds
    return None


def wait_for(label, swipe=None, seconds=100, bottom_tab=False):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            bounds = find(tree(), label, bottom_tab)
        except (ET.ParseError, subprocess.SubprocessError):
            bounds = None
        if bounds and bounds[2] > bounds[0] and bounds[3] > bounds[1]:
            return bounds
        if swipe:
            adb("shell", "input", "swipe", *swipe, 450)
        time.sleep(1)
    raise RuntimeError(f"Timed out waiting for {label!r}")


def tap(label, **kwargs):
    left, top, right, bottom = wait_for(label, **kwargs)
    adb("shell", "input", "tap", (left + right) // 2, (top + bottom) // 2)


def main():
    if adb("shell", "getprop", "ro.kernel.qemu").strip() != "1":
        raise RuntimeError("Run this check on a fresh Android emulator.")
    adb("shell", "wm", "size", "720x1280")
    adb("shell", "wm", "density", "320")
    adb("shell", "am", "start", "-n", PACKAGE + "/com.nuvio.tv.launcher.AppIconDefault")
    wait_for("QR login code")
    print("The installed app displays its Nuvio QR code.", flush=True)
    tap("Continue without account", swipe=(360, 940, 360, 330))
    tap("Advanced")
    tap("Continue", swipe=(360, 900, 360, 340))
    # Swipe on the bottom tab strip to reach OneTube and Settings.
    across = (620, 1180, 90, 1180)
    tap("OneTube", swipe=across, bottom_tab=True)
    wait_for("OneTube settings")
    print("Tapping the OneTube tab opened its feed.", flush=True)
    tap("OneTube settings")
    wait_for("‹ Settings")
    tap("OneTube", swipe=(100, 1180, 620, 1180), bottom_tab=True)
    wait_for("OneTube settings")
    tap("Sign in")
    wait_for("QR code to sign in")
    wait_for("Open sign-in page", swipe=(360, 920, 360, 420))
    print("OneTube displayed its activation QR and same-device sign-in button.", flush=True)


if __name__ == "__main__":
    main()
