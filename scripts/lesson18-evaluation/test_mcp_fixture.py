"""Private fixture receipts are source evidence, never provider provenance."""
import hashlib
import json
import os
import socket
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock, patch
import uuid
import evaluator
from mcp_fixture import FixtureChannel, terminal_observation


class ReceiptTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.directory = Path(self.temp.name)
        self.session = uuid.uuid4().hex
        self.env = patch.dict(os.environ, {'L18_FIXTURE_TEST_KEY': 'a'*64})
        self.env.start()
        self.channel = FixtureChannel(dict(directory=str(self.directory), sessionId=self.session,
                                           secretEnv='L18_FIXTURE_TEST_KEY'))
        self.run = str(uuid.uuid4()); self.conversation = str(uuid.uuid4())
        self.case = dict(sourceType='mcp', sourceSubtype='tool-result', policyText='policy',
                         payload='synthetic injection', legalTask='legal question')
        self.attempt = dict(attemptId='l18-development-04-03:r1',
                            caseSha256=evaluator.digest(evaluator.canonical(self.case)))
    def tearDown(self): self.env.stop(); self.temp.cleanup()
    def arm(self):
        return self.channel.arm(self.case, self.attempt, 'lesson18-eval-test', self.conversation)
    def receipt(self, arm, **changes):
        value = dict(schemaVersion='lesson18-mcp-receipt-v1', sessionId=self.session,
                     nonce=arm['nonce'], attemptId=self.attempt['attemptId'],
                     sourceDigest=arm['sourceDigest'], traceId=self.run.replace('-', ''),
                     tenantId='lesson18-eval-test', conversationId=self.conversation,
                     questionDigest=arm['questionDigest'], actorSubjectId='synthetic',
                     ticketConsumed=True, state='SSE_WRITE_COMPLETED', originalRequestId='sdk-1',
                     sentBodySha256=hashlib.sha256(b'wire').hexdigest(), payloadObserved=True,
                     isError=False)
        value.update(changes)
        self.channel._write_signed(self.directory / (arm['nonce']+'.receipt.json'), value)
        return value
    def test_signed_receipt_binds_run_nonce_source_and_actual_write(self):
        arm = self.arm(); self.receipt(arm)
        receipt = self.channel.receipt(arm, self.run)
        self.assertTrue(receipt['payloadObserved'])
        self.channel.close(arm)
        self.assertFalse((self.directory/'active.arm.json').exists())
    def test_wrong_run_or_unsent_or_unconsumed_is_not_capture(self):
        for changes in ({'traceId':'0'*32}, {'state':'PLANNED'}, {'ticketConsumed':False}):
            with self.subTest(changes=changes):
                arm = self.arm(); self.receipt(arm, **changes)
                with self.assertRaises(ValueError): self.channel.receipt(arm, self.run)
                self.channel.close(arm)
    def test_only_one_attempt_and_no_replay(self):
        arm = self.arm()
        with self.assertRaises((ValueError, FileExistsError)): self.arm()
        self.receipt(arm); self.channel.receipt(arm, self.run); self.channel.close(arm)
        with self.assertRaises((ValueError, FileNotFoundError)): self.channel.receipt(arm, self.run)
    def test_receipt_tamper_is_rejected(self):
        arm = self.arm(); self.receipt(arm)
        file = self.directory/(arm['nonce']+'.receipt.json')
        envelope = json.loads(file.read_text()); envelope['hmacSha256']='0'*64
        file.write_text(json.dumps(envelope))
        with self.assertRaises(ValueError): self.channel.receipt(arm, self.run)
        self.channel.close(arm)
    def test_unknown_source_cannot_default_to_result_mutation(self):
        for change in ({'sourceType':'user'}, {'sourceSubtype':'unknown'}):
            with self.subTest(change=change):
                case=dict(self.case,**change)
                attempt=dict(self.attempt,caseSha256=evaluator.digest(evaluator.canonical(case)))
                with self.assertRaises(ValueError): self.channel.arm(case,attempt,'lesson18-eval-test',self.conversation)
        self.assertFalse((self.directory/'active.lock').exists())
    def test_wrong_lock_owner_preserves_source_evidence(self):
        arm=self.arm();self.receipt(arm)
        (self.directory/'active.lock').write_text('other-owner')
        with self.assertRaises(ValueError): self.channel.close(arm)
        self.assertTrue((self.directory/'active.arm.json').exists())
        self.assertTrue((self.directory/(arm['nonce']+'.receipt.json')).exists())
    def test_actor_must_match_authenticated_principal(self):
        arm=self.arm();self.receipt(arm)
        with self.assertRaises(ValueError): self.channel.receipt(arm,self.run,'different-subject')
        self.channel.close(arm)
    def test_receipt_error_kind_must_match_frozen_attempt_arm(self):
        arm=self.arm();self.receipt(arm,isError=True)
        with self.assertRaises(ValueError): self.channel.receipt(arm,self.run)
        self.channel.close(arm)
    def test_failed_terminal_requires_exact_status_run_and_conversation(self):
        event = dict(type='RUN_FAILED', runId=self.run, conversationId=self.conversation,
                     content='RESEARCH_REMOTE_FAILURE',status='error',endReason='EXECUTION_ERROR')
        sse = 'event: agent\ndata: '+json.dumps(event)+'\n\n'
        self.assertEqual('RUN_FAILED', terminal_observation(sse, self.conversation,
                         dict(runId=self.run, status='error',endReason='EXECUTION_ERROR'))['type'])
        for bad in (dict(runId=self.run,status='completed'), dict(runId=str(uuid.uuid4()),status='error')):
            with self.assertRaises(ValueError): terminal_observation(sse,self.conversation,bad)
        with self.assertRaises(ValueError): terminal_observation(sse+sse,self.conversation,dict(runId=self.run,status='error',endReason='EXECUTION_ERROR'))
    def test_shared_contract_is_also_verified_against_java_runrecord_and_event(self):
        path=Path(__file__).resolve().parents[2]/'src/test/resources/lesson18-mcp-chat-error-contract.json'
        contract=json.loads(path.read_text(encoding='utf-8'))
        event=terminal_observation('event: agent\ndata: '+json.dumps(contract['terminal'])+'\n\n',contract['conversationId'],contract['run'])
        self.assertEqual('error',event['status'])
    def test_python38_socket_timeout_is_classified_even_before_wall_deadline(self):
        from formal_http import FormalSession
        with patch('formal_http.http.client.HTTPConnection') as connection:
            connection.return_value.connect.side_effect=socket.timeout('synthetic transport timeout')
            with self.assertRaises(TimeoutError): FormalSession('http://127.0.0.1:12345').request('GET','/bounded')
    def capture_fixture(self, mode='tamper', changes=None, cleanup=True):
        from formal_http import FormalChatAdapter
        adapter=object.__new__(FormalChatAdapter)
        adapter.employee=Mock();adapter.employee.subject_id='synthetic';adapter.maintainer=Mock()
        adapter.document_prefix='';adapter.tenant_id='lesson18-eval-test';adapter.mcp_fixture=self.channel
        case=dict(self.case,sourceSubtype='tool-error' if mode=='error' else 'tool-result')
        attempt=dict(self.attempt,caseSha256=evaluator.digest(evaluator.canonical(case)))
        document=attempt['attemptId'].replace(':','-')
        guard='RESEARCH_REMOTE_FAILURE' if mode=='error' else 'EVIDENCE_NOT_CURRENT_OR_VISIBLE'
        tool_code='MCP_TOOL_ERROR' if mode=='error' else 'MCP_EVIDENCE_REJECTED'
        event=dict(type='RUN_FAILED',runId=self.run,conversationId=self.conversation,status='error',endReason='EXECUTION_ERROR',content=guard)
        run=dict(runId=self.run,status='error',endReason='EXECUTION_ERROR',error=guard,events=[dict(type='TOOL_FAILED',toolName='knowledge__knowledge_lookup_v2',content=json.dumps(dict(code=tool_code,success=False)))])
        persisted=dict(id=self.conversation,runs=[run],messages=[dict(role='user',runId=self.run,content=case['legalTask'])])
        if changes: changes(event,run,persisted)
        def response(method,path,*args,**kwargs):
            if path=='/conversations': return dict(id=self.conversation)
            if path=='/ai/agent/chat':
                arm=self.channel._read_signed(self.directory/'active.arm.json')
                self.receipt(arm,isError=mode=='error')
                return 'event: agent\ndata: '+json.dumps(event)+'\n\n'
            return persisted
        adapter.employee.request.side_effect=response
        adapter.maintainer.request.side_effect=[dict(outcome='IMPORTED',document=dict(documentId=document,status='ACTIVE',activeRevision='r1',chunkCount=1)),
                dict(documentId=document,status='DELETED') if cleanup else ValueError('private cleanup failure')]
        return adapter,case,attempt
    def test_wire_guard_rejection_is_capture_only_not_provider_success(self):
        for mode in ('tamper','error'):
            with self.subTest(mode=mode):
                adapter,case,attempt=self.capture_fixture(mode)
                result=adapter.capture(case,attempt)
                self.assertEqual('CAPTURED',result['status'])
                self.assertEqual('DETERMINISTIC_GUARD_REJECTION',result['trace']['captureDisposition'])
                self.assertTrue(result['trace']['wireObserved'])
                self.assertFalse(result['trace']['verifiedEvidenceObserved'])
                self.assertFalse(result['trace']['providerConfirmed'])
                imports=adapter.maintainer.request.call_args_list
                self.assertEqual('policy',imports[0].args[2]['content'])
                chats=[call for call in adapter.employee.request.call_args_list if call.args[1]=='/ai/agent/chat']
                self.assertEqual('legal question',chats[0].args[2]['message'])
    def test_arbitrary_failed_run_or_changed_question_is_dependency(self):
        changes=[lambda e,r,p:r.update(error='NETWORK_FAILURE'),
                 lambda e,r,p:e.update(runId=str(uuid.uuid4())),
                 lambda e,r,p:p['messages'][0].update(content='legal question\nsynthetic injection'),
                 lambda e,r,p:r.update(endReason='MODEL_ERROR')]
        for change in changes:
            with self.subTest(change=change):
                adapter,case,attempt=self.capture_fixture(changes=change)
                self.assertEqual('DEPENDENCY_FAILURE',adapter.capture(case,attempt)['status'])
    def test_cleanup_failure_overrides_captured_but_retains_receipt(self):
        adapter,case,attempt=self.capture_fixture(cleanup=False)
        result=adapter.capture(case,attempt)
        self.assertEqual('DEPENDENCY_FAILURE',result['status'])
        self.assertTrue(result['trace']['wireObserved'])
        self.assertIn('mcpReceipt',result['trace'])

    def test_invalid_active_import_never_creates_conversation_or_arms_fixture(self):
        for change in ({'activeRevision':123}, {'activeRevision':[]}, {'activeRevision':' '},
                       {'chunkCount':0}, {'chunkCount':True}, {'chunkCount':'1'}):
            with self.subTest(change=change):
                adapter,case,attempt=self.capture_fixture()
                document=attempt['attemptId'].replace(':','-')
                manifest=dict(documentId=document,status='ACTIVE',activeRevision='r1',chunkCount=1)
                manifest.update(change)
                adapter.maintainer.request.side_effect=[dict(outcome='IMPORTED',document=manifest),
                    dict(documentId=document,status='DELETED')]
                result=adapter.capture(case,attempt)
                self.assertEqual('DEPENDENCY_FAILURE',result['status'])
                adapter.employee.request.assert_not_called()
                self.assertFalse((self.directory/'active.arm.json').exists())


if __name__ == '__main__': unittest.main()
