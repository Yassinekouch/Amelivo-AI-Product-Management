"""Live provider regression over public screen fixtures; does not operate a phone.

Keys come from the process environment or hidden terminal input, never source files or logs.
"""
import argparse
import getpass
import json
import os
from pathlib import Path
import subprocess
import sys
import time
import urllib.request


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--provider", choices=("agnes", "openai", "ollama"), default=os.environ.get("AMELIVO_PROVIDER", "ollama"))
    parser.add_argument("--model", default=os.environ.get("AMELIVO_MODEL"))
    parser.add_argument("--start-gateway", action="store_true", help="After checks pass, replace only this project's owned gateway.")
    parser.add_argument("--only", choices=("font", "volume", "exposure", "save"))
    parser.add_argument("--diagnostics", action="store_true", help="Print model decisions for these public synthetic fixtures only.")
    args = parser.parse_args()
    os.environ["AMELIVO_PROVIDER"] = args.provider
    if args.model:
        os.environ["AMELIVO_MODEL"] = args.model
    if args.provider != "ollama":
        name = "AGNES_API_KEY" if args.provider == "agnes" else "OPENAI_API_KEY"
        if not os.environ.get(name):
            os.environ[name] = getpass.getpass("API key (hidden): ")
    import milo_server as m
    actual_model = m.model_json
    recent_decisions = []
    def traced_model(*positional, **named):
        raw = actual_model(*positional, **named)
        recent_decisions.append(raw)
        del recent_decisions[:-4]
        if args.diagnostics:
            print("PUBLIC FIXTURE MODEL:", raw, flush=True)
        return raw
    m.model_json = traced_model
    if args.diagnostics:
        actual_post = m.post_json
        def traced_transport(*positional, **named):
            result = actual_post(*positional, **named)
            for choice in result.get("choices", []):
                if not choice.get("message", {}).get("content"):
                    print("EMPTY PROVIDER OUTPUT:", {"finish_reason": choice.get("finish_reason"),
                        "completion_tokens": result.get("usage", {}).get("completion_tokens"),
                        "message_fields": list(choice.get("message", {}))}, flush=True)
            return result
        m.post_json = traced_transport

    results = []
    def observe(goal, label, values, direction):
        session = ""
        for index, value in enumerate(values):
            event = {"type": "start", "goal": goal, "on_current_screen": True} if not session else {"type": "tool_result", "outcome": "check"}
            payload = {"provider": m.PROVIDER, "session": session, "event": event, "package": "org.example.public.controls",
                       "labels": [label], "controls": [label], "sliders": [label], "slider_positions": {label: value}, "slider_axes": {label: "horizontal"}}
            turn = m.AGENT.handle(payload)
            session = turn["session"]
            finished = index == len(values) - 1
            if (turn["tool"] == "finish") != finished or not finished and turn["args"].get("action") != "adjust":
                print("PUBLIC FIXTURE FAILURE DECISIONS:", json.dumps(recent_decisions[-2:], ensure_ascii=False), flush=True)
            assert (turn["tool"] == "finish") == finished, f"{label} observation {index}: expected {'finish' if finished else 'continue'}, got {turn['tool']}"
            if not finished:
                assert turn["args"].get("action") == "adjust" and turn["args"].get("target") == label, f"{label}: no grounded adjustment ({turn['args'].get('action')})"
            state = m.AGENT.sessions[session].task_state
            assert state["contract"]["criteria"][0]["comparison"] == direction, f"{label}: measurable goal was not recognized"
            assert state["baseline"][0]["value"] == values[0], f"{label}: baseline changed"
            print(f"PASS: {label}, observation {index}, {'completed' if finished else 'continuing'}", flush=True)
        m.AGENT.handle({"provider": m.PROVIDER, "session": session, "event": {"type": "end"}})
        results.append({"scenario": label, "observations": len(values), "result": "passed"})

    if args.only in (None, "font"):
        observe("Make the text bigger", "Font size", [33, 33, 17, 66], "increase")
    if args.only in (None, "volume"):
        observe("Lower the media volume", "Media volume", [70, 70, 80, 40], "decrease")
    if args.only in (None, "exposure"):
        observe("Increase the exposure compensation setting", "Exposure compensation", [40, 60], "increase")
    if args.only not in (None, "save"):
        if args.start_gateway:
            raise ValueError("Run the full regression before starting the gateway")
        return
    goal = "Save the draft named Weekend plan"
    first = m.AGENT.handle({"provider": m.PROVIDER, "event": {"type": "start", "goal": goal, "on_current_screen": True},
        "package": "org.example.public.drafts", "labels": ["Title", "Filled field: Title", "Save"], "controls": ["Title", "Save"], "fields": ["Title"]})
    assert first["tool"] == "show_step" and first["args"]["target"] == "Save", "Draft was not guided to the actual save control"
    last = m.AGENT.handle({"provider": m.PROVIDER, "session": first["session"], "event": {"type": "screen"},
        "package": "org.example.public.drafts", "labels": ["Weekend plan", "Saved", "Edit"], "controls": ["Edit"]})
    assert last["tool"] == "finish", "Saved result was not recognized"
    print("PASS: generic saved-state evidence", flush=True)
    results.append({"scenario": "Save a draft", "observations": 2, "result": "passed"})
    root = Path(__file__).resolve().parent.parent
    (root / ".local").mkdir(exist_ok=True)
    (root / ".local/generic-live-report.json").write_text(json.dumps({"gateway_version": m.VERSION, "provider": m.PROVIDER,
        "model": m.MODEL, "scope": "live model with public screen fixtures, not Android end-to-end", "cases": results}, indent=2), encoding="utf-8")
    if args.start_gateway:
        start_gateway(root, m)
    print("Live fixture checks passed. They do not establish arbitrary-task or real-device success.", flush=True)


