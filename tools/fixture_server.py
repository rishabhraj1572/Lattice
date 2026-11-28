#!/usr/bin/env python3
"""External deterministic UI/benchmark fixture. Never bundled with Lattice.

Bind loopback only. Run `python3 tools/fixture_server.py`, use
http://10.0.2.2:4103 on the emulator, and explicitly allow private HTTP.
All content is synthetic and conspicuously labelled as a test fixture.
"""
import copy
import fnmatch
import json
import queue
import socket
import threading
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

LOCK = threading.RLock()
CLIENTS = []
SESSIONS = {}
MESSAGES = {}
FORMS = {}
APPROVALS = []
ACTIVE = set()
RUNS = {}
ACKS = {}
SNAPSHOTS = {}
REVERTS = {}
STREAM_CONFIG = {}
METRICS = {}
OFFLINE = False
TRANSPORT_DOWN_UNTIL = 0
PATHS = ["/api/session", "/api/command", "/api/skill", "/api/session/{sessionID}/diff"]


def openapi():
    properties = {"metadata": {"type": "object"}, "permissions": {"type": "array"}}
    operation = {"requestBody": {"content": {"application/json": {"schema": {"type": "object", "properties": properties}}}}}
    paths = {x: {} for x in PATHS}
    paths["/api/session"] = {"post": operation}
    paths["/api/session/{sessionID}"] = {"patch": operation}
    paths["/api/session/{sessionID}/prompt"] = {"post": {"requestBody": {"content": {"application/json": {"schema": {
        "type": "object", "properties": {"id": {"type": "string"}, "text": {"type": "string"}, "files": {"type": "array"}}}}}}}}
    paths["/api/session/{sessionID}/revert/stage"] = {"post": {}}
    paths["/api/session/{sessionID}/revert/commit"] = {"post": {}}
    return {"paths": paths}


def now():
    return int(time.time() * 1000)


def emit(kind, **data):
    METRICS["events"] = METRICS.get("events", 0) + 1
    event = {"id": "evt_" + uuid.uuid4().hex, "type": kind, "created": now(), "data": data}
    for client in list(CLIENTS):
        client.put(event)


def session(sid, title, updated=None):
    return {"id": sid, "title": title, "location": {"directory": "/fixture/lattice"},
            "agent": "build", "model": {"id": "fixture-model", "providerID": "fixture"},
            "time": {"created": now(), "updated": updated or now()}, "projectID": "prj_fixture"}


def user(mid, text, tick=0):
    return {"id": mid, "type": "user", "text": text, "time": {"created": now() + tick}}


def assistant(mid, text, tick=1, tool=False):
    content = [{"type": "text", "text": text}]
    if tool:
        content.insert(0, {"type": "tool", "id": "tool_fixture", "name": "read", "state": {
            "status": "completed", "input": {"path": "README.md"},
            "content": [{"type": "text", "text": "Synthetic test data. No real files were read."}]}})
    return {"id": mid, "type": "assistant", "agent": "build", "model": {"id": "fixture-model", "providerID": "fixture"},
            "time": {"created": now() + tick}, "content": content}


