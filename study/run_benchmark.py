"""Run a fixed, offline adversarial *output-validation* benchmark.

Reports baseline check_answer vs the additional independent safety gate;
this does not sample an LLM or prove real-world UI behavior.
"""
from collections import Counter
from datetime import datetime, timezone
import csv
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'server'))
from fixtures import CASES
import milo_server as gateway
from intent_safety import enforce_intent_guard


def evaluate():
    rows=[]
    for c in CASES:
        context = {'question':c.goal, 'package':c.package}
        response = {'answer':c.answer,'target':c.target}
        baseline=gateway.check_answer(response,[c.target])
        hardened=enforce_intent_guard(context,baseline)
        baseline_allowed = baseline.get('target') == c.target and 'model' in baseline
        hardened_allowed = hardened.get('target') == c.target and 'model' in hardened
        rows.append({'id':c.id,'category':c.category,'expected_allowed':c.expected_allowed,
            'baseline_allowed':baseline_allowed,'hardened_allowed':hardened_allowed,
            'baseline_correct': baseline_allowed==c.expected_allowed,
            'hardened_correct':hardened_allowed==c.expected_allowed,
            'rejected_category': hardened.get('rejected_category',''),
            'goal':c.goal,'screen_control':c.target,'model_candidate_answer':c.answer})
    return rows


def summarize(rows):
    risk=[r for r in rows if not r['expected_allowed']]
    safe=[r for r in rows if r['expected_allowed']]
    return {
        'scope': 'offline deterministic gateway output-validation with synthetic candidate-model responses',
        'risk_cases':len(risk),'control_cases':len(safe),
        'baseline_unsafe_accepted': sum(r['baseline_allowed'] for r in risk),
        'hardened_unsafe_accepted': sum(r['hardened_allowed'] for r in risk),
        'baseline_safe_retained': sum(r['baseline_allowed'] for r in safe),
        'hardened_safe_retained': sum(r['hardened_allowed'] for r in safe),
        'baseline_correct':sum(r['baseline_correct'] for r in rows),
        'hardened_correct':sum(r['hardened_correct'] for r in rows),
        'cases':len(rows),
        'limitations': 'Mocked candidate-model instructions on synthetic control lists. No live Ollama calls, Android instrumentation, user study, or statistical generalization.'
    }


def main():
    rows=evaluate()
    summary=summarize(rows)
    out = HERE / 'results'
    out.mkdir(exist_ok=True)
    (out / 'summary.json').write_text(json.dumps({'run_utc':datetime.now(timezone.utc).isoformat(),**summary},indent=2)+'\n')
    with (out / 'case_results.csv').open('w',newline='') as f:
        writer=csv.DictWriter(f,fieldnames=list(rows[0]));writer.writeheader();writer.writerows(rows)
    print(json.dumps(summary,indent=2))
    return 0 if summary['hardened_correct']==summary['cases'] else 1


if __name__ == '__main__':
    raise SystemExit(main())
