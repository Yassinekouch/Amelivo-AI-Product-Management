"""Request-local diagnostic events. No bodies, prompts, session IDs or exception messages."""
import json
import re
import time
from contextlib import contextmanager
from contextvars import ContextVar

_current = ContextVar("step_trace", default=None)
_secret = re.compile(r"(?i)https?://\S+|\S+@\S+|\b(?:bearer\s+|sk-)\S+|[\w-]{28,}|\d(?:[\s().+-]*\d){5,}")
_entry = re.compile(r"(?i)\b(?:password|passcode|pin|otp|token|api key|secret|type|enter|write|paste|address|email|phone number|message body)\b")


@contextmanager
def tracing(sink, private, route):
    token = _current.set(dict(sink=sink, private=private, start=time.monotonic(), seq=0, attempt=0, call=0))
    try:
        emit("begin", route=route)
        yield
    except Exception as exc:
        failure("request", exc)
        raise
    finally:
        emit("end")
        _current.reset(token)


def emit(event, **fields):
    state = _current.get()
    if not state or not state["sink"]:
        return
    try:
        state["seq"] += 1
        row = dict(seq=state["seq"], ms=round((time.monotonic()-state["start"])*1000),
                   attempt=state["attempt"], call=state["call"], event=event, **fields)
        state["sink"](json.dumps(row, ensure_ascii=False, separators=(",", ":")))
    except Exception:
        pass  # Diagnostics must never change a task outcome.


def attempt(number):
    if _current.get():
        _current.get()["attempt"] = number
    emit("attempt_start")


def failure(stage, exc):
    fields = {"stage": stage, "exception": type(exc).__name__}
    if isinstance(exc, json.JSONDecodeError):
        fields.update(line=exc.lineno, column=exc.colno, position=exc.pos)
        fields["error"] = exc.msg if exc.msg in (
            "Expecting value", "Extra data", "Expecting ',' delimiter", "Expecting ':' delimiter",
            "Expecting property name enclosed in double quotes", "Unterminated string starting at") else "invalid_json"
    if isinstance(exc, KeyError) and exc.args and str(exc.args[0]) in (
            "answer","action","target","status","criteria","checks","verdict","choices","message","content"):
        fields["missing"] = str(exc.args[0])
    emit("exception", **fields)


def _safe(value, limit=320):
    if not isinstance(value, str):
        return None
    state = _current.get()
    if not state or state["private"].search(value) or _entry.search(value):
        return "[redacted]"
    return _secret.sub("[redacted]", " ".join(value.split()))[:limit]


def decision(event, data, *, writing=False):
    if not _current.get():
        return
    try:
        if not isinstance(data, dict):
            emit(event, invalid_type=type(data).__name__)
            return
        fields = {}
        for key in ("action", "status", "tool", "verdict", "step_issue", "target_id", "failure_reason"):
            if key in data:
                fields[key] = _safe(data[key], 48)
        for key in ("step_valid", "completion_valid", "goal_changed"):
            if key in data:
                fields[key] = data[key] if type(data[key]) is bool else None
        for key in ("answer","target","feedback","reason","outcome_reason","completion_message"):
            if data.get(key):
                fields[key] = "[redacted]" if (writing or data.get("action")=="write") and key!="target" else _safe(data[key])
        for key in ("criteria","checks","bindings","evidence","subgoals"):
            if isinstance(data.get(key), list):
                fields[key+"_count"] = len(data[key])
        if isinstance(data.get("checks"),list):
            fields["satisfied"] = [item.get("satisfied") is True for item in data["checks"][:6] if isinstance(item,dict)]
        emit(event, **fields)
    except Exception:
        emit("diagnostic_unavailable")


def model_start(stage, outcome_only=False):
    if _current.get():
        _current.get()["call"] += 1
    emit("model_start", stage=stage, outcome_only=outcome_only)
