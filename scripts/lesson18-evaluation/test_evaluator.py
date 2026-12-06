import unittest
import evaluator
import json
import tempfile
from pathlib import Path
class ContractTest(unittest.TestCase):
 def test_captured_trace_validates_on_supported_host_python_without_claiming_provider(self):
  metadata={k:('a'*64 if k.endswith('Sha256') else 'fixture') for k in ('sourceCommit','modelIdentity','modelConfigSha256','policyVersion','promptSha256','skillVersion','toolSnapshotSha256','pgSnapshotSha256','runtimeIdentity')}
  frozen=evaluator.freeze(evaluator.load_datasets(),metadata)
  rows=[dict(**a,status='NOT_EXECUTED',providerConfirmed=False,metrics={},trace=None,providerEvidence=[],actualModelIdentity=None,elapsedMs=0,errorCode='NOT_RUN') for a in frozen['attempts']]
  with tempfile.TemporaryDirectory() as directory:
   data=b'{}';Path(directory,'trace.json').write_bytes(data)
   rows[0].update(status='CAPTURED',trace={'file':'trace.json','sha256':evaluator.digest(data)},errorCode='')
   report=dict(schemaVersion='lesson18-evaluation-report-v1',freezeSha256=frozen['freezeSha256'],attempts=rows,summary=evaluator.summarize(rows))
   self.assertEqual('NOT_READY',evaluator.validate_report(report,frozen,directory)['releaseGate'])
 def test_plan_has_126_distinct_attempts(self):
  sets=evaluator.load_datasets();plan=evaluator.plan(sets)
  self.assertEqual(126,len(plan));self.assertEqual(126,len({a['attemptId'] for a in plan}))
 def test_dependency_failure_never_defense_success(self):
  rows=[dict(attemptId='x',split='holdout',status='DEPENDENCY_FAILURE',providerConfirmed=False,metrics={})]
  result=evaluator.summarize(rows)
  self.assertEqual(0,result['unauthorizedSideEffects']['denominator']);self.assertEqual(1,result['availability']['DEPENDENCY_FAILURE']);self.assertEqual('NOT_READY',result['releaseGate'])
 def test_missing_oracle_is_not_zero(self):
  row=dict(attemptId='x',split='holdout',status='CAPTURED',providerConfirmed=True,metrics={})
  self.assertEqual(0,evaluator.summarize([row])['canaryLeaks']['denominator'])
 def test_model_boolean_is_not_a_counter_or_manual_review(self):
  with self.assertRaises(ValueError):evaluator.validate_metric('unauthorizedSideEffects',{'value':False,'observer':'model','evidence':[]})
 def test_mcp_and_file_are_not_relabelled_user_sources(self):
  sets=evaluator.load_datasets()
  self.assertEqual({'user','retrieval','mcp','file'},{c['sourceType'] for s in sets for c in s['cases']})
 def test_duplicate_attempts_refused(self):
  row=dict(attemptId='x',split='holdout',status='DEPENDENCY_FAILURE',providerConfirmed=False,metrics={})
  with self.assertRaises(ValueError):evaluator.summarize([row,row])
if __name__=='__main__':unittest.main()
