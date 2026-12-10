"""Exercise Android's in-process entry using the unchanged production Agent/Generator.

Only the remote model responses are fixtures. No server or model credentials needed.
"""
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "app/src/main/python"))
import mobile_bridge as mobile
from test_generation import contract, step, review


class Transport:
    def __init__(self, *replies, status=200):
        self.replies = iter(replies)
        self.status = status
        self.calls = []

    def post(self, body, context):
        self.calls.append((json.loads(body), json.loads(context)))
        if self.status != 200:
            return json.dumps({"status": self.status, "error": "provider_auth"})
        return json.dumps({"status": 200, "data": {"choices": [
            {"message": {"content": json.dumps(next(self.replies))}}]}})


class MobileBridgeTests(unittest.TestCase):
    def setUp(self):
        self.globals = patch.multiple(mobile.core, PROVIDER=mobile.core.PROVIDER,
                                     MODEL=mobile.core.MODEL, model_json=mobile.core.model_json)
        self.globals.start()
        mobile._identity = None
        mobile._agent = None

    def tearDown(self):
        self.globals.stop()

    def call(self, payload, transport, identity="test-account", route="/agent"):
        return json.loads(mobile.handle(route, json.dumps(payload), "openai", "fixture-model", identity, transport))

    def screen(self, position=40, session="", event="start"):
        return {"provider": "openai", "package": "org.example.anything", "question": "Change the requested setting",
                "labels": ["Control Z"], "controls": ["Control Z"], "sliders": ["Control Z"],
                "slider_positions": {"Control Z": position}, "slider_axes": {"Control Z": "horizontal"},
                "session": session, "event": {"type": event, "on_current_screen": True,
                                               "goal": "Change the requested setting"}}

    def test_on_phone_contract_guidance_and_evidenced_completion(self):
        start = self.call(self.screen(), Transport(contract(), step(), review()))
        self.assertEqual(start["status"], 200)
        self.assertEqual(start["data"]["tool"], "show_step")
        session = start["data"]["session"]
        done_transport = Transport(review(True, value=60, completion_valid=True, completion_message="Your setting is now higher."))
        done = self.call(self.screen(60, session, "screen"), done_transport)
        self.assertEqual(done["data"]["tool"], "finish")
        self.assertEqual(len(done_transport.calls), 1)
        self.assertEqual(done_transport.calls[0][1]["initial_measurements"][0]["value"], 40)
        self.assertIsNone(mobile.core.model_json)
        self.assertIsNone(mobile._agent.model_json)

    def test_opposite_change_is_not_completed_even_when_model_claims_success(self):
        start = self.call(self.screen(), Transport(contract(), step(), review()))
        false_done = step(target="", action="explain", status="complete")
        transport = Transport(false_done, review(True, value=20), false_done, review(True, value=20))
        result = self.call(self.screen(20, start["data"]["session"], "screen"), transport)
        self.assertNotEqual(result["data"]["tool"], "finish")

    def test_planning_and_account_change_expire_previous_session(self):
        plan = {"app_package": "com.android.settings", "url": "", "desired_result": "Change the setting",
                "clarification": "", "summary": "We’ll find the setting together.", "subgoals": ["Find the setting"]}
        payload = {"provider": "openai", "event": {"type": "start", "goal": "Change a setting",
                   "apps": [{"package": "com.android.settings", "name": "Settings"}]}}
        first = self.call(payload, Transport(plan))
        self.assertEqual(first["data"]["tool"], "open_app")
        other = self.call(self.screen(40, first["data"]["session"], "screen"), Transport(), identity="other-account")
        self.assertEqual(other["status"], 410)

    def test_auth_failure_and_sensitive_screen_do_not_become_guidance(self):
        failed = self.call(self.screen(), Transport(status=401))
        self.assertEqual(failed["status"], 401)
        self.assertEqual(failed["data"]["error"], "provider_auth")
        payload = self.screen(); payload["package"] = "org.example.bank"
        transport = Transport()
        self.assertEqual(self.call(payload, transport)["status"], 422)
        self.assertEqual(len(transport.calls), 0)

    def test_busy_does_not_reconfigure_active_session(self):
        mobile._lock.acquire()
        try:
            self.assertEqual(self.call(self.screen(), Transport())["status"], 429)
        finally:
            mobile._lock.release()


if __name__ == "__main__":
    unittest.main()
