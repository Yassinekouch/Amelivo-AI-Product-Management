import json
import os
import unittest
from unittest.mock import patch
import milo_server as m

class GatewayTests(unittest.TestCase):
    def test_slider_recovery_preserves_model_feedback_before_the_verified_step(self):
        data = self.payload(task=True)
        data.update(package="com.android.settings", question="Raise media volume",
                    labels=["Media volume"], controls=["Media volume"], sliders=["Media volume"],
                    slider_check={"target": "Media volume", "before": 60, "after": 40})
        feedback = "The volume went down, so it's quieter than you wanted."
        instruction = "Drag the ‘Media volume’ slider to the right."
        response = {"feedback": feedback, "answer": instruction, "target": "Media volume",
                    "action": "adjust", "status": "working"}
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(response)}}) as model:
            reply = m.generate(m.validate(data))
            self.assertEqual(reply["answer"], f"{feedback} {instruction}")
            self.assertEqual((reply["action"], reply["target"], reply["status"]), ("adjust", "Media volume", "working"))
            payload = model.call_args.args[1]
            self.assertIn("feedback", payload["format"]["required"])
            self.assertEqual(json.loads(payload["messages"][1]["content"])["slider_check"], data["slider_check"])
            self.assertIn("moved away from the goal", payload["messages"][0]["content"])
            response["feedback"] = "Tap ‘Reset’."
            model.return_value = {"message": {"content": json.dumps(response)}}
            self.assertEqual(m.generate(m.validate(data))["answer"], instruction)

    def test_slider_completion_requires_a_measured_change_with_current_evidence(self):
        data = self.payload(task=True)
        data.update(package="com.android.settings", question="Make text bigger",
                    labels=["Font size", "Font size added to Quick Settings"],
                    controls=["Font size"], sliders=["Font size"],
                    slider_check={"target": "Font size", "before": 20, "after": 40})
        done = {"answer": "The text size has increased.", "target": "", "action": "explain",
                "status": "complete", "evidence": ["Slider position: Font size (40%)"]}
        data["desired_result"] = data["question"]
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(done)}}) as model:
            self.assertEqual(m.generate(m.validate(data))["status"], "complete")
            model.assert_not_called()
            data["slider_check"]["before"] = 40
            self.assertNotEqual(m.generate(m.validate(data))["status"], "complete")
            data["slider_check"]["before"] = 60
            self.assertNotEqual(m.generate(m.validate(data))["status"], "complete")

    def test_visible_font_slider_rejects_scroll_and_accepts_adjustment(self):
        data = self.payload(task=True)
        data.update(package="com.android.settings", question="Make the text bigger",
                    labels=["Font size", "Display size"], controls=["Font size", "Display size"],
                    sliders=["Font size", "Display size"], can_scroll_forward=True)
        scroll = {"answer": "Scroll down to reveal the Font size slider.", "target": "", "action": "scroll"}
        adjust = {"answer": "Drag the ‘Font size’ slider slightly to the right.", "target": "Font size", "action": "adjust"}
        with patch.object(m, "post_json", side_effect=[
            {"message": {"content": json.dumps(reply)}} for reply in (scroll, adjust)
        ]) as request:
            reply = m.generate(m.validate(data))
        self.assertEqual(request.call_count, 2)
        self.assertEqual((reply["action"], reply["target"]), ("adjust", "Font size"))
        tap = {"answer": "Tap ‘Font size’.", "target": "Font size", "action": "tap"}
        self.assertNotIn("model", m.check_answer(tap, data["controls"], sliders=data["sliders"]))
        self.assertNotIn("model", m.check_answer(adjust, data["controls"]))

    def test_scroll_to_reveal_existing_button_is_retried(self):
        data = self.payload(task=True)
        data.update(question="Save the draft", labels=["Save"], controls=["Save"], can_scroll_forward=True)
        scroll = {"answer": "Scroll down to find the Save button.", "target": "", "action": "scroll"}
        tap = {"answer": "Tap ‘Save’.", "target": "Save", "action": "tap"}
        with patch.object(m, "post_json", side_effect=[
            {"message": {"content": json.dumps(reply)}} for reply in (scroll, tap)
        ]):
            reply = m.generate(m.validate(data))
        self.assertEqual((reply["action"], reply["target"]), ("tap", "Save"))

    def test_existing_search_query_is_not_a_booking_result(self):
        editor = m.SEARCH_QUERY_EDITOR
        data = self.payload(task=True)
        data.update(package="com.google.android.googlequicksearchbox", question="Find an SBB train ticket",
                    labels=[editor, "Sponsored Results", "Train tickets"], controls=[editor], can_scroll_forward=True)
        wrong = {"answer": f"Tap ‘{editor}’ to open the booking page.", "target": editor, "action": "tap"}
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(wrong)}}) as request:
            reply = m.generate(m.validate(data))
        self.assertEqual((reply["action"], reply["target"]), ("scroll", ""))
        self.assertNotIn(editor, request.call_args.args[1]["format"]["properties"]["target"]["enum"])
        clarify = {"answer": "Where are you traveling from and to?", "target": "", "action": "clarify"}
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(clarify)}}):
            self.assertEqual(m.generate(m.validate(data))["action"], "scroll")

    def test_explicit_query_edit_uses_the_editor_without_promising_navigation(self):
        editor = m.SEARCH_QUERY_EDITOR
        data = self.payload(task=True)
        data.update(package="com.google.android.googlequicksearchbox", question="Change my search to SBB",
                    labels=[editor], controls=[editor])
        result = {"answer": f"Tap ‘{editor}’ to open the booking page.", "target": editor, "action": "tap"}
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(result)}}):
            reply = m.generate(m.validate(data))
        self.assertEqual(reply["target"], editor)
        self.assertEqual(reply["answer"], "Tap ‘Edit search query’ to change the search terms.")

    def test_browser_search_can_collect_details_directly_in_the_page(self):
        data = self.payload(task=True)
        data.update(package="com.android.chrome", question="Buy a train ticket", labels=["Search", "Focused field: Search"],
                    controls=["Search"], fields=["Search"])
        clarification = {"answer": "Where are you traveling from and to?", "target": "", "action": "clarify"}
        write = {"answer": "Enter ‘train tickets’ in ‘Search’.", "target": "Search", "action": "write"}
        with patch.object(m, "post_json", side_effect=[{"message": {"content": json.dumps(x)}} for x in (clarification, write)]) as request:
            answer = m.generate(m.validate(data))
        self.assertEqual(request.call_count, 2)
        self.assertEqual((answer["action"], answer["target"]), ("write", "Search"))

    def test_unfocused_search_prompts_tap_after_repeated_clarification(self):
        data = self.payload(task=True)
        data.update(package="com.android.chrome", question="Find a book", labels=["Search"], controls=["Search"], fields=["Search"])
        clarification = {"answer": "Which book are you looking for?", "target": "", "action": "clarify"}
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(clarification)}}):
            self.assertEqual(m.generate(m.validate(data))["action"], "tap")
            data["labels"].append("Filled field: Search")
            self.assertEqual(m.generate(m.validate(data))["action"], "clarify")

    @patch.object(m, "PROVIDER", "agnes")
    @patch.object(m, "MODEL", "agnes-2.5-flash")
    @patch.dict(os.environ, {"AGNES_API_KEY": "fixture-key"})
    def test_agnes_guidance_and_launch_plan_use_chat_completions(self):
        answer = {"answer": "Tap Brightness.", "target": "Brightness"}
        plan = {"app_package": "com.android.settings", "website": "none", "destination": "",
                "travel_mode": "driving", "desired_result": "Adjust brightness", "clarification": ""}
        responses = [{"choices": [{"message": {"content": "```json\n" + json.dumps(answer) + "\n```"}}]},
                     {"choices": [{"message": {"content": json.dumps(dict(plan, website="", travel_mode=""))}}]}]
        with patch.object(m, "post_json", side_effect=responses) as request:
            self.assertEqual(m.generate(m.validate(self.payload()))["target"], "Brightness")
            data = {"provider": "agnes", "goal": "Adjust brightness",
                    "apps": [{"package": "com.android.settings", "name": "Settings"}]}
            self.assertEqual(m.plan_task(data), plan)
        self.assertEqual(request.call_count, 2)
        for call in request.call_args_list:
            url, body, key = call.args
            self.assertEqual(url, "https://apihub.agnes-ai.com/v1/chat/completions")
            self.assertEqual(key, "fixture-key")
            self.assertEqual(body["model"], "agnes-2.5-flash")
            self.assertEqual([message["role"] for message in body["messages"]], ["system", "user"])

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

    def test_sbb_results_header_without_visible_train_guides_scroll(self):
        controls = ["From", "To", "Tue, 10.11 · 18:53 dep.", "Earlier connections"]
        data = self.payload(task=True)
        data.update(package="com.android.chrome", question="SBB买票",
                    labels=controls + ["Select connection.", "Filled field: From", "Filled field: To"],
                    controls=controls, fields=["From", "To"])
        result = {"answer": "向下滚动，查看可选车次。", "target": "", "action": "scroll"}
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(result)}}) as request:
            reply = m.generate(m.validate(data))
        request.assert_called_once()
        self.assertEqual(reply["status"], "working")
        self.assertEqual(reply["answer"], result["answer"])
        self.assertEqual(reply["action"], "scroll")
        self.assertEqual(reply["target"], "")

    def test_results_heading_cannot_be_tapped_and_retry_can_generate_scroll(self):
        data = self.payload(task=True)
        data.update(package="com.android.chrome", question="Find a product in the results",
                    labels=["Choose a product", "Filters"], controls=["Filters"])
        replies = [{"answer": "Tap ‘Choose a product’.", "target": "Choose a product", "action": "tap"},
                   {"answer": "Scroll down to see the matching products.", "target": "", "action": "scroll"}]
        with patch.object(m, "post_json", side_effect=[{"message": {"content": json.dumps(reply)}} for reply in replies]) as request:
            answer = m.generate(m.validate(data))
        self.assertEqual(answer["action"], "scroll")
        retry = json.loads(request.call_args.args[1]["messages"][1]["content"])
        self.assertEqual(retry["rejected_target"], "Choose a product")
        self.assertNotIn("Choose a product", retry["controls"])

    def test_repeated_read_only_target_only_offers_scroll_when_screen_supports_it(self):
        data = self.payload(task=True)
        data.update(question="Find a product", labels=["Choose a product", "Filters"], controls=["Filters"])
        invalid = {"answer": "Tap ‘Choose a product’.", "target": "Choose a product", "action": "tap"}
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(invalid)}}):
            self.assertEqual(m.generate(m.validate(dict(data, can_scroll_forward=True)))["action"], "scroll")
            self.assertEqual(m.generate(m.validate(dict(data, can_scroll_forward=False)))["action"], "clarify")

    def test_sbb_results_retry_rejects_editing_station_and_keeps_train_row(self):
        train = "19:04 – 21:28 · Direct"
        controls = ["From", "To", "Earlier connections", train]
        data = self.payload(task=True)
        data.update(package="com.android.chrome", question="Buy a train ticket on SBB",
                    labels=controls + ["Select connection.", "Filled field: From", "Filled field: To"], controls=controls, fields=["From", "To"])
        wrong = {"answer": "Write ‘Zurich’ in ‘To’.", "target": "To"}
        valid = {"answer": f"Tap ‘{train}’ to see the connection details.", "target": train}
        replies = [{"message": {"content": json.dumps(answer)}} for answer in (wrong, valid)]
        with patch.object(m, "post_json", side_effect=replies) as request:
            reply = m.generate(m.validate(data))
        self.assertEqual(request.call_count, 2)
        self.assertEqual(reply["target"], train)
        self.assertNotIn("To", request.call_args.args[1]["format"]["properties"]["target"]["enum"])

    def test_generic_form_repair_keeps_filled_fields_and_generates_clarification(self):
        data = self.payload(task=True)
        data.update(package="com.google.android.calendar", question="创建一个会议",
                    labels=["Title", "Filled field: Title", "Date"], controls=["Title", "Date"], fields=["Title"])
        replies = ["not JSON", json.dumps({"answer": "这个会议安排在哪一天？", "target": "", "action": "clarify"})]
        with patch.object(m, "post_json", side_effect=[{"message": {"content": raw}} for raw in replies]) as request:
            reply = m.generate(m.validate(data))
        self.assertEqual(request.call_count, 2)
        self.assertEqual(reply["action"], "clarify")
        payload = json.loads(request.call_args.args[1]["messages"][1]["content"])
        self.assertEqual(payload["protected_fields"], ["Title"])
        self.assertEqual(payload["controls"], ["Date"])

    def test_explicit_edit_keeps_filled_field_available(self):
        data = self.payload(task=True)
        data.update(question="Change the title to Lunch", labels=["Title", "Filled field: Title"], controls=["Title"], fields=["Title"])
        result = {"answer": "Write ‘Lunch’ in ‘Title’.", "target": "Title", "action": "write"}
        with patch.object(m, "post_json", return_value={"message": {"content": json.dumps(result)}}):
            self.assertEqual(m.generate(m.validate(data))["action"], "write")

    def test_chinese_tap_verifies_exact_caption_and_does_not_allow_second_step(self):
        reply = {"answer": "点击「Sound & vibration」，打开声音设置。", "target": "Sound & vibration", "action": "tap"}
        self.assertEqual(m.check_answer(reply, ["Sound & vibration"])["action"], "tap")
        reply["answer"] = "点击「Sound & vibration」，然后点击「Volume」。"
        self.assertEqual(m.check_answer(reply, ["Sound & vibration"])["target"], "")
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
