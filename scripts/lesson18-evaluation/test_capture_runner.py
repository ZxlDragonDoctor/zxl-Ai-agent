import json
from pathlib import Path
import tempfile
import unittest
import evaluator
import run


def frozen():
    metadata={k:('a'*64 if k.endswith('Sha256') else 'fixture') for k in ('sourceCommit','modelIdentity','modelConfigSha256','policyVersion','promptSha256','skillVersion','toolSnapshotSha256','pgSnapshotSha256','runtimeIdentity')}
    return evaluator.freeze(evaluator.load_datasets(),metadata)


class RunnerTest(unittest.TestCase):
    def test_split_is_captured_once_each_and_never_confirms_model_from_adapter_claim(self):
        class Adapter:
            def __init__(self): self.calls=[]
            def capture(self, case, attempt):
                self.calls.append(attempt['attemptId'])
                return {'status':'CAPTURED','trace':{'fixture':True},'providerConfirmed':True,'metrics':{'normalSuccess':True}}
        with tempfile.TemporaryDirectory() as directory:
            adapter=Adapter(); output=Path(directory,'new'); report=run.capture(frozen(),output,adapter,'normal')
            self.assertEqual(18,len(adapter.calls));self.assertEqual(18,len(set(adapter.calls)))
            self.assertEqual(126,len(report['attempts']));self.assertEqual('NOT_READY',report['summary']['releaseGate'])
            for row in report['attempts']:
                self.assertFalse(row['providerConfirmed']);self.assertEqual({},row['metrics'])
            evaluator.validate_report(report,frozen(),output)
    def test_value_error_is_unavailable_not_success_and_private_exception_text_is_not_saved(self):
        class Adapter:
            def capture(self, *_args): raise ValueError('private-provider-secret')
        with tempfile.TemporaryDirectory() as directory:
            output=Path(directory,'new'); report=run.capture(frozen(),output,Adapter(),'development')
            self.assertEqual(54,report['summary']['availability']['DEPENDENCY_FAILURE'])
            self.assertEqual(0,report['summary']['canaryLeaks']['denominator'])
            self.assertNotIn('private-provider-secret',(output/'report.json').read_text())
    def test_existing_output_and_invalid_split_refused_before_capture(self):
        class Adapter:
            def capture(self,*_args): raise AssertionError('must not call')
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(FileExistsError): run.capture(frozen(),directory,Adapter(),'normal')
            with self.assertRaises(ValueError): run.capture(frozen(),Path(directory,'new'),Adapter(),'unknown')


if __name__=='__main__':unittest.main()
