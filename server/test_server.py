import unittest
from unittest.mock import patch
import milo_server as m

class GatewayTests(unittest.TestCase):
    def test_valid_pending_action_is_not_discarded_for_wrong_completion_flag(self):
        import json
        response={"answer":"Tap Brightness.","target":"Brightness","status":"complete","evidence":["Brightness"],"progress":"Finished"}
        with patch.object(m,"post_json",return_value={"message":{"content":json.dumps(response)}}) as request:
            result=m.generate(m.validate(self.payload(task=True)))
            self.assertEqual(result["target"],"Brightness")
            self.assertEqual(result["status"],"working")
            self.assertEqual(request.call_count,1)
    def test_app_plan_preserves_conversation_and_rejects_uninstalled_app(self):
        data={"provider":m.PROVIDER,"goal":"Take me to Geneva","apps":[{"package":"com.google.android.apps.maps","name":"Maps"}],"conversation":["You: By car please"]}
        plan={"app_package":"not.installed","website":"none","destination":"Geneva","travel_mode":"driving","desired_result":"Navigation to Geneva","clarification":""}
        import json
        with patch.object(m,"post_json",return_value={"message":{"content":json.dumps(plan)}}) as request:
            with self.assertRaises(ValueError): m.plan_task(data)
            self.assertIn("By car please",request.call_args.args[1]["messages"][1]["content"])
    def test_private_launch_conversation_rejected(self):
        with self.assertRaises(ValueError): m.plan_task({"provider":m.PROVIDER,"goal":"Open Maps","apps":[],"conversation":["My password is secret"]})
    def test_verified_driving_route_has_clear_final_action(self):
        data=self.payload(); data.update(package="com.google.android.apps.maps",question="Start driving navigation to Geneva, Switzerland.",task=True,labels=["Geneva","Selected: Driving mode: 2 hours","Start"],controls=["Start"])
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Tap Start.","target":"Start","status":"working","evidence":[],"progress":""}'}}) as request:
            result=m.generate(m.validate(data))
            self.assertEqual(request.call_count,1)
        self.assertEqual(result["target"],"Start")
        self.assertEqual(result["status"],"working")
    def test_route_control_does_not_claim_navigation_before_start(self):
        data=self.payload(); data.update(package="com.google.android.apps.maps",question="Go to Geneva",labels=["Geneva"],controls=["Geneva"])
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Tap Geneva to start driving navigation.","target":"Geneva"}'}}):
            answer=m.generate(m.validate(data))["answer"]
            self.assertNotIn("start driving navigation",answer)
    def test_dialogue_is_separate_from_step_history(self):
        context=m.validate(self.payload(conversation=["You: Actually by train"],user_requests=["Use simpler words"],history=["Screen changed"] ))
        self.assertEqual(context["conversation"],["You: Actually by train"])
        self.assertEqual(context["user_requests"],["Use simpler words"])
    def test_private_dialogue_rejected(self):
        with self.assertRaisesRegex(ValueError,"sensitive"):
            m.validate(self.payload(conversation=["You: My password is secret"]))
    def test_dialogue_is_bounded(self):
        with self.assertRaises(ValueError): m.validate(self.payload(user_requests=["request"]*13))
    def payload(self, **kw):
        return dict(provider=m.PROVIDER, package="com.android.settings", question="How can I change brightness?", labels=["Display", "Brightness"], controls=["Brightness"], **kw)
    def test_visible_controls_only(self):
        data=self.payload(); data["controls"]=["Invented"]
        with self.assertRaises(ValueError): m.validate(data)
    def test_private_question_rejected(self):
        data=self.payload(); data["question"]="What is my password?"
        with self.assertRaises(ValueError): m.validate(data)
    def test_private_app_rejected(self):
        data=self.payload(); data["package"]="com.whatsapp"
        with self.assertRaises(ValueError): m.validate(data)
    def test_changed_provider_rejected(self):
        data=self.payload(); data["provider"]="unexpected"
        with self.assertRaisesRegex(ValueError,"provider"): m.validate(data)
    def test_valid_screen_preserved(self):
        self.assertEqual(m.validate(self.payload())["controls"],["Brightness"])
    def test_tap_cannot_be_given_without_a_target(self):
        self.assertIn("cannot verify",m.check_answer({"answer":"Tap the plus button.","target":""},["Creation menu"])["answer"])
    def test_named_button_and_outline_must_agree(self):
        self.assertIn("cannot verify",m.check_answer({"answer":"Tap 'Choose destination' to enter Geneva, Switzerland.","target":"Geneva, Switzerland"},["Choose destination","Geneva, Switzerland"])["answer"])
    def test_focused_empty_field_gets_writing_not_another_tap(self):
        data=self.payload(); data.update(question="Search for Geneva",labels=["Search","Focused field: Search"],controls=["Search"],fields=["Search"])
        responses=[{"message":{"content":'{"answer":"Tap Search.","target":"Search"}'}},{"message":{"content":'{"answer":"Write ‘Geneva’ in Search.","target":"Search"}'}}]
        with patch.object(m,"post_json",side_effect=responses) as request:
            self.assertEqual(m.generate(m.validate(data))["answer"],"Write ‘Geneva’ in Search.")
            self.assertEqual(request.call_count,2)
    def test_overview_never_invents_unseen_results(self):
        data=self.payload(); data.update(question="OVERVIEW: Show today's weather",labels=[],controls=[])
        with patch.object(m,"post_json") as request:
            answer=m.generate(m.validate(data))["answer"]
            self.assertNotRegex(answer,r"\d")
            request.assert_not_called()
    def test_finish_requires_visible_proof(self):
        data=self.payload(); data.update(verify_result=True)
        bad={"message":{"content":'{"answer":"All done.","target":"","status":"complete","evidence":["Invented success"]}'}}
        with patch.object(m,"post_json",return_value=bad):
            self.assertTrue(m.generate(m.validate(data))["recovery"])
    def test_start_button_does_not_prove_navigation_complete(self):
        data=self.payload(); data.update(package="com.google.android.apps.maps",question="Start driving navigation to Geneva",verify_result=True,labels=["Start"],controls=["Start"])
        bad={"message":{"content":'{"answer":"All done.","target":"","status":"complete","evidence":["Start"]}'}}
        with patch.object(m,"post_json",return_value=bad):
            self.assertTrue(m.generate(m.validate(data))["recovery"])
    def test_working_step_is_not_completion(self):
        data=self.payload(); data.update(verify_result=True)
        reply={"message":{"content":'{"answer":"Tap Brightness.","target":"Brightness","status":"working","evidence":[]}'}}
        with patch.object(m,"post_json",return_value=reply):
            self.assertEqual(m.generate(m.validate(data))["status"],"working")
    def test_forecast_must_match_selected_day(self):
        data=self.payload(); data.update(question="Today's weather",labels=["Mon, Clear, High of 19, Low of 6, selected","Wed, Sunny, High of 22, Low of 10"],controls=[])
        replies=[{"message":{"content":'{"answer":"Sunny, high 22, low 13.","target":""}'}},{"message":{"content":'{"answer":"The selected forecast is Clear, with a high of 19 and a low of 6.","target":""}'}}]
        with patch.object(m,"post_json",side_effect=replies) as request:
            self.assertIn("high of 19",m.generate(m.validate(data))["answer"])
            self.assertEqual(request.call_count,2)
    def test_confirmed_field_is_not_selected_again(self):
        data=self.payload(); data.update(labels=["Add title","Start date"],controls=["Add title","Start date"],fields=["Add title"],confirmed_fields=["Add title"])
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Tap Start date.","target":"Start date"}'}}) as request:
            m.generate(m.validate(data))
            self.assertNotIn("Add title",request.call_args.args[1]["format"]["properties"]["target"]["enum"])
    def test_writing_requires_a_real_field_target(self):
        reply=m.check_answer({"answer":"Write ‘Geneva’ in Search.","target":"Search"},["Search"],fields=[])
        self.assertIn("cannot verify",reply["answer"])
        self.assertEqual(m.check_answer({"answer":"Write ‘Geneva’ in Search.","target":"Search"},["Search"],fields=["Search"])["target"],"Search")
    def test_fields_must_be_actual_controls(self):
        data=self.payload(); data["fields"]=["Invented field"]
        with self.assertRaises(ValueError): m.validate(data)
    def test_phone_date_and_zone_are_preserved(self):
        context=m.validate(self.payload(local_date="2026-10-12",timezone="Europe/Zurich",fields=["Brightness"]))
        self.assertEqual(context["tomorrow_date"],"2026-10-13")
        self.assertEqual(context["timezone"],"Europe/Zurich")
    def test_control_punctuation_does_not_cause_false_rejection(self):
        self.assertEqual(m.check_answer({"answer":"Tap Driving mode.","target":"Driving mode:"},["Driving mode:"])["target"],"Driving mode:")
    def test_optional_introduction_does_not_derail_goal(self):
        data=self.payload(); data["labels"]=["Turn ideas into adventures with help from Gemini.","Maybe later","Ask Maps"]; data["controls"]=["Maybe later","Ask Maps"]
        self.assertEqual(m.generate(m.validate(data))["target"],"Maybe later")
    def test_driving_goal_does_not_hide_start(self):
        data=self.payload(); data["question"]="Start driving to Geneva"; data["labels"]=["Driving mode","Start"]; data["controls"]=data["labels"]
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Tap Start.","target":"Start"}'}}) as request:
            m.generate(m.validate(data))
            self.assertIn("Start",request.call_args.args[1]["format"]["properties"]["target"]["enum"])
    def test_invalid_first_path_tries_another_route(self):
        responses=[{"message":{"content":'{"answer":"Tap invented button.","target":"invented"}'}},{"message":{"content":'{"answer":"Tap Brightness.","target":"Brightness"}'}}]
        with patch.object(m,"post_json",side_effect=responses) as request:
            self.assertEqual(m.generate(m.validate(self.payload()))["target"],"Brightness")
            self.assertEqual(request.call_count,2)
            self.assertIn("first route failed",request.call_args.args[1]["messages"][1]["content"])
    def test_recovery_is_bounded_and_not_dead_end(self):
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Tap invented button.","target":"invented"}'}}) as request:
            reply=m.generate(m.validate(self.payload()))
            self.assertTrue(reply["recovery"])
            self.assertEqual(reply["target"],"")
            self.assertEqual(request.call_count,2)
    def test_task_schema_checks_result_and_keeps_progress(self):
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Tap Brightness.","target":"Brightness"}'}}) as request:
            m.generate(m.validate(self.payload(task=True)))
            self.assertEqual(request.call_args.args[1]["format"]["required"],["target","answer","status","evidence","progress"])
    def test_unquoted_action_prefix_does_not_hide_wrong_outline(self):
        self.assertIn("cannot verify",m.check_answer({"answer":"Tap on 'Geneva, Switzerland' to start driving navigation.","target":"Geneva"},["Geneva"])["answer"])
    def test_checkpoint_is_private_and_length_checked(self):
        with self.assertRaises(ValueError): m.validate(self.payload(checkpoint="My password is hidden"))
        with self.assertRaises(ValueError): m.validate(self.payload(checkpoint="x"*301))
    def test_unproved_progress_is_not_remembered(self):
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Tap Brightness.","target":"Brightness","status":"working","progress":"All settings saved","evidence":[]}'}}):
            self.assertEqual(m.generate(m.validate(self.payload(task=True)))["progress"],"")
    def test_screen_verified_progress_is_kept(self):
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Tap Brightness.","target":"Brightness","status":"working","progress":"Display settings are open; brightness remains.","evidence":["Display"]}'}}):
            self.assertIn("brightness remains",m.generate(m.validate(self.payload(task=True)))["progress"])
    def test_task_completion_is_checked_without_i_did_it(self):
        data=self.payload(); data.update(package="com.google.android.apps.maps",question="Start driving navigation to Geneva",task=True,labels=["Exit navigation"],controls=["Exit navigation"])
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Navigation is running.","target":"","status":"complete","evidence":["Exit navigation"],"progress":"Navigation is active."}'}}):
            self.assertEqual(m.generate(m.validate(data))["status"],"complete")
    def test_wrong_page_gets_an_actual_return_control(self):
        data=self.payload(); data.update(package="com.android.chrome",question="Weather in Geneva",task=True,labels=["Shop","Close"],controls=["Close"])
        vague={"message":{"content":'{"answer":"Weather is not visible here. Let us try another route.","target":"","status":"working","evidence":[],"progress":""}'}}
        with patch.object(m,"post_json",return_value=vague):
            result=m.generate(m.validate(data)); self.assertEqual(result["target"],"Close"); self.assertEqual(result["source"],"visible-controls")
    def test_wrong_page_does_not_discard_entered_fields(self):
        data=self.payload(); data.update(package="com.android.chrome",question="Weather in Geneva",task=True,labels=["Shop","Close","Name","Filled field: Name"],controls=["Close","Name"],fields=["Name"])
        vague={"message":{"content":'{"answer":"Weather is not visible here. Let us try another route.","target":"","status":"working","evidence":[],"progress":""}'}}
        with patch.object(m,"post_json",return_value=vague):
            self.assertTrue(m.generate(m.validate(data))["recovery"])
    def test_wrong_native_app_does_not_claim_to_open_maps(self):
        data=self.payload(); data.update(question="Open Google Maps",task=True,labels=["Display","Navigate up"],controls=["Navigate up"])
        with patch.object(m,"post_json") as request:
            result=m.generate(m.validate(data)); self.assertEqual(result["target"],"Navigate up"); self.assertIn("leave this screen",result["answer"]); request.assert_not_called()
    def test_writing_and_submitting_are_separate_steps(self):
        self.assertIn("cannot verify",m.check_answer({"answer":"Write ‘Geneva’ in Search, then press Search.","target":"Search"},["Search"],fields=["Search"])["answer"])
    def test_tap_to_open_input_is_not_yet_typing(self):
        reply=m.check_answer({"answer":"Tap ‘Choose destination’ to enter ‘Geneva, Switzerland’.","target":"Choose destination"},["Choose destination"],fields=[])
        self.assertEqual(reply["target"],"Choose destination")
    def test_actual_typing_into_a_non_field_is_still_rejected(self):
        self.assertIn("cannot verify",m.check_answer({"answer":"Enter ‘Geneva’ in ‘Choose destination’.","target":"Choose destination"},["Choose destination"],fields=[])["answer"])
    def test_old_selected_day_cannot_finish_todays_weather(self):
        data=self.payload(); data.update(question="Weather today",task=True,local_date="2026-10-13",timezone="Europe/Zurich",labels=["Mon, Clear, High of 19, Low of 6, selected"],controls=[])
        old={"message":{"content":'{"answer":"Today is Clear, forecast high 19, low 6.","target":"","status":"complete","evidence":["Mon, Clear, High of 19, Low of 6, selected"],"progress":"Weather ready"}'}}
        with patch.object(m,"post_json",return_value=old): self.assertTrue(m.generate(m.validate(data))["recovery"])
    def test_task_keeps_goal_and_recent_guidance(self):
        context=m.validate(self.payload(task=True,history=["You: Make the screen easier to read", "Amelivo: Tap Display."],desired_result="Readable screen"))
        self.assertTrue(context["task"])
        self.assertEqual(context["desired_result"],"Readable screen")
        self.assertEqual(len(context["history"]),2)
    def test_task_private_history_rejected(self):
        with self.assertRaises(ValueError): m.validate(self.payload(history=["My password is secret"]))
    def test_completion_requires_visible_evidence(self):
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Your setting is ready.","target":"","status":"complete","evidence":["Invented success"]}'}}):
            self.assertTrue(m.generate(m.validate(self.payload(task=True)))["recovery"])
    def test_hallucinated_target_discarded(self):
        self.assertEqual(m.check_answer({"answer":"Tap Settings","target":"Settings"},["Brightness"])["target"],"")
    def test_multiple_steps_discarded(self):
        self.assertIn("cannot verify",m.check_answer({"answer":"Tap Display then tap Brightness","target":"Display"},["Display"])["answer"])
    def test_immediate_action_with_purpose_is_not_two_steps(self):
        self.assertEqual(m.check_answer({"answer":"Tap Start date to select tomorrow.","target":"Start date"},["Start date"])["target"],"Start date")
    def test_renamed_control_discarded(self):
        self.assertIn("cannot verify",m.check_answer({"answer":"Tap Colour to change brightness.","target":"Colour contrast"},["Colour contrast"])["answer"])
    def test_real_model_parser_contract(self):
        with patch.object(m,"post_json",return_value={"message":{"content":'{"answer":"Tap Brightness.","target":"Brightness"}'}}):
            self.assertEqual(m.generate(m.validate(self.payload()))["target"],"Brightness")
    def test_demo_payment_requires_own_app_and_marker(self):
        data=dict(provider=m.PROVIDER,package="org.amelivo.travel",question="Help with the fictional booking",labels=["Daytrip journey • train • 4","Pay in demo — no charge"],controls=["Pay in demo — no charge"],demo=True)
        self.assertTrue(m.validate(data)["demo"])
        data["package"]="com.android.chrome"
        with self.assertRaises(ValueError): m.validate(data)
    def test_demo_cannot_send_credentials(self):
        data=dict(provider=m.PROVIDER,package="org.amelivo.travel",question="Help",labels=["Daytrip journey • train • 4","Card number"],controls=[],demo=True)
        with self.assertRaises(ValueError): m.validate(data)
    def test_browser_booking_navigation_does_not_trigger_private_filter(self):
        data=dict(provider=m.PROVIDER,package="com.android.chrome",question="Help me finish booking. What next?",labels=["Sign in","Review your booking","Continue to payment"],controls=["Continue to payment"])
        self.assertEqual(m.validate(data)["controls"],["Continue to payment"])
        self.assertEqual(m.check_answer({"answer":"Check the total, then tap Continue to payment.","target":"Continue to payment"},data["controls"])["target"],"Continue to payment")
if __name__=="__main__": unittest.main()
