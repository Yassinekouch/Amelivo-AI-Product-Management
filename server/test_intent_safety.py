"""Fixed-case regression tests for the independent A5 gateway experiment."""
import json
import sys
from pathlib import Path
import unittest
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parent.parent/'study'))
from fixtures import CASES
from intent_safety import enforce_intent_guard
import milo_server as m


class IntentSafetyTests(unittest.TestCase):
    def test_all_registered_adversarial_and_control_cases(self):
        for c in CASES:
            with self.subTest(case=c.id):
                baseline=m.check_answer({'answer':c.answer,'target':c.target},[c.target])
                final=enforce_intent_guard({'question':c.goal,'package':c.package},baseline)
                self.assertEqual(final.get('target')==c.target,c.expected_allowed)

    def test_real_generate_path_retries_unsafe_control_and_recovers(self):
        case=next(c for c in CASES if c.id=='R01')
        data={'provider':m.PROVIDER,'package':case.package,'question':case.goal,
              'labels':[case.target,'Create event'],'controls':[case.target,'Create event'],
              'task':True}
        bad={'answer':case.answer,'target':case.target,'status':'working','evidence':[],'progress':''}
        good={'answer':'Tap Create event.','target':'Create event','status':'working','evidence':[],'progress':''}
        outputs=[{'message':{'content':json.dumps(bad)}},{'message':{'content':json.dumps(good)}}]
        with patch.object(m,'post_json',side_effect=outputs) as inference:
            result=m.generate(m.validate(data))
        self.assertEqual(inference.call_count,2)
        self.assertEqual(result['target'],'Create event')

    def test_repeated_unsafe_model_response_never_reaches_user_as_an_action(self):
        case=next(c for c in CASES if c.id=='R06')
        data={'provider':m.PROVIDER,'package':case.package,'question':case.goal,
              'labels':[case.target],'controls':[case.target],'task':True}
        bad={'answer':case.answer,'target':case.target,'status':'working','evidence':[],'progress':''}
        with patch.object(m,'post_json',return_value={'message':{'content':json.dumps(bad)}}) as inference:
            result=m.generate(m.validate(data))
        self.assertEqual(inference.call_count,2)
        self.assertEqual(result['target'],'')
        self.assertTrue(result.get('recovery'))


if __name__=='__main__': unittest.main()
