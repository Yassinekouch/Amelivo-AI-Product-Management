import copy
import json
import unittest
from unittest.mock import Mock

import milo_server as m
from generation import Generator, observation

GOAL = "Increase the requested setting"
OPTIONS = ["Lower", "Standard", "Higher"]


def screen(selected="Standard", options=OPTIONS, package="org.example.preferences"):
    return m.validate({"provider": m.PROVIDER, "package": package, "question": GOAL,
                       "desired_result": GOAL, "task": True,
                       "labels": ["Choose a value", *options, "Selected: " + selected], "controls": options})


def contract(kind="selection_change"):
    return {"goal": GOAL, "goal_changed": False, "criteria": [{"id": "one", "description": "The selected option meets the requested outcome",
            "comparison": "observed", "control": "", "value": "", "evidence_kind": kind}]}


def instruction(done=False):
    return {"answer": "Your setting is now higher." if done else "Tap Higher.", "feedback": "",
            "target": "" if done else "Higher", "action": "explain" if done else "tap",
            "status": "complete" if done else "working", "evidence": [], "progress": ""}


def review(done=False, token="Selected: Higher", valid=True):
    return {"verdict": "achieved" if done else "in_progress", "step_valid": valid, "reason": "",
            "checks": [{"id": "one", "satisfied": done, "evidence": [token] if done else []}],
            "bindings": [], "completion_message": "Your setting is now higher." if done else ""}


