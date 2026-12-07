"""Start the AI gateway and pair the installed research APK over ADB."""
import json
import argparse
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import time
import urllib.request

ROOT = Path(__file__).resolve().parent.parent
GATEWAY_VERSION = 56
parser=argparse.ArgumentParser(description="Connect Amelivo to an AI gateway and an authorized Android device.")
parser.add_argument("--apk",type=Path,help="Path to the downloaded Amelivo APK (or build the app locally).")
parser.add_argument("--server-only",action="store_true")
parser.add_argument("--with-daytrip",action="store_true")
parser.add_argument("--switch-provider",action="store_true",help="Replace this project's running gateway when changing AI provider.")
args=parser.parse_args()
apk=args.apk or ROOT / "app/build/outputs/apk/debug/app-debug.apk"
if not apk.is_file() and args.apk is None:
    apk=ROOT / "downloads/Amelivo-v0.4.0.apk"
if not args.server_only and not apk.is_file():
    raise SystemExit("Download the release APK into downloads/Amelivo-v0.4.0.apk, pass --apk /path/to/Amelivo.apk, or build :app:assembleDebug first.")
LOCAL = ROOT / ".local"
LOCAL.mkdir(mode=0o700, exist_ok=True)
CONFIG = LOCAL / "connection.json"
if CONFIG.exists():
    config = json.loads(CONFIG.read_text())
else:
    config = {"token": secrets.token_urlsafe(32)}
    descriptor = os.open(CONFIG, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(descriptor, "w") as f:
        json.dump(config, f)
provider = os.environ.get("AMELIVO_PROVIDER", "ollama")
env = os.environ.copy()
env["AMELIVO_SERVER_TOKEN"] = config["token"]
env["AMELIVO_PROVIDER"] = provider
if provider == "ollama":
    ollama = shutil.which("ollama") or "/opt/homebrew/bin/ollama"
    try:
        subprocess.run([ollama, "list"], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except subprocess.CalledProcessError:
        subprocess.Popen([ollama, "serve"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
        time.sleep(3)
    model = env.setdefault("AMELIVO_MODEL", "qwen2.5:7b")
    if subprocess.run([ollama, "show", model], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode:
        raise SystemExit(f"Install the local model first: ollama pull {model}")
elif provider == "agnes":
    if not env.get("AGNES_API_KEY"):
        raise SystemExit("Set AGNES_API_KEY on the computer running the gateway.")
    env.setdefault("AMELIVO_MODEL", "agnes-2.5-flash")
    if not env["AMELIVO_MODEL"]:
        raise SystemExit("Set AMELIVO_MODEL to a nonempty Agnes model name.")
elif provider == "openai":
    if not env.get("OPENAI_API_KEY") or not env.get("AMELIVO_MODEL"):
        raise SystemExit("Set OPENAI_API_KEY and AMELIVO_MODEL on the computer running the gateway.")
else:
    raise SystemExit("Use AMELIVO_PROVIDER=ollama, openai, or agnes.")

request = urllib.request.Request("http://127.0.0.1:8765/health", headers={"Authorization": "Bearer " + config["token"]})
def health():
    with urllib.request.urlopen(request, timeout=2) as response:
        return json.load(response)


def owned_gateway_pid():
    pid_path = LOCAL / "server.pid"
    try:
        pid = int(pid_path.read_text())
        if pid <= 0:
            return None
        if os.name == "nt":
            query = f"(Get-CimInstance Win32_Process -Filter 'ProcessId = {pid}').CommandLine"
            command = subprocess.check_output(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", query], text=True)
        else:
            command = subprocess.check_output(["ps", "-p", str(pid), "-o", "command="], text=True)
    except (OSError, ValueError, subprocess.CalledProcessError):
        return None
    return pid if str(ROOT / "server" / "milo_server.py") in command else None


try:
    current = health()
except (OSError, ValueError):
    current = None
if current is not None:
    provider_changed = current["provider"] != provider
    if provider_changed and not args.switch_provider:
        raise SystemExit("The gateway uses another provider. Rerun with --switch-provider to change where requests are sent.")
    if provider_changed or current.get("version") != GATEWAY_VERSION or current.get("model") != env.get("AMELIVO_MODEL"):
        pid = owned_gateway_pid()
        if pid is None:
            raise SystemExit("The running gateway is not owned by this launcher. Stop it before starting Amelivo.")
        os.kill(pid, 15)
        time.sleep(1)
        current = None
if current is None:
    process = subprocess.Popen(
        [sys.executable, str(ROOT / "server/milo_server.py")], env=env,
        stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        creationflags=subprocess.DETACHED_PROCESS if os.name == "nt" else 0,
        start_new_session=os.name != "nt",
    )
    (LOCAL / "server.pid").write_text(str(process.pid))
    for _ in range(20):
        try:
            time.sleep(0.3)
            current = health()
            break
        except Exception:
            continue
    else:
        raise SystemExit("Could not start Amelivo gateway. Check whether port 8765 is already occupied.")
if current["provider"] != provider or current.get("model") != env.get("AMELIVO_MODEL"):
    raise SystemExit("The gateway did not start with the selected provider and model.")

sdk = Path(os.environ.get("ANDROID_SDK_ROOT", str(Path.home() / "Library/Android/sdk")))
if args.server_only:
    print(f"Amelivo gateway is ready: {current['provider']} / {current['model']}.")
    raise SystemExit(0)
adb = str(sdk / "platform-tools/adb")
devices = subprocess.check_output([adb, "devices"], text=True)
serials = [line.split()[0] for line in devices.splitlines()[1:] if line.strip().endswith("\tdevice")]
if not serials:
    raise SystemExit("AI server is ready. Connect an unlocked phone with USB debugging, approve the phone's prompt, then run this launcher again.")
travel_apk = ROOT / "travel-demo/build/outputs/apk/debug/travel-demo-debug.apk"
for serial in serials:
    base = [adb, "-s", serial]
    subprocess.run(base + ["install", "-r", str(apk)], check=True, stdout=subprocess.DEVNULL)
    if args.with_daytrip:
        subprocess.run(base + ["install", "-r", str(travel_apk)], check=True, stdout=subprocess.DEVNULL)
    subprocess.run(base + ["reverse", "tcp:8765", "tcp:8765"], check=True, stdout=subprocess.DEVNULL)
    subprocess.run(base + ["shell", "am", "broadcast", "-n", "org.milo.prototype/.SetupReceiver", "--es", "endpoint", "http://127.0.0.1:8765", "--es", "token", config["token"], "--es", "provider", provider], check=True, stdout=subprocess.DEVNULL)
    subprocess.run(base + ["shell", "am", "start", "-n", "org.milo.prototype/.MainActivity"], check=True, stdout=subprocess.DEVNULL)
print(f"Amelivo is ready on {len(serials)} Android device(s). AI: {current['provider']} / {current['model']}. Keep the computer and device connection active.")