def start_gateway(root, m):
    config = json.loads((root / ".local/connection.json").read_text(encoding="utf-8"))
    pid_path = root / ".local/server.pid"
    server_path = root / "server/milo_server.py"
    request = urllib.request.Request("http://127.0.0.1:8765/health", headers={"Authorization": "Bearer " + config["token"]})
    try:
        with urllib.request.urlopen(request, timeout=2) as response:
            current = json.load(response)
    except OSError:
        current = None
    if current:
        pid = int(pid_path.read_text())
        if os.name != "nt":
            raise RuntimeError("Restart the owned gateway with tools/start_milo.py on this platform")
        command = subprocess.check_output(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
            f"(Get-CimInstance Win32_Process -Filter 'ProcessId = {pid}').CommandLine"], text=True)
        if str(server_path).replace("\\", "/").lower() not in command.replace("\\", "/").lower():
            raise RuntimeError("The existing gateway is not owned by this checkout; it was left running")
        os.kill(pid, 15)
        time.sleep(1)
    env = os.environ.copy()
    env["AMELIVO_SERVER_TOKEN"] = config["token"]
    child = subprocess.Popen([sys.executable, str(server_path)], env=env, stdin=subprocess.DEVNULL,
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, creationflags=subprocess.DETACHED_PROCESS | subprocess.CREATE_NO_WINDOW)
    pid_path.write_text(str(child.pid))
    for _ in range(30):
        try:
            with urllib.request.urlopen(request, timeout=2) as response:
                health = json.load(response)
            if health.get("version") == m.VERSION:
                print(f"Gateway {m.VERSION} is running with the selected provider.", flush=True)
                return
        except OSError:
            pass
        time.sleep(0.2)
    raise RuntimeError("The new gateway did not become ready")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # No provider error bodies, keys, observations or full tracebacks in the report.
        print(f"LIVE CHECK FAILED: {type(error).__name__} {getattr(error, 'code', '')}: {str(error) if isinstance(error, AssertionError) else 'check model connection or configuration'}", flush=True)
        raise SystemExit(1)
