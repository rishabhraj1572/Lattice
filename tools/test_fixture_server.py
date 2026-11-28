#!/usr/bin/env python3
"""Exercise ACK controls on an ephemeral loopback server, never the installed app."""
import http.client
import json
import threading
import time
import unittest
from http.server import ThreadingHTTPServer

import fixture_server as fixture


class AckFixtureTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), fixture.Handler)
        cls.worker = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.worker.start()

    @classmethod
    def tearDownClass(cls):
        fixture.reset()
        cls.server.shutdown(); cls.server.server_close(); cls.worker.join(2)

    def setUp(self):
        fixture.OFFLINE = False
        fixture.reset()

    def request(self, path, body=None):
        connection = http.client.HTTPConnection(*self.server.server_address, timeout=3)
        try:
            connection.request("GET" if body is None else "POST", path, None if body is None else json.dumps(body), {"Content-Type": "application/json"})
            response = connection.getresponse()
            payload = response.read()
            return response.status, json.loads(payload) if payload else None
        finally:
            connection.close()

    def wait_ack(self):
        deadline = time.monotonic() + 2
        while time.monotonic() < deadline:
            with fixture.LOCK:
                if fixture.ACKS: return
            threading.Event().wait(.01)
        self.fail("held ACK was not registered")

    def test_fork_uses_v2_fork_provenance_not_spawn_parent(self):
        status, result = self.request('/api/session/ses_fixture_000/fork', {})
        self.assertEqual(200, status)
        branch = result['data']
        self.assertNotIn('parentID', branch)
        self.assertEqual('ses_fixture_000', branch['fork']['sessionID'])
        original = list(reversed(self.request('/api/session/ses_fixture_000/message')[1]['data']))
        self.assertEqual({'type': 'through', 'messageID': original[-1]['id']}, branch['fork']['boundary'])
        self.assertEqual(list(reversed(original)), self.request(f"/api/session/{branch['id']}/message")[1]['data'])

    def test_fork_before_excludes_boundary_and_later_nodes(self):
        original = list(reversed(self.request('/api/session/ses_fixture_000/message')[1]['data']))
        status, result = self.request('/api/session/ses_fixture_000/fork', {'before': original[1]['id']})
        self.assertEqual(200, status)
        branch = result['data']
        self.assertEqual({'type': 'before', 'messageID': original[1]['id']}, branch['fork']['boundary'])
        self.assertEqual(original[:1], self.request(f"/api/session/{branch['id']}/message")[1]['data'])

    def held_prompt(self, mode="hold"):
        self.request("/test/config", {"ackMode": mode, "holdPhases": ["start"]})
        self.request("/api/session/ses_fixture_004/model", {"model": {"id": "fixture-model", "providerID": "fixture", "variant": "thoughtful"}})
        result = []

        def send():
            try: result.append(self.request("/api/session/ses_fixture_004/prompt", {"text": "Synthetic delayed ACK"}))
            except http.client.RemoteDisconnected: result.append("dropped")

        worker = threading.Thread(target=send, daemon=True); worker.start()
        self.wait_ack()
        return worker, result

    def test_held_ack_does_not_block_history_metrics_or_release(self):
        worker, result = self.held_prompt()
        started = time.monotonic()
        _, snapshot = self.request("/api/session/ses_fixture_004/message")
        _, metrics = self.request("/test/metrics")
        self.assertEqual(1, metrics["pendingAcks"])
        self.assertEqual(1, metrics["promptsAccepted"])
        self.assertEqual(["thoughtful"], metrics["promptVariants"])
        self.assertTrue(any(row.get("text") == "Synthetic delayed ACK" for row in snapshot["data"]))
        self.assertFalse(result)
        self.assertEqual(1, self.request("/test/release-ack", {"sessionID": "ses_fixture_004"})[1]["released"])
        worker.join(2)
        self.assertFalse(worker.is_alive()); self.assertEqual(200, result[0][0])
        self.assertLess(time.monotonic() - started, 2)

    def test_held_drop_keeps_accepted_history_without_retry(self):
        worker, result = self.held_prompt("hold-drop")
        self.request("/test/release-ack", {})
        worker.join(2)
        self.assertEqual(["dropped"], result)
        metrics = self.request("/test/metrics")[1]
        self.assertEqual(1, metrics["promptsAccepted"]); self.assertEqual(1, metrics["acksDropped"])
        self.assertEqual(0, metrics["pendingAcks"])

    def test_rejection_never_accepts_or_starts_a_run(self):
        self.request("/test/config", {"ackMode": "reject"})
        status, _ = self.request("/api/session/ses_fixture_004/prompt", {"text": "Synthetic rejected request"})
        self.assertEqual(503, status)
        metrics = self.request("/test/metrics")[1]
        self.assertEqual(1, metrics["promptRejects"]); self.assertNotIn("promptsAccepted", metrics)
        self.assertEqual(0, metrics["active"])

    def test_reset_unblocks_old_ack_and_cannot_acknowledge_new_test(self):
        worker, result = self.held_prompt()
        self.request("/test/reset", {})
        worker.join(2)
        self.assertEqual(["dropped"], result)
        self.assertEqual(0, self.request("/test/metrics")[1]["pendingAcks"])

    def held_snapshot(self):
        self.request("/test/config", {"holdSnapshot": True})
        result = []
        def read():
            try: result.append(self.request("/api/session/ses_fixture_000/message"))
            except http.client.RemoteDisconnected: result.append("dropped")
        worker = threading.Thread(target=read, daemon=True); worker.start()
        deadline = time.monotonic() + 2
        while time.monotonic() < deadline:
            if self.request("/test/metrics")[1]["pendingSnapshots"] == 1: return worker, result
            threading.Event().wait(.01)
        self.fail("held snapshot was not registered")

    def test_snapshot_gate_does_not_block_controls_and_only_holds_one_read(self):
        worker, result = self.held_snapshot()
        self.assertFalse(result)
        status, current = self.request("/api/session/ses_fixture_000/message")
        self.assertEqual(200, status); self.assertEqual(2, len(current["data"]))
        self.assertEqual(0, self.request("/test/release-snapshot", {"sessionID": "ses_other"})[1]["released"])
        self.assertFalse(result)
        self.assertEqual(1, self.request("/test/release-snapshot", {"sessionID": "ses_fixture_000"})[1]["released"])
        worker.join(2)
        self.assertFalse(worker.is_alive()); self.assertEqual(200, result[0][0])
        self.assertEqual(0, self.request("/test/metrics")[1]["pendingSnapshots"])

    def test_reset_drops_old_snapshot_instead_of_releasing_it_into_next_test(self):
        worker, result = self.held_snapshot()
        self.request("/test/reset", {})
        worker.join(2)
        self.assertFalse(worker.is_alive()); self.assertEqual(["dropped"], result)
        self.assertEqual(0, self.request("/test/metrics")[1]["pendingSnapshots"])


if __name__ == "__main__":
    unittest.main()
