"""Verify compiled APK icon references without relying on ZIP entry names."""
from pathlib import Path
import re
import sys


def resource_id(resources, name):
    pattern = (r"\b(0x[0-9a-fA-F]{8})\s+(?:[\w.]+:)?mipmap/"
               + re.escape(name) + r"(?=\s|:|$)")
    ids = {int(match, 16) for match in re.findall(pattern, resources)}
    if len(ids) != 1:
        raise ValueError(f"Expected a single compiled mipmap/{name} resource, found {ids}")
    return ids.pop()


def attribute_id(block, name):
    pattern = (r"(?m)^\s*A:\s+android:" + re.escape(name)
               + r"(?:\([^)]*\))?\s*=\s*@(0x[0-9a-fA-F]{8})\b")
    matches = re.findall(pattern, block)
    if len(matches) != 1:
        raise ValueError(f"Expected one compiled android:{name} reference, found {matches}")
    return int(matches[0], 16)


def verify_icons(resources, manifest):
    package_icon = resource_id(resources, "ic_vidlode_app")
    launcher_icon = resource_id(resources, "ic_launcher")
    if package_icon == launcher_icon:
        raise ValueError("Package and adaptive launcher icon must have distinct resource IDs")
    blocks = re.split(r"(?m)^[ \t]*E:\s+", manifest)[1:]
    apps = [b for b in blocks if re.match(r"application(?:\s|$)", b)]
    launchers = [b for b in blocks if re.match(r"activity(?:\s|$)", b)
                 and re.search(r'(?m)^\s*A:\s+android:name(?:\([^)]*\))?\s*=\s*"ru\.home\.video\.MainActivity"', b)]
    if len(apps) != 1 or len(launchers) != 1:
        raise ValueError("Expected one application and one MainActivity in compiled manifest")
    if any(attribute_id(apps[0], name) != package_icon for name in ("icon", "roundIcon")):
        raise ValueError("Compiled application icon or roundIcon is not the branded bitmap")
    if attribute_id(launchers[0], "icon") != launcher_icon:
        raise ValueError("Compiled launcher icon is not the adaptive resource")
    return package_icon, launcher_icon


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("usage: verify-apk-icons.py AAPT2_RESOURCES AAPT_XMLTREE")
    package_icon, launcher_icon = verify_icons(
        Path(sys.argv[1]).read_text(encoding="utf-8"),
        Path(sys.argv[2]).read_text(encoding="utf-8"))
    print(f"Verified package icon and roundIcon {package_icon:#010x}; adaptive launcher {launcher_icon:#010x}")
