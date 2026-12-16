"""Real localhost HTTP tests with model transport replaced; never contact a provider."""
import json
import threading
import unittest
import urllib.error
import urllib.request
from http.server import ThreadingHTTPServer
from unittest.mock import patch

import milo_server as m
from test_generation import contract, step, review


class HttpAgentTests(unittest.TestCase):
    def setUp(self):
        m.AGENT.sessions.clear()
        self.token = "local-http-test-pairing-token-12345"
        self.auth = patch.object(m, "TOKEN", self.token)
        self.auth.start()
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), m.Handler)
        self.worker = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.worker.start()

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()
        self.worker.join(2)
        self.auth.stop()

    def post(self, body, authorized=True):
        headers = {"Content-Type": "application/json"}
        if authorized:
            headers["Authorization"] = "Bearer " + self.token
        request = urllib.request.Request(f"http://127.0.0.1:{self.server.server_port}/agent", json.dumps(body).encode(), headers)
        try:
            with urllib.request.urlopen(request, timeout=4) as response:
                return response.status, json.load(response)
        except urllib.error.HTTPError as response:
            return response.code, json.load(response)

    def screen(self, position):
        return {"provider": m.PROVIDER, "package": "org.example.controls", "labels": ["Control Z"],
                "controls": ["Control Z"], "sliders": ["Control Z"], "slider_positions": {"Control Z": position}}

    def test_wire_protocol_retains_baseline_and_independently_verifies_completion(self):
        replies = [contract(), step(), review(), review(True, completion_valid=True, completion_message="Your setting is now higher.")]
        with patch.object(m, "model_json", side_effect=[json.dumps(x) for x in replies]) as model:
            status, first = self.post(self.screen(40) | {"event": {"type": "start", "goal": "Increase the requested setting", "on_current_screen": True}})
            self.assertEqual((status, first["tool"]), (200, "show_step"))
            session = first["session"]
            status, last = self.post(self.screen(60) | {"session": session, "event": {"type": "tool_result", "outcome": "check"}})
        self.assertEqual((status, last["tool"]), (200, "finish"))
        self.assertEqual(model.call_count, 4)
        self.assertEqual(m.AGENT.sessions[session].task_state["baseline"][0]["value"], 40)
        self.assertEqual(self.post({"provider": m.PROVIDER, "session": session, "event": {"type": "end"}})[0], 200)
        self.assertNotIn(session, m.AGENT.sessions)
        self.assertEqual(self.post(self.screen(60) | {"session": session, "event": {"type": "screen"}})[0], 410)

    def test_unauthorized_or_private_requests_do_not_reach_model(self):
        body = self.screen(40) | {"event": {"type": "start", "goal": "Help", "on_current_screen": True}}
        with patch.object(m, "model_json") as model:
            self.assertEqual(self.post(body, authorized=False)[0], 401)
            body["event"]["goal"] = "Read my password"
            self.assertEqual(self.post(body)[0], 422)
        model.assert_not_called()

    def test_start_recovers_from_one_malformed_plan_over_real_http(self):
        plan={"app_package":"org.example.anything","url":"","desired_result":"The requested result",
              "clarification":"","summary":"We’ll start in your app.","subgoals":["Find the item"]}
        body={"provider":m.PROVIDER,"event":{"type":"start","goal":"Help with my task",
              "apps":[{"package":"org.example.anything","name":"Example"}]}}
        with patch.object(m,"model_json",side_effect=["{broken",json.dumps(plan)]) as model:
            status,result=self.post(body)
        self.assertEqual((status,result["tool"]),(200,"open_app"))
        self.assertEqual(model.call_count,2)
        self.assertIn(result["session"],m.AGENT.sessions)

    def test_start_can_ask_before_planning_milestones(self):
        plan={"app_package":"","url":"","desired_result":"Understand the request",
              "clarification":"Which app would you like help with?","summary":"Let’s choose an app.","subgoals":[]}
        with patch.object(m,"model_json",return_value=json.dumps(plan)):
            status,result=self.post({"provider":m.PROVIDER,"event":{"type":"start","goal":"Help me with it","apps":[]}})
        self.assertEqual((status,result["tool"]),(200,"ask_user"))

    def test_provider_mismatch_and_oversized_requests_are_rejected(self):
        self.assertEqual(self.post({"provider": "unknown", "event": {"type": "start"}})[0], 409)
        self.assertEqual(self.post({"data": "x" * 33000})[0], 413)

    def test_failed_provider_is_reported_without_request_or_secret_contents(self):
        body = self.screen(40) | {"event": {"type": "start", "goal": "Help", "on_current_screen": True}}
        with patch.object(m, "model_json", side_effect=RuntimeError("secret provider diagnostic")):
            status, response = self.post(body)
        self.assertEqual(status, 503)
        self.assertEqual(response, {"error": "model_unavailable"})
