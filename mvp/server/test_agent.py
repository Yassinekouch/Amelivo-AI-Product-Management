import json
import unittest
from unittest.mock import patch
import milo_server as m
from agent import Rejected, GIVE_UP
from test_generation import contract, step as proposal, review

APPS = [{"package": "com.google.android.deskclock", "name": "Clock"}, {"package": "com.android.chrome", "name": "Chrome"}]
PLAN = {"app_package": "com.google.android.deskclock", "url": "", "summary": "Open Alarm, then set and save the requested time.",
        "desired_result": "Alarm set for 7:00", "clarification": "", "subgoals": ["Open Alarm", "Add an alarm", "Set 7:00 and save"]}
STEP = {"answer": "Tap ‘Alarm’.", "target": "Alarm", "action": "tap", "status": "working", "evidence": [], "progress": "", "provider": "ollama", "model": "x"}


class AgentTests(unittest.TestCase):
    def setUp(self):
        m.AGENT.sessions.clear()

    def test_cross_app_return_keeps_goal_and_stops_repeated_launch(self):
        sid = self.start()["session"]
        session = m.AGENT.sessions[sid]
        clock, browser = [app["package"] for app in APPS]
        with patch.object(m, "generate", return_value=dict(STEP)) as generate:
            for app in (clock, browser, clock):
                m.AGENT.handle(self.screen(sid, {"type": "screen"}, package=app))
        ctx = generate.call_args.args[0]
        self.assertEqual(ctx["desired_result"], "Set an alarm for 7")
        self.assertEqual(ctx["agent_plan"]["recent_apps"], [clock, browser, clock])
        with patch.object(m, "plan_task", return_value=dict(PLAN, app_package=browser)):
            result = m.AGENT._replan(session, ctx, "Try another app", [])
        self.assertIn("route_loop", result["trace"])
        self.assertEqual(result["tool"], "ask_user")

    def test_same_caption_different_rows_resolves_current_id(self):
        keys = ["Edit · Name", "Edit · Address"]
        data = self.screen("", {"type": "start", "goal": "Edit address", "on_current_screen": True},
                           labels=keys, controls=keys, control_rows={"c0": ["Edit", "Name"], "c1": ["Edit", "Address"]})
        replies = [contract("", "observed"), proposal("c1", "tap", answer="Tap Edit next to Address."), review()]
        with patch.object(m, "model_json", side_effect=[json.dumps(r) for r in replies]):
            result = m.AGENT.handle(data)
        self.assertEqual(result["args"]["target"], keys[1])
        self.assertEqual(result["args"]["target_id"], "c1")
        data["control_rows"]["c1"][1] = "Name"
        with self.assertRaises(Rejected):
            m.AGENT.handle(data)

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
        self.assertEqual(reply["args"]["summary"], PLAN["summary"])
        self.assertEqual(reply["trace"], ["plan"])
        self.assertIn(reply["session"], m.AGENT.sessions)

    def test_verified_completion_is_terminal_until_a_new_task(self):
        done = dict(STEP, answer="Your alarm is saved.", target="", action="explain",
                    status="complete", evidence=["Alarm saved"])
        with patch.object(m, "generate", return_value=done) as generate:
            first = m.AGENT.handle(self.screen(None, {"type": "start", "goal": "Set an alarm", "on_current_screen": True}))
            for event in ({"type": "screen"}, {"type": "tool_result", "outcome": "check"},
                          {"type": "user_message", "message": "done"}):
                reply = m.AGENT.handle(self.screen(first["session"], event))
                self.assertEqual(reply["tool"], "finish")
                self.assertEqual(reply["args"], first["args"])
            self.assertEqual(generate.call_count, 1)
            fresh = m.AGENT.handle(self.screen(None, {"type": "start", "goal": "Another task", "on_current_screen": True}))
            self.assertNotEqual(fresh["session"], first["session"])
            ended = m.AGENT.handle(self.screen(first["session"], {"type": "end"}))
            self.assertEqual(ended["tool"], "none")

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

    def test_installed_apps_reach_writer_reviewer_and_reflection_as_data(self):
        session = self.start()["session"]
        with patch.object(m, "generate", return_value=dict(STEP)) as guide:
            m.AGENT.handle(self.screen(session, {"type": "screen"}))
        context = guide.call_args.args[0]
        self.assertEqual(context["_available_apps"], APPS)
        from generation import Generator, observation
        state = {"contract": {"criteria": []}, "baseline": []}
        self.assertEqual(Generator.state_data(context, state, observation(context))["available_apps"], APPS)
        decision = json.dumps({"tool": "guide_step", "message": "", "note": ""})
        with patch.object(m, "model_json", return_value=decision) as model, patch.object(m, "generate", return_value=dict(STEP)):
            m.AGENT.handle(self.screen(session, {"type": "user_message", "message": "Help me continue"}))
        self.assertEqual(json.loads(model.call_args.args[1])["available_apps"], APPS)

    def test_invisible_installed_app_can_be_proposed_without_being_a_tap_target(self):
        data = self.screen(None, {"type": "start", "goal": "Set an alarm for 7",
                                 "on_current_screen": True, "apps": APPS},
                           package="org.example.launcher", labels=["Gallery"], controls=["Gallery"])
        replan = dict(STEP, action="replan", target="", answer="Let’s open Clock to set your alarm.")
        with patch.object(m, "generate", return_value=replan), patch.object(m, "plan_task", return_value=dict(PLAN)) as planner:
            result = m.AGENT.handle(data)
        self.assertEqual(result["tool"], "open_app")
        self.assertEqual(result["args"]["app_package"], APPS[0]["package"])
        self.assertEqual(planner.call_args.args[0]["apps"], APPS)
        self.assertEqual(m.AGENT.sessions[result["session"]].goal, "Set an alarm for 7")

    def test_failed_generation_tries_one_installed_route_before_showing_retry(self):
        from generation import recovery
        data = self.screen(None, {"type": "start", "goal": "Set an alarm for 7",
                                 "on_current_screen": True, "apps": APPS},
                           package="org.example.launcher", labels=["Gallery"], controls=["Gallery"])
        with patch.object(m, "generate", return_value=recovery("writer_invalid")) as guide, patch.object(m, "plan_task", return_value=dict(PLAN)) as planner:
            result = m.AGENT.handle(data)
        self.assertEqual(result["tool"], "open_app")
        self.assertIn("recover_route", result["trace"])
        self.assertEqual(guide.call_count, 1)
        self.assertEqual(planner.call_count, 1)
        self.assertNotIn("recovery", result["args"])
        self.assertNotEqual(result["tool"], "finish")

    def test_no_route_does_not_loop_or_reopen_current_app(self):
        from generation import recovery
        for apps, failure in (([], False), (APPS, False), (APPS, True)):
            with self.subTest(apps=bool(apps), planner_failure=failure):
                data = self.screen(None, {"type": "start", "goal": "Set an alarm",
                                         "on_current_screen": True, "apps": apps})
                with patch.object(m, "generate", return_value=recovery()) as guide, patch.object(m, "plan_task", return_value=dict(PLAN), side_effect=ValueError("route") if failure else None) as planner:
                    result = m.AGENT.handle(data)
                self.assertEqual(result["tool"], "show_step")
                self.assertTrue(result["args"]["recovery"])
                self.assertEqual(guide.call_count, 1)
                self.assertEqual(planner.call_count, 1 if apps else 0)

    def test_valid_on_screen_step_does_not_add_a_planner_call(self):
        session = self.start()["session"]
        with patch.object(m, "generate", return_value=dict(STEP)), patch.object(m, "plan_task") as planner:
            result = m.AGENT.handle(self.screen(session, {"type": "screen"}))
        self.assertEqual(result["tool"], "show_step")
        planner.assert_not_called()

    def test_retry_preserves_result_check_and_does_not_change_apps(self):
        from generation import recovery
        session = self.start()["session"]
        done = dict(STEP, target="", action="explain", status="complete",
                    answer="Your alarm is saved.", evidence=["Alarm saved"])
        with patch.object(m, "generate", side_effect=[recovery("completion_unverified"), done]) as guide, \
                patch.object(m, "plan_task") as planner:
            first = m.AGENT.handle(self.screen(session, {"type": "tool_result", "outcome": "check"}, labels=["Alarm saved"], controls=[]))
            second = m.AGENT.handle(self.screen(session, {"type": "screen"}, labels=["Alarm saved"], controls=[]))
        self.assertTrue(first["args"]["recovery"])
        self.assertEqual(second["tool"], "finish")
        self.assertTrue(guide.call_args.args[0]["verify_result"])
        self.assertEqual(guide.call_args.args[0]["agent_plan"]["previous_failure"], "completion_unverified")
        planner.assert_not_called()

    def test_same_screen_failure_asks_once_instead_of_repeating_retry(self):
        from generation import recovery
        session = self.start()["session"]
        with patch.object(m, "generate", return_value=recovery("writer_invalid")), patch.object(m, "plan_task") as planner:
            first = m.AGENT.handle(self.screen(session, {"type": "screen"}))
            second = m.AGENT.handle(self.screen(session, {"type": "screen"}))
        self.assertEqual(first["args"]["action"], "retry")
        self.assertEqual(second["tool"], "ask_user")
        self.assertEqual(second["args"]["action"], "clarify")
        planner.assert_not_called()

    def test_changed_screen_does_not_inherit_failed_attempt(self):
        from generation import recovery
        session = self.start()["session"]
        with patch.object(m, "generate", side_effect=[recovery("review_rejected"), STEP]) as guide:
            m.AGENT.handle(self.screen(session, {"type": "screen"}))
            result = m.AGENT.handle(self.screen(session, {"type": "screen"}, labels=["Alarm", "Saved"], controls=["Alarm"]))
        self.assertEqual(result["args"]["target"], "Alarm")
        self.assertNotIn("previous_failure", guide.call_args.args[0]["agent_plan"])

    def test_app_catalog_is_validated_and_sensitive_apps_are_not_exposed(self):
        data = self.screen(None, {"type": "start", "goal": "Choose a route", "on_current_screen": True,
            "apps": APPS + [{"package": "com.example.bank", "name": "Bank"},
                            {"package": "org.example.tool", "name": "password vault"}]})
        with patch.object(m, "generate", return_value=dict(STEP)) as guide:
            result = m.AGENT.handle(data)
        self.assertEqual(guide.call_args.args[0]["_available_apps"], APPS)
        self.assertEqual(m.AGENT.sessions[result["session"]].apps, APPS)
        data["event"]["apps"] = [{"package": "invented/path", "name": "Tool"}]
        with self.assertRaises(Rejected):
            m.AGENT.handle(data)

    def test_done_verifies_and_finishes_with_visible_evidence(self):
        session = self.start()["session"]
        done = {"answer": "Your 7:00 alarm is on.", "target": "", "action": "explain", "status": "complete", "evidence": ["7:00 AM"], "progress": "", "provider": "ollama", "model": "x"}
        with patch.object(m, "generate", return_value=done) as guide:
            reply = m.AGENT.handle(self.screen(session, {"type": "tool_result", "outcome": "done"}, labels=["7:00 AM", "Alarm"], controls=["Alarm"]))
        self.assertTrue(guide.call_args.args[0]["verify_result"])
        self.assertEqual(reply["tool"], "finish")

    def test_slider_baseline_survives_overlay_and_finishes_after_measured_change(self):
        label, task = "Media volume", "Lower the media volume"
        move = proposal(label, answer=f"Move ‘{label}’ gently to the left.")
        replies = [contract(label, "decrease"), move, review(), review(), move, review(), review(), move, review(),
                   review(True, label, 40, completion_valid=True, completion_message="Your volume is now lower.")]
        def snapshot(session, event, position):
            visible = position is not None
            return self.screen(session, event, package="com.android.settings", labels=[label] if visible else ["System tip"], controls=[label] if visible else [], sliders=[label] if visible else [], slider_positions={label: position} if visible else {})
        with patch.object(m, "model_json", side_effect=[json.dumps(x) for x in replies]):
            first = m.AGENT.handle(snapshot(None, {"type": "start", "goal": task, "on_current_screen": True}, 60))
            session = first["session"]; check = {"type": "tool_result", "outcome": "check"}
            self.assertEqual(m.AGENT.handle(snapshot(session, check, None))["args"]["action"], "adjust_check")
            self.assertEqual(m.AGENT.handle(snapshot(session, check, 60))["tool"], "show_step")
            self.assertEqual(m.AGENT.handle(snapshot(session, check, 70))["tool"], "show_step")
            result = m.AGENT.handle(snapshot(session, {"type": "screen"}, 40))
        self.assertEqual(result["tool"], "finish")
        self.assertEqual(result["args"]["evidence"], ["Slider position: Media volume (40%)"])
        self.assertEqual(m.AGENT.sessions[session].task_state["baseline"][0]["value"], 60)

    def test_a_different_screen_after_tap_is_not_completion_evidence(self):
        session = self.start()["session"]
        with patch.object(m, "generate", return_value=dict(STEP)) as guide:
            m.AGENT.handle(self.screen(session, {"type": "screen"}))
            result = m.AGENT.handle(self.screen(session, {"type": "tool_result", "outcome": "check"},
                                               labels=["Alarm", "Optional system tip"], controls=["Alarm"]))
        self.assertEqual(result["tool"], "show_step")
        self.assertIn("does not prove", guide.call_args.args[0]["agent_plan"]["last_step_observation"])

    def test_failed_review_never_rebases_the_task_to_the_latest_adjustment(self):
        for label in ("Font size", "Media volume", "Unseen dial 932"):
            with self.subTest(label=label):
                m.AGENT.sessions.clear()
                move = proposal(label, answer=f"Move ‘{label}’ gently to the right.")
                decisions = [contract(label), move, review(), "invalid JSON", "invalid JSON", "invalid JSON",
                             review(True, label, 40, completion_valid=True, completion_message="Your setting is now higher.")]
                def snapshot(value, session=""):
                    return self.screen(session, {"type": "screen"} if session else
                                       {"type": "start", "goal": "Increase the requested setting", "on_current_screen": True},
                                       package="org.example.anything", labels=[label], controls=[label],
                                       sliders=[label], slider_positions={label: value})
                with patch.object(m, "model_json", side_effect=[x if isinstance(x, str) else json.dumps(x) for x in decisions]) as model:
                    first = m.AGENT.handle(snapshot(17))
                    session = first["session"]
                    failed = m.AGENT.handle(snapshot(50, session))
                    self.assertTrue(failed["args"]["recovery"])
                    self.assertEqual(m.AGENT.sessions[session].task_state["baseline"][0]["value"], 17)
                    # 40 is lower than the last screen's 50, but still greater than
                    # the ORIGINAL 17. Only the original task baseline may decide it.
                    done = m.AGENT.handle(snapshot(40, session))
                    self.assertEqual(done["tool"], "finish")
                    data = json.loads(model.call_args.args[1])
                    self.assertEqual(data["criterion_measurements"][0]["initial"], 17)
                    self.assertEqual(data["previous_observation"]["slider_positions"][label], 50)
                    self.assertEqual(data["criterion_measurements"][0]["current"], 40)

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
        browser = dict(PLAN, app_package="", url="https://example.org/help", subgoals=["Search alarm help"])
        with patch.object(m, "model_json", return_value=decision), patch.object(m, "plan_task", return_value=browser):
            reply = m.AGENT.handle(self.screen(session, {"type": "screen"}))
        self.assertEqual((reply["tool"], reply["args"]["url"]), ("open_app", "https://example.org/help"))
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
        replies = [PLAN, contract("", "observed"), proposal("Alarm", "tap", answer="Tap ‘Alarm’."), review()]
        with patch.object(m, "model_json", side_effect=[json.dumps(x) for x in replies]) as model:
            start = m.AGENT.handle(dict(provider=m.PROVIDER, event={"type": "start", "goal": "Set an alarm for 7", "apps": APPS}))
            result = m.AGENT.handle(self.screen(start["session"], {"type": "screen"}))
        self.assertEqual((result["tool"], result["args"]["target"]), ("show_step", "Alarm"))
        self.assertEqual(model.call_count, 4)
        self.assertIn("contract", json.loads(model.call_args.args[1]))

    def test_sbb_results_keep_filled_stations_and_select_a_visible_train(self):
        train = "19:04 – 21:28 · Direct"; controls = ["From", "To", train]
        data = self.screen(None, {"type": "start", "goal": "Buy a train ticket on SBB", "on_current_screen": True}, package="com.android.chrome", controls=controls, fields=["From", "To"], labels=controls+["Select connection.", "Filled field: From", "Filled field: To"])
        replies = [contract("", "observed"), proposal("To", "write", answer="Write ‘Zurich’ in ‘To’."), review(step_valid=False, reason="This repeats accepted input."), proposal(train, "tap", answer=f"Tap ‘{train}’ to see the details."), review()]
        with patch.object(m, "model_json", side_effect=[json.dumps(x) for x in replies]) as model:
            result = m.AGENT.handle(data)
        self.assertEqual(model.call_count, 5)
        self.assertEqual((result["tool"], result["args"]["target"]), ("show_step", train))
        self.assertNotEqual(result["args"]["status"], "complete")

    def test_calendar_draft_and_reopened_event_have_different_outcomes(self):
        package, title, goal = "com.google.android.calendar", "Team sync", "Create an event called Team sync at 10:00 AM"
        observed = dict(package=package, labels=["Title", "Focused field: Title", "Save"], controls=["Title", "Save"], fields=["Title"])
        done = proposal("", "explain", "complete", answer="The event was saved.", evidence=[title, "10:00 AM"])
        replies = [contract("", "observed"), proposal("Title", "write", answer="Write ‘Team sync’ in ‘Title’."), review(),
                   review(), done, review(step_valid=False, reason="An available save action is not a saved result."),
                   proposal("Save", "tap", answer="Tap ‘Save’ to save this event."), review(),
                   review(True, completion_valid=True, completion_message="The event was saved.",
                          checks=[{"id": "one", "satisfied": True, "evidence": [title, "10:00 AM"]}])]
        with patch.object(m, "model_json", side_effect=[json.dumps(x) for x in replies]):
            first = m.AGENT.handle(self.screen(None, {"type": "start", "goal": goal, "on_current_screen": True}, **observed)); session = first["session"]
            self.assertEqual(first["args"]["action"], "write")
            draft = m.AGENT.handle(self.screen(session, {"type": "tool_result", "outcome": "check"}, package=package, labels=["Title", "Filled field: Title", "10:00 AM", "Save"], controls=["Title", "Save"], fields=["Title"]))
            self.assertEqual((draft["tool"], draft["args"]["target"]), ("show_step", "Save"))
            result = m.AGENT.handle(self.screen(session, {"type": "screen"}, package=package, labels=[title, "10:00 AM", "Edit event"], controls=["Edit event"]))
        self.assertEqual(result["tool"], "finish")
        self.assertEqual(result["args"]["evidence"], [title, "10:00 AM"])

    def test_mid_task_destination_correction_reaches_the_next_guidance_request(self):
        goal, correction = "Find a train from Lausanne to Zurich", "Change the destination to Bern instead"
        controls = ["From", "To", "Search"]
        observed = dict(package="com.android.chrome", labels=controls+["Filled field: From", "Filled field: To"], controls=controls, fields=["From", "To"])
        replies = [contract("", "observed"), proposal("Search", "tap", answer="Tap ‘Search’."), review(), {"tool": "guide_step", "message": "Use the person's new destination.", "note": ""}, contract("", "observed", goal_changed=True), proposal("To", "write", answer="Write ‘Bern’ in ‘To’."), review()]
        with patch.object(m, "model_json", side_effect=[json.dumps(x) for x in replies]) as model:
            first = m.AGENT.handle(self.screen(None, {"type": "start", "goal": goal, "on_current_screen": True}, **observed))
            result = m.AGENT.handle(self.screen(first["session"], {"type": "user_message", "message": correction}, user_requests=[goal, correction], **observed))
        self.assertEqual(json.loads(model.call_args.args[1])["human_requests"][-1], correction)
        self.assertEqual((result["tool"], result["args"]["target"]), ("show_step", "To"))
        self.assertIn("Bern", result["args"]["answer"])


if __name__ == "__main__":
    unittest.main()