def reset():
    with LOCK:
        for run in RUNS.values(): run["gate"].set()
        for ack in ACKS.values(): ack["gate"].set()
        for snapshot in SNAPSHOTS.values(): snapshot["gate"].set()
        ACKS.clear(); REVERTS.clear()
        SNAPSHOTS.clear()
        RUNS.clear(); STREAM_CONFIG.clear(); METRICS.clear()
        SESSIONS.clear(); MESSAGES.clear(); FORMS.clear(); APPROVALS.clear(); ACTIVE.clear()
        for i in range(240):
            sid = f"ses_fixture_{i:03d}"
            SESSIONS[sid] = session(sid, f"Fixture conversation {i:03d}", now() - i * 3600000)
            MESSAGES[sid] = []
        sid = "ses_fixture_000"
        SESSIONS[sid]["title"] = "Designing a calmer workspace"
        MESSAGES[sid] = [user("msg_001", "Help me sketch a focused Android workspace."), assistant("msg_002",
            "## A little less noise\n\nA great workspace puts **the conversation first**. Keep the navigation familiar, the tools close, and the details out of the way until they’re useful.\n\n- One clear composer\n- History that follows you\n- Thoughtful, native interactions\n\n> Start small. Make the everyday moments feel good.\n\nThis is synthetic UI test content, not a live model response.", tool=True)]
        sid = "ses_fixture_001"; SESSIONS[sid]["title"] = "Code, tables & streaming"
        MESSAGES[sid] = [user("msg_011", "Show me a small Kotlin example and a comparison."), assistant("msg_012",
            "### A single source of truth\n\n```kotlin\ndata class Workspace(\n    val name: String,\n    val connected: Boolean\n)\n```\n\n| Layer | Responsibility |\n|---|---|\n| Compose | Native interface |\n| StateFlow | Observable state |\n| Room | Offline history |\n\n**Fixture content:** deterministic rendering test, not live inference.")]
        sid = "ses_fixture_002"; SESSIONS[sid]["title"] = "300-message performance fixture"
        MESSAGES[sid] = [user(f"msg_large_{i:04d}", f"Synthetic user turn {i // 2 + 1}", i) if i % 2 == 0 else
                         assistant(f"msg_large_{i:04d}", f"## Synthetic answer {i // 2 + 1}\n\nA deliberately long conversation tests stable item keys, native selection, caching and scroll behavior.\n\n- Server-authoritative history\n- No production mock responses\n- Deterministic test-only content", i) for i in range(300)]
        sid = "ses_fixture_003"; SESSIONS[sid]["title"] = "Review a workspace approval"
        MESSAGES[sid] = [user("msg_031", "A synthetic permission and form for UI verification.")]
        APPROVALS.append({"id": "per_fixture", "sessionID": sid, "action": "write", "resources": ["/fixture/lattice/README.md"], "message": "Synthetic approval. No real file will be changed."})
        FORMS[sid] = [{"id": "form_fixture", "sessionID": sid, "title": "Plan your next step", "fields": [
            {"key": "goal", "type": "string", "title": "What should we focus on?", "required": True},
            {"key": "detail", "type": "boolean", "title": "Include a detailed plan", "default": False},
            {"key": "steps", "type": "integer", "title": "Number of steps", "minimum": 1, "maximum": 10,
             "when": [{"key": "detail", "op": "eq", "value": True}]}]}]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *_):
        pass  # No prompts, secrets or request payloads in logs.

    def respond(self, value=None, status=200):
        data = b"" if status == 204 else json.dumps(value).encode()
        self.send_response(status); self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data))); self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        self.route()

    def do_POST(self):
        self.route()

    def do_PATCH(self):
        self.route()

    def do_DELETE(self):
        self.route()

    def route(self):
        global OFFLINE, TRANSPORT_DOWN_UNTIL
        url = urlparse(self.path); p = url.path; q = parse_qs(url.query)
        data = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or b"{}")
        if not p.startswith("/test/") and time.monotonic() < TRANSPORT_DOWN_UNTIL:
            self.drop_connection()
            return
        if p == "/api/event":
            client = queue.Queue(); CLIENTS.append(client)
            self.send_response(200); self.send_header("Content-Type", "text/event-stream")
            self.send_header("Cache-Control", "no-cache"); self.end_headers()
            client.put({"type": "server.connected"})
            try:
                while True:
                    try:
                        event = client.get(timeout=1)
                        if event is None:
                            self.drop_connection()
                            break
                        frame = "data: " + json.dumps(event) + "\n\n"
                    except queue.Empty: frame = ": keepalive\n\n"
                    self.wfile.write(frame.encode()); self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError):
                pass
            finally:
                CLIENTS.remove(client)
            return
        message_parts = p.strip("/").split("/")
        if self.command == "POST" and len(message_parts) == 4 and message_parts[:2] == ["api", "session"] and message_parts[3] == "prompt":
            # Waiting for an ACK must not block SSE, snapshots, controls or other prompts.
            return self.prompt(message_parts[2], data)
        # Capture independent resources before waiting: tests may complete newer
        # reads/events while an older HTTP response is deliberately held.
        is_detail = len(message_parts) == 3 and message_parts[:2] == ["api", "session"] and message_parts[2] != "active"
        is_form = len(message_parts) == 4 and message_parts[:2] == ["api", "session"] and message_parts[3] == "form"
        is_target = len(message_parts) == 5 and message_parts[:2] == ["api", "session"] and message_parts[3] == "message"
        if self.command == "GET" and (is_detail or is_form or is_target or p == "/api/permission/request"):
            with LOCK:
                if OFFLINE: return self.respond({"error": "test unavailable"}, 503)
                sid = message_parts[2] if p != "/api/permission/request" else ""
                if sid and sid not in SESSIONS: return self.respond({"error": "not found"}, 404)
                if is_detail:
                    value = SESSIONS[sid]; metric = "sessionReads"
                elif is_form:
                    value = FORMS.get(sid, []); metric = "formReads"
                elif is_target:
                    value = next((m for m in MESSAGES[sid] if m["id"] == message_parts[4]), None); metric = "targetedMessageReads"
                    if value is None: return self.respond({"error": "not found"}, 404)
                else:
                    value = APPROVALS; metric = "approvalReads"
                METRICS[metric] = METRICS.get(metric, 0) + 1
                value = copy.deepcopy(value)
                snapshot = None
                if STREAM_CONFIG.get("holdRead") == p:
                    STREAM_CONFIG.pop("holdRead")
                    snapshot = {"sessionID": sid, "gate": threading.Event()}
                    snapshot_id = uuid.uuid4().hex; SNAPSHOTS[snapshot_id] = snapshot
            if snapshot is not None:
                snapshot["gate"].wait(60)
                with LOCK:
                    if SNAPSHOTS.get(snapshot_id) is not snapshot: return self.drop_connection()
                    SNAPSHOTS.pop(snapshot_id)
            return self.respond({"data": value})
        if len(message_parts) == 4 and message_parts[:2] == ["api", "session"] and message_parts[3] == "message":
            with LOCK:
                if OFFLINE: return self.respond({"error": "test unavailable"}, 503)
                sid = message_parts[2]
                if sid not in MESSAGES: return self.respond({"error": "not found"}, 404)
                METRICS["messageReads"] = METRICS.get("messageReads", 0) + 1
                if sid in ACTIVE: METRICS["activeMessageReads"] = METRICS.get("activeMessageReads", 0) + 1
                rows = copy.deepcopy(list(reversed(MESSAGES[sid])))
                delay_ms = min(int(STREAM_CONFIG.pop("delaySnapshotMs", 0)), 3000)
                snapshot = None
                if STREAM_CONFIG.pop("holdSnapshot", False):
                    snapshot = {"sessionID": sid, "gate": threading.Event()}
                    snapshot_id = uuid.uuid4().hex
                    SNAPSHOTS[snapshot_id] = snapshot
            # Deliberately stale snapshots exercise races without blocking concurrent events.
            if snapshot is not None:
                snapshot["gate"].wait(60)
                with LOCK:
                    # Reset invalidates old responses instead of leaking them into the next test.
                    if SNAPSHOTS.get(snapshot_id) is not snapshot: return self.drop_connection()
                    SNAPSHOTS.pop(snapshot_id)
            if delay_ms: time.sleep(delay_ms / 1000)
            return self.page(rows, q)
        if self.command == "GET" and p == "/api/session":
            with LOCK:
                if OFFLINE: return self.respond({"error": "test unavailable"}, 503)
                archived = q.get("archived", ["false"])[0] == "true"
                METRICS["historyReads"] = METRICS.get("historyReads", 0) + 1
                search = q.get("search", [""])[0].casefold(); directory = q.get("directory", [""])[0]
                rows = copy.deepcopy(sorted([s for s in SESSIONS.values() if bool(s["time"].get("archived")) == archived
                                    and (not directory or s["location"]["directory"] == directory)
                                    and (not search or search in s["title"].casefold() or any(search in m.get("text", "").casefold() for m in MESSAGES[s["id"]]))],
                                   key=lambda s: (s["time"]["updated"], s["id"]), reverse=True))
                snapshot = None
                if STREAM_CONFIG.get("holdRead") == p:
                    STREAM_CONFIG.pop("holdRead")
                    snapshot = {"sessionID": "", "gate": threading.Event()}
                    snapshot_id = uuid.uuid4().hex; SNAPSHOTS[snapshot_id] = snapshot
            if snapshot is not None:
                snapshot["gate"].wait(60)
                with LOCK:
                    if SNAPSHOTS.get(snapshot_id) is not snapshot: return self.drop_connection()
                    SNAPSHOTS.pop(snapshot_id)
            return self.page(rows, q)
        with LOCK:
            if p == "/test/reset": OFFLINE = False; TRANSPORT_DOWN_UNTIL = 0; reset(); return self.respond({"ok": True})
            if p == "/test/config":
                if data.get("ackMode", "normal") not in ("normal", "hold", "drop", "hold-drop", "reject"):
                    return self.respond({"error": "invalid ackMode"}, 400)
                STREAM_CONFIG.update({k: v for k, v in data.items() if k in ("scenario", "holdPhases", "correction", "delaySnapshotMs", "holdSnapshot", "holdRead", "ackMode", "rejectModel", "rejectStatus")})
                return self.respond({"ok": True})
            if p == "/test/update":
                sid = data["sessionID"]
                if sid not in SESSIONS: return self.respond({"error": "not found"}, 404)
                if "title" in data: SESSIONS[sid]["title"] = data["title"]
                if "messages" in data: MESSAGES[sid] = copy.deepcopy(data["messages"])
                if "message" in data:
                    message = copy.deepcopy(data["message"])
                    MESSAGES[sid] = [m for m in MESSAGES[sid] if m["id"] != message["id"]] + [message]
                if "forms" in data: FORMS[sid] = copy.deepcopy(data["forms"])
                if "approvals" in data: APPROVALS[:] = copy.deepcopy(data["approvals"])
                SESSIONS[sid]["time"]["updated"] = now()
                for event in data.get("events", []):
                    event = dict(event)
                    event.setdefault("id", "evt_" + uuid.uuid4().hex); event.setdefault("created", now())
                    METRICS["events"] = METRICS.get("events", 0) + 1
                    for client in list(CLIENTS): client.put(event)
                return self.respond({"ok": True})
            if p == "/test/release-snapshot":
                released = 0
                for snapshot in SNAPSHOTS.values():
                    if not data.get("sessionID") or snapshot["sessionID"] == data["sessionID"]:
                        snapshot["gate"].set(); released += 1
                return self.respond({"ok": True, "released": released})
            if p == "/test/release-ack":
                released = 0
                for ack in ACKS.values():
                    if not data.get("sessionID") or ack["sessionID"] == data["sessionID"]:
                        ack["gate"].set(); released += 1
                return self.respond({"ok": True, "released": released})
            if p == "/test/release":
                for run in RUNS.values():
                    if not data.get("phase") or run.get("phase") == data["phase"]: run["gate"].set()
                return self.respond({"ok": True})
            if p == "/test/metrics": return self.respond(dict(METRICS, active=len(ACTIVE), eventClients=len(CLIENTS), phases=[r.get("phase", "") for r in RUNS.values()], pendingAcks=len(ACKS), pendingSnapshots=len(SNAPSHOTS)))
            if p == "/test/offline": OFFLINE = bool(data.get("offline")); return self.respond({"ok": True})
            if p == "/test/drop":
                TRANSPORT_DOWN_UNTIL = time.monotonic() + min(float(data.get("seconds", 4)), 15)
                for client in list(CLIENTS): client.put(None)
                return self.respond({"ok": True, "clients": len(CLIENTS)})
            if p == "/test/mutate":
                sid = data["sessionID"]
                SESSIONS[sid].update(title="Changed while disconnected")
                SESSIONS[sid]["time"]["updated"] = now()
                MESSAGES[sid] += [user("msg_missed_user", "A turn from the other client"),
                                  assistant("msg_missed_answer", "Recovered authoritative answer; no replay required.")]
                return self.respond({"ok": True})  # Deliberately no replay/event log.
            if p == "/test/finish":
                sid = data["sessionID"]
                run = RUNS.pop(sid, None)
                if run: run["gate"].set()
                ACTIVE.discard(sid)
                for message in MESSAGES.get(sid, [])[-1:]:
                    if message.get("type") == "assistant": message["time"]["completed"] = now()
                if not data.get("silent"):
                    outcome = data.get("outcome", "failed")
                    if outcome not in ("failed", "succeeded", "interrupted"): return self.respond({"error": "invalid outcome"}, 400)
                    emit("session.execution." + outcome, sessionID=sid)
                    emit("session.idle", sessionID=sid)
                return self.respond({"ok": True})
            if OFFLINE: return self.respond({"error": "test unavailable"}, 503)
            if p == "/api/info": return self.respond({"version": "2.2.6-fixture"})
            if p == "/openapi.json": return self.respond(openapi())
            if p == "/api/model": return self.respond([{"id": "fixture-model", "providerID": "fixture", "name": "Fixture model", "enabled": True, "variants": [{"id": "thoughtful"}, {"id": "fast"}], "limit": {"context": 128000}}])
            if p == "/api/agent": return self.respond([{"id": "build", "name": "Build", "description": "Synthetic UI fixture agent"}, {"id": "plan", "name": "Plan", "description": "Read-only planning fixture"}])
            if p == "/api/project": return self.respond([{"id": "prj_fixture", "name": "Lattice test workspace", "canonical": "/fixture/lattice"}])
            if p in ("/api/command", "/api/skill"): return self.respond([])
            if p == "/api/session/active":
                METRICS["activeReads"] = METRICS.get("activeReads", 0) + 1
                return self.respond({"data": {sid: {} for sid in ACTIVE}})
            if p == "/api/permission/request":
                METRICS["approvalReads"] = METRICS.get("approvalReads", 0) + 1
                return self.respond({"data": APPROVALS})
            if p == "/api/session":
                if self.command == "POST":
                    sid = "ses_" + uuid.uuid4().hex; SESSIONS[sid] = session(sid, "New fixture conversation"); MESSAGES[sid] = []
                    for key in ("model", "agent", "metadata", "permissions"):
                        if key in data: SESSIONS[sid][key] = copy.deepcopy(data[key])
                    emit("session.created", sessionID=sid); return self.respond({"data": SESSIONS[sid]})
            parts = p.strip("/").split("/")
            if len(parts) < 3 or parts[:2] != ["api", "session"] or parts[2] not in SESSIONS: return self.respond({"error": "not found"}, 404)
            sid = parts[2]; s = SESSIONS[sid]; action = parts[3] if len(parts) > 3 else ""
            if not action:
                if self.command == "PATCH":
                    if sid in ACTIVE and any(k in data for k in ("metadata", "permissions")): return self.respond({"error": "active"}, 409)
                    if "title" in data: s["title"] = data["title"]
                    if "archived" in data: s["time"]["archived"] = now() if data["archived"] else 0
                    for key in ("metadata", "permissions"):
                        if key in data: s[key] = copy.deepcopy(data[key])
                    emit("session.renamed", sessionID=sid); return self.respond(status=204)
                if self.command == "DELETE":
                    del SESSIONS[sid]; MESSAGES.pop(sid, None); emit("session.deleted", sessionID=sid); return self.respond(status=204)
                return self.respond({"data": s})
            if action == "form":
                if len(parts) > 4: FORMS[sid] = []; emit("form.replied", sessionID=sid); return self.respond(status=204)
                return self.respond({"data": FORMS.get(sid, [])})
            if action == "permission":
                if len(parts) == 4 and self.command == "POST":
                    effect = "ask"
                    for rule in s.get("permissions", []):
                        if fnmatch.fnmatchcase(data["action"], rule["action"]) and all(fnmatch.fnmatchcase(r, rule["resource"]) for r in data.get("resources", [])):
                            effect = rule["effect"]
                    rid = "per_" + uuid.uuid4().hex
                    if effect == "ask":
                        APPROVALS.append({"id": rid, "sessionID": sid, "action": data["action"], "resources": data.get("resources", []), "message": "Synthetic policy evaluation; no tool executed."})
                        emit("permission.requested", sessionID=sid)
                    return self.respond({"data": {"id": rid, "effect": effect}})
                if len(parts) == 4: return self.respond({"data": [a for a in APPROVALS if a["sessionID"] == sid]})
                APPROVALS[:] = [a for a in APPROVALS if a["id"] != parts[4]]; emit("permission.replied", sessionID=sid); return self.respond(status=204)
            if action == "diff": return self.respond({"data": [{"file": "README.md", "diff": "--- a/README.md\n+++ b/README.md\n@@ -1 +1 @@\n-Old fixture heading\n+New fixture heading"}]})
            if action == "revert":
                if sid in ACTIVE: return self.respond({"error": "active"}, 409)
                if len(parts) == 5 and parts[4] == "stage":
                    boundary = data.get("messageID")
                    if data.get("files") is not False or not any(m["id"] == boundary for m in MESSAGES[sid]):
                        return self.respond({"error": "invalid boundary"}, 400)
                    REVERTS[sid] = boundary
                    METRICS["revertStages"] = METRICS.get("revertStages", 0) + 1
                    return self.respond({"data": {"messageID": boundary}})
                if len(parts) == 5 and parts[4] == "commit":
                    boundary = REVERTS.pop(sid, None)
                    if boundary is None: return self.respond({"error": "no staged revert"}, 400)
                    index = next(i for i, m in enumerate(MESSAGES[sid]) if m["id"] == boundary)
                    MESSAGES[sid] = MESSAGES[sid][:index]
                    METRICS["revertCommits"] = METRICS.get("revertCommits", 0) + 1
                    return self.respond(status=204)
            if action in ("model", "agent"):
                if action == "model" and STREAM_CONFIG.get("rejectModel"):
                    return self.respond({"error": "synthetic model preparation failure"}, 503)
                s[action] = data[action]; return self.respond(status=204)
            if action == "fork":
                original = MESSAGES[sid]; before = data.get("before"); end = next((i for i, m in enumerate(original) if m["id"] == before), len(original))
                if not original: return self.respond({"error": "cannot fork an empty session"}, 400)
                boundary = {"type": "before", "messageID": before} if before else {"type": "through", "messageID": original[-1]["id"]}
                child = "ses_" + uuid.uuid4().hex; SESSIONS[child] = copy.deepcopy(s)
                SESSIONS[child].pop("parentID", None)
                SESSIONS[child].update(id=child, fork={"sessionID": sid, "boundary": boundary}, title=s["title"] + " (branch)")
                MESSAGES[child] = copy.deepcopy(original[:end]); emit("session.created", sessionID=child)
                return self.respond({"data": SESSIONS[child]})
            if action == "interrupt":
                METRICS["interrupts"] = METRICS.get("interrupts", 0) + 1
                run = RUNS.pop(sid, None)
                if run: run["gate"].set()
                ACTIVE.discard(sid)
                for message in MESSAGES[sid][-1:]:
                    if message.get("type") == "assistant": message["time"]["completed"] = now()
                emit("session.execution.interrupted", sessionID=sid); emit("session.idle", sessionID=sid)
                return self.respond(status=204)
            return self.respond(status=204)

    def prompt(self, sid, data):
        with LOCK:
            if OFFLINE: return self.respond({"error": "test unavailable"}, 503)
            if sid not in SESSIONS: return self.respond({"error": "not found"}, 404)
            METRICS["promptRequests"] = METRICS.get("promptRequests", 0) + 1
            config = copy.deepcopy(STREAM_CONFIG)
            mode = config.get("ackMode", "normal")
            if mode == "reject":
                METRICS["promptRejects"] = METRICS.get("promptRejects", 0) + 1
                return self.respond({"error": "synthetic prompt rejection"}, int(config.get("rejectStatus", 503)))
            mid = data.get("id") or "msg_" + uuid.uuid4().hex
            if any(m["id"] == mid for messages in MESSAGES.values() for m in messages):
                return self.respond({"error": "duplicate id"}, 409)
            message = user(mid, data["text"])
            message["files"] = copy.deepcopy(data.get("files", []))
            MESSAGES[sid].append(message); ACTIVE.add(sid)
            METRICS["promptsAccepted"] = METRICS.get("promptsAccepted", 0) + 1
            METRICS.setdefault("promptVariants", []).append(SESSIONS[sid].get("model", {}).get("variant", ""))
            emit("session.inbox.delivered", sessionID=sid, inboxID=mid)
            run = {"token": uuid.uuid4().hex, "gate": threading.Event(), "phase": ""}; RUNS[sid] = run
            ack = {"sessionID": sid, "gate": threading.Event()}
            if mode in ("hold", "hold-drop"): ACKS[mid] = ack
        threading.Thread(target=stream, args=(sid, run, config), daemon=True).start()
        drop = mode in ("drop", "hold-drop")
        if mode in ("hold", "hold-drop"):
            ack["gate"].wait(60)
            with LOCK:
                # Reset releases waiting handlers without leaking an old response into a new test.
                if ACKS.get(mid) is not ack: drop = True
                else: ACKS.pop(mid)
        if drop:
            with LOCK: METRICS["acksDropped"] = METRICS.get("acksDropped", 0) + 1
            return self.drop_connection()
        try:
            self.respond({"data": {"id": mid}})
        except (BrokenPipeError, ConnectionResetError):
            pass  # A cancelled test request is not retried or logged with its prompt.

    def page(self, rows, q):
        start = int(q.get("cursor", [0])[0]); limit = int(q.get("limit", [100])[0]); end = start + limit
        return self.respond({"data": rows[start:end], "cursor": {"next": str(end) if end < len(rows) else None, "previous": None}})

    def drop_connection(self):
        self.close_connection = True
        try: self.connection.shutdown(socket.SHUT_RDWR)
        except OSError: pass
        self.connection.close()


