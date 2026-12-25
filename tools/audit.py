"""检查成品 APK 的权限和代码边界。用法：python tools/audit.py [apk]"""
import os, re, subprocess, sys, zipfile
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
ROOT = Path(__file__).resolve().parent.parent
APK = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "app/build/outputs/apk/release/app-release.apk"
ALLOWED = {
    "android.permission.SYSTEM_ALERT_WINDOW",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
    "android.permission.RECEIVE_BOOT_COMPLETED",
}
# DEX 里出现任意一个即失败：联网、执行命令、动态加载代码、反射、本地库、安装应用
FORBIDDEN = [
    b"Ljava/net/", b"Ljavax/net/", b"Landroid/net/http", b"Landroid/webkit/", b"Ljava/nio/channels/",
    b"Ljava/lang/Runtime;", b"Ljava/lang/ProcessBuilder;", b"Ldalvik/system/", b"Ljava/lang/reflect/",
    b"loadLibrary", b"Landroid/content/pm/PackageInstaller", b"Landroid/telephony/", b"Landroid/location/",
    b"http://", b"https://", b"/system/bin", b"27042",
]
sdk = Path(os.environ.get("ANDROID_HOME") or Path.home() / "AppData/Local/Android/Sdk")
aapt = sorted((sdk / "build-tools").glob("*/aapt2*"))[-1]
bad = []

out = subprocess.run([str(aapt), "dump", "permissions", str(APK)], capture_output=True, check=True).stdout.decode("utf-8", "replace")
perms = set(re.findall(r"uses-permission(?:-sdk-\d+)?: name='([^']+)'", out))
print("权限：", *sorted(perms), sep="\n  ")
if perms != ALLOWED:
    bad.append(f"权限与白名单不一致：{perms ^ ALLOWED}")

with zipfile.ZipFile(APK) as z:
    names = z.namelist()
    dex = [n for n in names if n.endswith(".dex")]
    for n in names:
        if n.startswith(("lib/", "assets/")):
            bad.append(f"不应包含的文件：{n}")
    if not dex:
        bad.append("没有找到 DEX")
    for n in dex:
        data = z.read(n)
        bad += [f"{n} 含有 {f.decode()}" for f in FORBIDDEN if f in data]

print("\n".join("✗ " + b for b in bad) if bad else "✓ 通过：不能联网，没有命令执行、动态加载、反射或本地库")
sys.exit(1 if bad else 0)