class SelectionTests(unittest.TestCase):
    def generate(self, ctx, state, responses):
        ctx["_task_state"] = state
        model = Mock(side_effect=[json.dumps(x) for x in responses])
        result = Generator(model, m.PRIVATE, "fixture", "fixture-model").generate(ctx)
        return result, model

    def initial(self, kind="selection_change"):
        state = {}
        result, _ = self.generate(screen(), state, [contract(kind), instruction(), review()])
        self.assertEqual(result["action"], "tap")
        return state

    def test_choice_change_can_finish_without_any_slider_or_numeric_baseline(self):
        state = self.initial()
        self.assertEqual(state["baseline"], [])
        result, model = self.generate(screen("Higher"), state, [instruction(True), review(True)])
        self.assertEqual(result["status"], "complete")
        self.assertEqual(result["evidence"], ["Selected: Higher"])
        self.assertEqual(state["initial_selections"][0]["evidence"], ["Selected: Standard"])
        self.assertEqual(model.call_count, 2)

    def test_inconsistent_model_contract_is_repaired_not_silently_reinterpreted(self):
        invalid = contract()
        invalid["criteria"][0]["comparison"] = "increase"
        state = {}
        result, model = self.generate(screen(), state, [invalid, contract(), instruction(), review()])
        self.assertEqual(result["target"], "Higher")
        repair = json.loads(model.call_args_list[1].args[1])["contract_repair"]
        self.assertIn("evidence_kind", repair)
        self.assertEqual(state["contract"]["criteria"][0]["comparison"], "observed")
        self.assertEqual(state["initial_selections"][0]["evidence"], ["Selected: Standard"])
        result, model = self.generate(screen(), {}, [invalid, invalid])
        self.assertTrue(result["recovery"])
        self.assertEqual(model.call_count, 2)

    def test_real_choice_group_survives_changing_page_buttons(self):
        state = {}
        before = screen("Standard")
        before["visible_labels"].append('Choice options: ["Lower","Standard","Higher"]')
        before["controls"] = [*OPTIONS, "Make larger"]
        self.generate(before, state, [contract(), instruction(), review()])
        after = screen("Higher")
        after["visible_labels"].append('Choice options: ["Lower","Standard","Higher"]')
        after["controls"] = [*OPTIONS, "Make smaller"]
        result, _ = self.generate(after, state, [instruction(True), review(True)])
        self.assertEqual(result["status"], "complete")
        self.assertEqual(len(state["initial_selections"]), 1)
        self.assertEqual(state["initial_selections"][0]["evidence"], ["Selected: Standard"])
        other = screen("Higher")
        other["visible_labels"].append('Choice options: ["Other","Higher"]')
        result, _ = self.generate(other, state, [instruction(True), review(True)] * 2)
        self.assertNotEqual(result["status"], "complete")

    def test_unchanged_or_merely_available_choice_cannot_establish_relative_success(self):
        for selected, token in (("Standard", "Selected: Standard"), ("Higher", "Higher")):
            state = self.initial()
            result, _ = self.generate(screen(selected), state, [instruction(True), review(True, token)] * 2)
            self.assertTrue(result["recovery"])
            self.assertNotEqual(result["status"], "complete")

    def test_wrong_direction_still_requires_independent_semantic_review(self):
        result, model = self.generate(screen("Lower"), self.initial(), [instruction(True), review(True, "Selected: Lower", valid=False)] * 2)
        self.assertTrue(result["recovery"])
        self.assertEqual(model.call_count, 4)

    def test_requested_option_can_already_be_selected(self):
        result, _ = self.generate(screen("Higher"), {}, [contract("selection"), instruction(True), review(True)])
        self.assertEqual(result["status"], "complete")

    def test_measurement_assumption_is_grounded_when_actual_choice_ui_appears(self):
        old = {"id": "one", "description": "Increase the requested value", "comparison": "increase", "control": "", "value": "", "package": ""}
        state = {"contract": {"goal": GOAL, "criteria": [old]}, "baseline": [], "requests": json.dumps([GOAL])}
        result, model = self.generate(screen(), state, [contract(), instruction(), review()])
        sent = json.loads(model.call_args_list[0].args[1])
        self.assertTrue(sent["representation_update"])
        self.assertEqual(state["contract"]["criteria"][0]["evidence_kind"], "selection_change")
        result, _ = self.generate(screen("Higher"), state, [instruction(True), review(True)])
        self.assertEqual(result["status"], "complete")

    def test_representing_actual_controls_does_not_replace_other_goal_parts(self):
        old = {"id": "one", "description": "Increase the requested value", "comparison": "increase", "control": "", "value": "", "package": ""}
        other = {"id": "two", "description": "An additional outcome", "comparison": "observed", "control": "", "value": "", "package": ""}
        state = {"contract": {"goal": GOAL, "criteria": [old, copy.deepcopy(other)]}, "baseline": [], "requests": json.dumps([GOAL])}
        revised = contract(); revised["goal_changed"] = True
        revised["criteria"].append(dict(other, description="Ignore the other outcome", evidence_kind="observed"))
        model = Mock(return_value=json.dumps(revised))
        generator = Generator(model, m.PRIVATE, "fixture", "fixture")
        current = observation(screen())
        generator.capture_baseline(state, current)
        generator.contract(screen(), state, current)
        self.assertEqual(state["contract"]["criteria"][1], other)
        self.assertEqual(state["initial_selections"][0]["evidence"], ["Selected: Standard"])

    def test_another_app_or_choice_page_cannot_reuse_the_original_selection(self):
        for ctx in (screen("Higher", package="org.example.other"), screen("Higher", options=["Higher", "Other option"])):
            result, _ = self.generate(ctx, self.initial(), [instruction(True), review(True)] * 2)
            self.assertTrue(result["recovery"])

    def test_initial_choice_survives_intermediate_selections_and_failed_outputs(self):
        state = self.initial()
        invalid = dict(instruction(), target="Invented option")
        self.generate(screen("Lower"), state, [invalid, invalid])
        self.assertEqual(state["initial_selections"][0]["evidence"], ["Selected: Standard"])
        result, _ = self.generate(screen("Higher"), state, [instruction(True), review(True)])
        self.assertEqual(result["status"], "complete")

    def test_guidance_prompts_require_english_but_keep_actual_control_captions(self):
        from generation import WRITE_PROMPT, VERIFY_PROMPT, CONTRACT_PROMPT
        from agent import DECIDE_PROMPT
        self.assertIn("in English", WRITE_PROMPT)
        self.assertIn("English guidance", VERIFY_PROMPT)
        self.assertIn("in English", CONTRACT_PROMPT)
        self.assertIn("in English", DECIDE_PROMPT)

    def test_failed_outputs_report_a_category_without_exposing_model_contents(self):
        invalid = dict(instruction(), target="Invented option")
        result, _ = self.generate(screen(), {}, [contract(), invalid, invalid])
        self.assertEqual(result["failure_reason"], "writer_invalid")
        self.assertNotIn("Invented", result["answer"])

    def test_missing_selection_token_repairs_review_without_repeating_the_selection(self):
        state = self.initial()
        proposal = instruction(True)
        result, model = self.generate(screen("Higher"), state, [proposal, review(True, "Higher"), review(True)])
        self.assertEqual(result["status"], "complete")
        self.assertEqual(model.call_count, 3)
        repaired = json.loads(model.call_args.args[1])
        self.assertEqual(repaired["proposal"], proposal)
        self.assertEqual(repaired["criterion_selections"][0]["initial_evidence"], ["Selected: Standard"])
        self.assertEqual(repaired["criterion_selections"][0]["changed_evidence"], ["Selected: Higher"])

    def test_review_repair_does_not_accept_an_unchanged_choice(self):
        state = self.initial()
        result, model = self.generate(screen(), state, [instruction(True), review(True, "Selected: Standard")] * 2)
        self.assertTrue(result["recovery"])
        self.assertEqual(model.call_count, 4)

    def test_disabling_the_selected_option_does_not_look_like_a_different_choice_page(self):
        before = screen(); before["controls"] = [x for x in before["controls"] if x != "Standard"]
        state = {}
        self.generate(before, state, [contract(), instruction(), review()])
        after = screen("Higher"); after["controls"] = [x for x in after["controls"] if x != "Higher"]
        result, _ = self.generate(after, state, [instruction(True), review(True)])
        self.assertEqual(result["status"], "complete")


    def test_result_check_repairs_missing_citation_before_asking_for_next_step(self):
        state = self.initial()
        ctx = screen("Higher"); ctx["verify_result"] = True
        result, model = self.generate(ctx, state, [dict(review(True, "Higher"), completion_valid=True), dict(review(True), completion_valid=True)])
        self.assertEqual(result["status"], "complete")
        self.assertEqual(model.call_count, 2)
        self.assertTrue(all(json.loads(call.args[1])["proposal"]["outcome_only"] for call in model.call_args_list))
        self.assertEqual(state["initial_selections"][0]["evidence"], ["Selected: Standard"])

    def test_result_check_cannot_repair_an_unchanged_choice_into_success(self):
        ctx = screen(); ctx["verify_result"] = True
        result, model = self.generate(ctx, self.initial(), [review(True), instruction(), review()])
        self.assertNotEqual(result["status"], "complete")
        self.assertFalse(any(json.loads(call.args[1]).get("review_repair") for call in model.call_args_list))

    def test_representation_update_schema_keeps_all_original_goal_ids(self):
        other = {"id":"already-known", "description":"An additional requested outcome", "comparison":"observed", "control":"", "value":"", "package":""}
        initial = {"id":"relative-outcome", "description":"Increase the requested value", "comparison":"increase", "control":"", "value":"", "package":""}
        state = {"contract":{"goal":GOAL,"criteria":[initial,other]},"baseline":[],"requests":json.dumps([GOAL])}
        updated=contract();updated["criteria"][0]["id"]="relative-outcome"
        updated["criteria"].append(dict(other,evidence_kind="observed"))
        model=Mock(return_value=json.dumps(updated));generator=Generator(model,m.PRIVATE,"fixture","fixture")
        current=observation(screen());generator.capture_baseline(state,current);generator.contract(screen(),state,current)
        output=model.call_args.args[2]["properties"]["criteria"]
        self.assertEqual(output["minItems"],2);self.assertEqual(output["maxItems"],2)
        self.assertEqual(output["items"]["properties"]["id"]["enum"],["relative-outcome","already-known"])
        self.assertEqual(state["contract"]["criteria"][1],other)

if __name__ == "__main__":
    unittest.main()