def stream(sid, run, config):
    mid = "msg_" + uuid.uuid4().hex
    text = "This is a **synthetic streaming fixture**, served outside the app.\n\nYour native conversation, history and controls are ready for testing."
    scenario = config.get("scenario", "normal")
    if scenario in ("long", "high-rate"):
        text = "# Synthetic long response\n\n" + "".join(f"## Section {i + 1}\n\nParagraph {i + 1}: native streaming must preserve **exact text**, Unicode 👩🏽‍💻 café, and the reader’s position.\n\n" for i in range(32)) + "FINAL SERVER LINE · complete.\n"
    final = text if not config.get("correction") else text + "\nAuthoritative correction: final server text wins.\n"
    def alive(): return RUNS.get(sid) is run and sid in ACTIVE and sid in MESSAGES
    def pause(phase):
        with LOCK:
            if not alive(): return False
            run["phase"] = phase; run["gate"].clear()
        if phase in config.get("holdPhases", []): run["gate"].wait(60)
        with LOCK: return alive()
    def event(kind, **values): emit(kind, sessionID=sid, assistantMessageID=mid, **values)
    message = assistant(mid, ""); message["content"] = []
    with LOCK:
        if not alive(): return
        MESSAGES[sid].append(message)
        emit("session.execution.started", sessionID=sid)
        event("session.step.started", started=message["time"]["created"])
    if not pause("start"): return
    if scenario == "activity":
        reasoning = {"type": "reasoning", "text": "", "time": {"created": now()}}
        with LOCK:
            message["content"].append(reasoning); event("session.reasoning.started", ordinal=0)
        for delta in ("Checking synthetic constraints. ", "This is a provider-exposed summary, ", "not hidden reasoning."):
            time.sleep(.12)
            with LOCK:
                if not alive(): return
                reasoning["text"] += delta; event("session.reasoning.delta", ordinal=0, delta=delta)
        if not pause("reasoning"): return
        with LOCK:
            reasoning["time"]["completed"] = now(); event("session.reasoning.ended", ordinal=0, text=reasoning["text"])
            tool = {"type": "tool", "id": "tool_activity", "name": "read", "time": {"created": now(), "ran": now()},
                    "state": {"status": "running", "input": {"path": "/synthetic/README.md"}, "metadata": {"title": "Reading synthetic fixture"}}}
            message["content"].append(tool)
            event("session.tool.input.started", id=tool["id"], name="read")
            event("session.tool.called", id=tool["id"], input=tool["state"]["input"])
            event("session.tool.progress", id=tool["id"], metadata=tool["state"]["metadata"])
        if not pause("tool"): return
        time.sleep(.15)
        with LOCK:
            if not alive(): return
            tool["time"]["completed"] = now(); tool["state"].update(status="error", error={"message": "Synthetic tool failure; no real file was read."})
            event("session.tool.failed", id=tool["id"], error=tool["state"]["error"])
    with LOCK:
        if not alive(): return
        ordinal = len(message["content"]); block = {"type": "text", "text": ""}; message["content"].append(block)
        event("session.text.started", ordinal=ordinal)
    chunk = 3 if scenario == "high-rate" else 28 if scenario == "long" else 7
    interval = .001 if scenario == "high-rate" else .025 if scenario == "long" else .06
    for offset in range(0, len(text), chunk):
        time.sleep(interval)
        with LOCK:
            if not alive(): return
            delta = text[offset:offset + chunk]; block["text"] += delta
            event("session.text.delta", ordinal=ordinal, delta=delta)
        if offset >= len(text) // 3 and run["phase"] != "text":
            if not pause("text"): return
    if not pause("final"): return
    with LOCK:
        if not alive(): return
        block["text"] = final; event("session.text.ended", ordinal=ordinal, text=final)
        # An intentionally late duplicate cannot corrupt the authoritative final payload.
        event("session.text.delta", ordinal=ordinal, delta=" SHOULD NOT APPEAR")
        message["time"]["completed"] = now()
        event("session.step.ended", finish="stop")
        event("session.message.content.updated", content=copy.deepcopy(message["content"]))
        ACTIVE.discard(sid); RUNS.pop(sid, None)
        emit("session.execution.succeeded", sessionID=sid); emit("session.idle", sessionID=sid)


if __name__ == "__main__":
    reset()
    print("Lattice external UI fixture listening at 127.0.0.1:4103", flush=True)
    ThreadingHTTPServer(("127.0.0.1", 4103), Handler).serve_forever()
