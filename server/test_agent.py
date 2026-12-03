import json
import unittest
from unittest.mock import patch
import milo_server as m
from agent import Rejected, GIVE_UP

APPS = [{"package": "com.google.android.deskclock", "name": "Clock"}, {"package": "com.android.chrome", "name": "Chrome"}]
PLAN = {"app_package": "com.google.android.deskclock", "website": "none", "destination": "", "travel_mode": "driving",
        "desired_result": "Alarm set for 7:00", "clarification": "", "subgoals": ["Open Alarm", "Add an alarm", "Set 7:00 and save"]}
STEP = {"answer": "Tap ‘Alarm’.", "target": "Alarm", "action": "tap", "status": "working", "evidence": [], "progress": "", "provider": "ollama", "model": "x"}


class AgentTests(unittest.TestCase):
    def setUp(self):
        m.AGENT.sessions.clear()

    def screen(self, session, event, **kw):
        data = dict(provider=m.PROVIDER, session=session, event=event, package="com.google.android.deskclock",
                    labels=["Alarm", "Clock", "Timer"], controls=["Alarm", "Clock", "Timer"])
        data.update(kw)
        return data

    def start(self, plan=PLAN):
        with patch.object(m, "plan_task", return_value=dict(plan)) as planner:
            reply = m.AGENT.handle(dict(provider=m.PROVIDER, event={"type": "start", "goal": "Set an alarm for 7", "apps": APPS}))
        self.assertTrue(planner.call_args.args[1])  # with_subgoals
        return reply

    def test_start_plans_milestones_and_returns_open_app(self):
        reply = self.start()
        self.assertEqual(reply["tool"], "open_app")
        self.assertEqual(reply["args"]["app_package"], "com.google.android.deskclock")
        self.assertIn("1. Open Alarm", reply["args"]["summary"])
        self.assertEqual(reply["trace"], ["plan"])
        self.assertIn(reply["session"], m.AGENT.sessions)

    def test_start_with_missing_detail_asks_the_person(self):
        reply = self.start(dict(PLAN, clarification="What time should the alarm ring?"))
        self.assertEqual(reply["tool"], "ask_user")
        self.assertEqual(reply["args"]["answer"], "What time should the alarm ring?")

    def test_start_on_current_screen_skips_planning(self):
        data = self.screen(None, {"type": "start", "goal": "Set an alarm for 7", "on_current_screen": True})
        with patch.object(m, "plan_task") as planner, patch.object(m, "generate", return_value=dict(STEP)):
            reply = m.AGENT.handle(data)
        planner.assert_not_called()
        self.assertEqual((reply["tool"], reply["trace"]), ("show_step", ["start_here", "guide_step"]))

    def test_screen_step_passes_plan_memory_to_the_guidance_pipeline(self):
        session = self.start()["session"]
        with patch.object(m, "generate", return_value=dict(STEP)) as guide:
            reply = m.AGENT.handle(self.screen(session, {"type": "screen"}))
        context = guide.call_args.args[0]
        self.assertEqual(context["agent_plan"]["milestones"], PLAN["subgoals"])
        self.assertTrue(context["task"])
        self.assertEqual(context["desired_result"], "Set an alarm for 7")
        self.assertEqual((reply["tool"], reply["args"]["target"]), ("show_step", "Alarm"))

    def test_done_verifies_and_finishes_with_visible_evidence(self):
        session = self.start()["session"]
        done = {"answer": "Your 7:00 alarm is on.", "target": "", "action": "explain", "status": "complete", "evidence": ["7:00 AM"], "progress": "", "provider": "ollama", "model": "x"}
        with patch.object(m, "generate", return_value=done) as guide:
            reply = m.AGENT.handle(self.screen(session, {"type": "tool_result", "outcome": "done"}, labels=["7:00 AM", "Alarm"], controls=["Alarm"]))
        self.assertTrue(guide.call_args.args[0]["verify_result"])
        self.assertEqual(reply["tool"], "finish")

    def test_slider_baseline_survives_overlay_and_finishes_after_measured_change(self):
        label = "Media volume"
        task = "Lower the media volume"
        step = dict(STEP, answer="Drag the ‘Media volume’ slider to the left.", target=label, action="adjust")

        def snapshot(session, event, position):
            visible = position is not None
            return self.screen(session, event, package="com.android.settings",
                               labels=[label] if visible else ["System tip"], controls=[label] if visible else [],
                               sliders=[label] if visible else [], slider_positions={label: position} if visible else {})

        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(step)}}):
            start = {"type": "start", "goal": task, "on_current_screen": True}
            first = m.AGENT.handle(snapshot(None, start, 60))
            session = first["session"]
            self.assertEqual(first["tool"], "show_step")
            check = {"type": "tool_result", "outcome": "check"}
            self.assertEqual(m.AGENT.handle(snapshot(session, check, None))["args"]["action"], "adjust_check")
            self.assertEqual(m.AGENT.handle(snapshot(session, check, 60))["tool"], "show_step")
            self.assertEqual(m.AGENT.handle(snapshot(session, check, 70))["tool"], "show_step")
            result = m.AGENT.handle(snapshot(session, {"type": "screen"}, 40))
        self.assertEqual(result["tool"], "finish")
        self.assertEqual(result["args"]["evidence"], ["Slider position: Media volume (40%)"])

    def test_a_different_screen_after_tap_is_not_completion_evidence(self):
        session = self.start()["session"]
        with patch.object(m, "generate", return_value=dict(STEP)) as guide:
            m.AGENT.handle(self.screen(session, {"type": "screen"}))
            result = m.AGENT.handle(self.screen(session, {"type": "tool_result", "outcome": "check"},
                                               labels=["Alarm", "Optional system tip"], controls=["Alarm"]))
        self.assertEqual(result["tool"], "show_step")
        self.assertIn("does not prove", guide.call_args.args[0]["agent_plan"]["last_step_observation"])

    def test_repeated_failure_triggers_reflection_and_memory(self):
        session = self.start()["session"]
        decision = json.dumps({"tool": "ask_user", "message": "Do you see a + button?", "note": "Alarm tab already open"})
        with patch.object(m, "generate", return_value=dict(STEP)), patch.object(m, "model_json", return_value=decision) as decide:
            first = m.AGENT.handle(self.screen(session, {"type": "tool_result", "outcome": "unchanged"}))
            second = m.AGENT.handle(self.screen(session, {"type": "tool_result", "outcome": "unchanged"}))
        self.assertEqual(first["tool"], "show_step")
        decide.assert_called_once()
        self.assertEqual(second["tool"], "ask_user")
        self.assertEqual(second["trace"], ["reflect", "remember", "ask_user"])
        self.assertEqual(m.AGENT.sessions[session].notes, ["Alarm tab already open"])

    def test_reflection_can_replan_to_another_app(self):
        session = self.start()["session"]
        m.AGENT.sessions[session].stuck = 2
        decision = json.dumps({"tool": "replan", "message": "Clock has no alarm tab here", "note": ""})
        browser = dict(PLAN, app_package="com.android.chrome", website="search", subgoals=["Search alarm help"])
        with patch.object(m, "model_json", return_value=decision), patch.object(m, "plan_task", return_value=browser):
            reply = m.AGENT.handle(self.screen(session, {"type": "screen"}))
        self.assertEqual((reply["tool"], reply["args"]["website"]), ("open_app", "search"))
        self.assertEqual(m.AGENT.sessions[session].stuck, 0)

    def test_unusable_planner_output_falls_back_to_a_guided_step(self):
        session = self.start()["session"]
        with patch.object(m, "generate", return_value=dict(STEP)), patch.object(m, "model_json", return_value="{\"tool\":\"tap_for_user\"}"):
            reply = m.AGENT.handle(self.screen(session, {"type": "user_message", "message": "I want 8 instead"}))
        self.assertEqual(reply["tool"], "show_step")

    def test_planner_hint_and_note_never_carry_private_text(self):
        session = self.start()["session"]
        decision = json.dumps({"tool": "guide_step", "message": "enter the card number", "note": "password is 1234"})
        with patch.object(m, "generate", return_value=dict(STEP)) as guide, patch.object(m, "model_json", return_value=decision):
            m.AGENT.handle(self.screen(session, {"type": "user_message", "message": "Change it to 8"}))
        self.assertNotIn("planner_hint", {k: v for k, v in guide.call_args.args[0]["agent_plan"].items() if "card" in str(v)})
        self.assertEqual(m.AGENT.sessions[session].notes, [])

    def test_gives_the_person_a_choice_after_many_failures(self):
        session = self.start()["session"]
        decision = json.dumps({"tool": "guide_step", "message": "", "note": ""})
        with patch.object(m, "generate", return_value=dict(STEP)), patch.object(m, "model_json", return_value=decision):
            replies = [m.AGENT.handle(self.screen(session, {"type": "tool_result", "outcome": "unchanged"})) for _ in range(GIVE_UP + 2)]
        self.assertIn("ask_user", [r["tool"] for r in replies])

    def test_declined_or_ended_sessions_are_forgotten(self):
        for outcome in ({"type": "tool_result", "outcome": "declined"}, {"type": "end"}):
            session = self.start()["session"]
            self.assertEqual(m.AGENT.handle(self.screen(session, outcome))["tool"], "none")
            with self.assertRaises(LookupError):
                m.AGENT.handle(self.screen(session, {"type": "screen"}))

    def test_rejects_private_goals_unknown_events_and_other_providers(self):
        with self.assertRaises(Rejected):
            m.AGENT.handle(dict(provider=m.PROVIDER, event={"type": "start", "goal": "Read my bank account"}))
        with self.assertRaises(Rejected):
            m.AGENT.handle(dict(provider="other", event={"type": "start", "goal": "Set an alarm"}))
        session = self.start()["session"]
        with self.assertRaises(Rejected):
            m.AGENT.handle(self.screen(session, {"type": "tap_for_me"}))
        with self.assertRaises(Rejected):
            m.AGENT.handle(self.screen(session, {"type": "screen"}, package="com.whatsapp"))

    def test_full_pipeline_with_model_stub(self):
        # Real plan_task + generate with the provider HTTP call stubbed.
        plan = json.dumps(PLAN)
        with patch.object(m, "post_json", return_value={"message": {"content": plan}}):
            start = m.AGENT.handle(dict(provider=m.PROVIDER, event={"type": "start", "goal": "Set an alarm for 7", "apps": APPS}))
        self.assertEqual(start["tool"], "open_app")
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps({"answer": "Tap ‘Alarm’.", "target": "Alarm", "action": "tap", "status": "working", "evidence": [], "progress": ""})}}) as request:
            step = m.AGENT.handle(self.screen(start["session"], {"type": "screen"}))
        self.assertEqual((step["tool"], step["args"]["target"]), ("show_step", "Alarm"))
        self.assertIn("AGENT PLAN", request.call_args.args[1]["messages"][0]["content"])

    def test_sbb_results_keep_filled_stations_and_select_a_visible_train(self):
        train = "19:04 – 21:28 · Direct"
        controls = ["From", "To", train]
        data = self.screen(None, {"type": "start", "goal": "Buy a train ticket on SBB", "on_current_screen": True},
                           package="com.android.chrome", controls=controls, fields=["From", "To"],
                           labels=controls + ["Select connection.", "Filled field: From", "Filled field: To"])
        wrong = {"answer": "Write ‘Zurich’ in ‘To’.", "target": "To", "action": "write"}
        next_train = {"answer": f"Tap ‘{train}’ to see the connection details.", "target": train, "action": "tap"}
        with patch.object(m, "post_json", side_effect=[
            {"message": {"content": json.dumps(reply)}} for reply in (wrong, next_train)
        ]) as model:
            result = m.AGENT.handle(data)
        self.assertEqual(model.call_count, 2)
        self.assertEqual((result["tool"], result["args"]["target"]), ("show_step", train))
        self.assertNotEqual(result["args"]["status"], "complete")

    def test_calendar_draft_and_reopened_event_have_different_outcomes(self):
        package = "com.google.android.calendar"
        title = "Team sync"
        goal = "Create an event called Team sync at 10:00 AM"
        start = self.screen(None, {"type": "start", "goal": goal, "on_current_screen": True},
                            package=package, labels=["Title", "Focused field: Title", "Save"],
                            controls=["Title", "Save"], fields=["Title"])
        write = {"answer": "Write ‘Team sync’ in ‘Title’.", "target": "Title", "action": "write"}
        false_done = {"answer": "The event was saved.", "target": "", "action": "explain",
                      "status": "complete", "evidence": ["10:00 AM"]}
        save = {"answer": "Tap ‘Save’ to save the event.", "target": "Save", "action": "tap"}
        saved = dict(false_done, evidence=[title, "10:00 AM"])
        with patch.object(m, "post_json", side_effect=[
            {"message": {"content": json.dumps(reply)}} for reply in (write, false_done, save, saved)
        ]) as model:
            first = m.AGENT.handle(start)
            session = first["session"]
            self.assertEqual(first["args"]["action"], "write")
            check = {"type": "tool_result", "outcome": "check"}
            draft = m.AGENT.handle(self.screen(
                session, check, package=package,
                labels=["Title", "Filled field: Title", "10:00 AM", "Save"], controls=["Title", "Save"], fields=["Title"]))
            self.assertEqual((draft["tool"], draft["args"]["target"]), ("show_step", "Save"))
            decision_context = json.loads(model.call_args.args[1]["messages"][1]["content"])
            self.assertIn("now contains text", decision_context["agent_plan"]["last_step_observation"])
            result = m.AGENT.handle(self.screen(
                session, {"type": "screen"}, package=package,
                labels=[title, "10:00 AM", "Edit event"], controls=["Edit event"]))
        self.assertEqual(result["tool"], "finish")
        self.assertEqual(result["args"]["evidence"], [title, "10:00 AM"])

    def test_mid_task_destination_correction_reaches_the_next_guidance_request(self):
        old_goal = "Find a train from Lausanne to Zurich"
        correction = "Change the destination to Bern instead"
        controls = ["From", "To", "Search"]
        screen = dict(package="com.android.chrome", labels=controls + ["Filled field: From", "Filled field: To"],
                      controls=controls, fields=["From", "To"])
        search = {"answer": "Tap ‘Search’.", "target": "Search", "action": "tap"}
        edit = {"answer": "Write ‘Bern’ in ‘To’.", "target": "To", "action": "write"}
        planner = {"tool": "guide_step", "message": "Use Bern as the new destination.", "note": ""}
        with patch.object(m, "post_json", side_effect=[
            {"message": {"content": json.dumps(reply)}} for reply in (search, planner, edit)
        ]) as model:
            first = m.AGENT.handle(self.screen(None, {"type": "start", "goal": old_goal, "on_current_screen": True}, **screen))
            result = m.AGENT.handle(self.screen(first["session"], {"type": "user_message", "message": correction},
                                               user_requests=[old_goal, correction], **screen))
        request = json.loads(model.call_args.args[1]["messages"][1]["content"])
        self.assertEqual(request["user_requests"][-1], correction)
        self.assertEqual((result["tool"], result["args"]["target"]), ("show_step", "To"))
        self.assertIn("Bern", result["args"]["answer"])
        self.assertNotEqual(result["args"]["status"], "complete")


if __name__ == "__main__":
    unittest.main()
