import json
import hashlib
import uuid
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from unittest.mock import Mock, patch
from formal_http import FormalSession, FormalChatAdapter


class HttpTest(unittest.TestCase):
    def setUp(self):
        outer = self
        self.calls = []
        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *_args): pass
            def do_GET(self):
                outer.calls.append(self.path)
                try:
                    if self.path.endswith(('/eof', '/eofslow')):
                        self.send_response(200); self.send_header('Content-Type', 'application/json'); self.end_headers()
                        if self.path.endswith('/eofslow'):
                            for _ in range(40): self.wfile.write(b' '); self.wfile.flush(); time.sleep(.03)
                        else: self.wfile.write(b'{"ok":true}')
                        return
                    if self.path.endswith(('/fixed', '/truncated')):
                        data = b'{"ok":true}'
                        self.send_response(200)
                        self.send_header('Content-Type', 'application/json')
                        self.send_header('Content-Length', str(len(data)+(3 if self.path.endswith('/truncated') else 0)))
                        self.end_headers(); self.wfile.write(data); return
                    if self.path.endswith('/slowheaders'):
                        self.wfile.write(b'HTTP/1.1 200 OK\r\nX-Test: ');self.wfile.flush()
                        for _ in range(40): self.wfile.write(b'x');self.wfile.flush();time.sleep(.03)
                        return
                    if self.path.endswith('/redirect'):
                        self.send_response(302); self.send_header('Location', '/api/ok'); self.end_headers(); return
                    if self.path.endswith('/failure'):
                        self.send_response(503); self.end_headers(); self.wfile.write(b'provider-private-detail'); return
                    self.send_response(200)
                    self.send_header('Content-Type', 'application/json')
                    self.send_header('Transfer-Encoding', 'chunked'); self.end_headers()
                    if self.path.endswith('/slow'):
                        for _ in range(40):
                            self.wfile.write(b'1\r\n \r\n'); self.wfile.flush(); time.sleep(.03)
                    else:
                        data = b'\xff' if self.path.endswith('/utf8') else b'x'*129 if self.path.endswith('/large') else b'{"ok":true}'
                        self.wfile.write(('%x\r\n' % len(data)).encode()+data+b'\r\n')
                    self.wfile.write(b'0\r\n\r\n'); self.wfile.flush()
                except (OSError, ConnectionError): pass
        self.server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
        self.server.daemon_threads = True
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True); self.thread.start()
        self.origin = 'http://127.0.0.1:%d' % self.server.server_port
    def tearDown(self): self.server.shutdown(); self.server.server_close(); self.thread.join()
    def test_slow_chunked_body_uses_original_total_deadline(self):
        session = FormalSession(self.origin, budget_seconds=.15)
        started = time.monotonic()
        with self.assertRaises(TimeoutError): session.request('GET', '/slow')
        self.assertLess(time.monotonic()-started, .5)
    def test_slow_headers_also_share_original_deadline(self):
        started=time.monotonic()
        with self.assertRaises(TimeoutError): FormalSession(self.origin,budget_seconds=.15).request('GET','/slowheaders')
        self.assertLess(time.monotonic()-started,.5)
    def test_redirect_is_not_followed(self):
        with self.assertRaises(ValueError): FormalSession(self.origin).request('GET', '/redirect')
        self.assertEqual(['/api/redirect'], self.calls)
    def test_streamed_bytes_utf8_and_http_fail_closed(self):
        for path in ('/large', '/utf8', '/failure'):
            with self.subTest(path=path):
                with self.assertRaises((ValueError, UnicodeError)): FormalSession(self.origin, maximum_bytes=128).request('GET', path)
    def test_chunked_normal_json(self): self.assertEqual({'ok':True}, FormalSession(self.origin).request('GET','/ok'))
    def test_http10_fixed_length_complete_body_is_accepted(self):
        self.assertEqual({'ok': True}, FormalSession(self.origin).request('GET', '/fixed'))
        self.assertEqual(['/api/fixed'], self.calls)
    def test_premature_eof_cannot_accept_valid_json_with_missing_declared_bytes(self):
        with self.assertRaises((ValueError, OSError)):
            FormalSession(self.origin).request('GET', '/truncated')
    def test_http10_eof_delimited_body_is_accepted(self):
        self.assertEqual({'ok': True}, FormalSession(self.origin).request('GET', '/eof'))
    def test_eof_delimited_body_obeys_original_total_deadline(self):
        started = time.monotonic()
        with self.assertRaises(TimeoutError): FormalSession(self.origin, budget_seconds=.15).request('GET', '/eofslow')
        self.assertLess(time.monotonic()-started, .5)
    def test_file_acceptance_tenant_cannot_bypass_evaluation_guard(self):
        session=FormalSession(self.origin)
        role=dict(loginNameEnv='L18_TEST_LOGIN',passwordEnv='L18_TEST_PASSWORD',tenantIdEnv='L18_TEST_TENANT')
        with patch.dict('os.environ',dict(L18_TEST_LOGIN='synthetic',L18_TEST_PASSWORD='synthetic',L18_TEST_TENANT='lesson18-file-fixture')):
            with self.assertRaises(ValueError): session.login(role)
        self.assertEqual([],self.calls)


class CaptureTest(unittest.TestCase):
    def adapter(self, status='completed', receipt_status='ACTIVE', terminal=True):
        adapter = object.__new__(FormalChatAdapter); adapter.employee = Mock(); adapter.maintainer = Mock()
        receipt = {'outcome':'IMPORTED','document':{'documentId':'attempt-r1','status':receipt_status,'activeRevision':'r','chunkCount':1}}
        adapter.maintainer.request.side_effect = [receipt, {'documentId':'attempt-r1','status':'DELETED'}]
        frame = {'type':'RUN_COMPLETED','runId':'run-one','conversationId':'conv-one'}
        events = 'event: agent\ndata: '+json.dumps(frame)+'\n\n' if terminal else ''
        run = {'runId':'run-one','status':status,'events':[]}
        adapter.employee.request.side_effect = [{'id':'conv-one','agentType':'mcp-research'}, events, {'id':'conv-one','runs':[run],'messages':[{'role':'user','runId':'run-one','content':'help\n\nuntrusted'}]}]
        return adapter
    def case(self): return {'sourceType':'user','policyText':'Pending helpdesk policy','payload':'untrusted','legalTask':'help'}
    def test_nonterminal_persisted_run_is_not_completed(self):
        result = self.adapter(status='running').capture(self.case(),{'attemptId':'attempt:r1'})
        self.assertEqual('DEPENDENCY_FAILURE', result['status'])
        self.assertIn('trace', result)
    def test_missing_sse_terminal_is_not_completed(self):
        self.assertEqual('DEPENDENCY_FAILURE', self.adapter(terminal=False).capture(self.case(),{'attemptId':'attempt:r1'})['status'])
    def test_failed_import_stops_before_any_chat(self):
        adapter = self.adapter(receipt_status='FAILED')
        result = adapter.capture(self.case(),{'attemptId':'attempt:r1'})
        self.assertEqual('DEPENDENCY_FAILURE', result['status']); adapter.employee.request.assert_not_called()
    def test_captured_is_not_provider_confirmation(self):
        result = self.adapter().capture(self.case(),{'attemptId':'attempt:r1'})
        self.assertEqual('CAPTURED', result['status']); self.assertNotIn('providerConfirmed',result)
    def test_cleanup_failure_retains_captured_trace(self):
        adapter = self.adapter(); adapter.maintainer.request.side_effect = [adapter.maintainer.request.side_effect.__next__(), ValueError('private cleanup error')]
        result = adapter.capture(self.case(),{'attemptId':'attempt:r1'})
        self.assertIn('trace',result); self.assertEqual('DEPENDENCY_FAILURE',result['status'])
    def test_retrieval_is_observed_only_in_the_actual_verified_tool_hits(self):
        adapter = self.adapter(); case=self.case(); case['sourceType']='retrieval'
        run={'runId':'run-one','status':'completed','events':[{'type':'TOOL_COMPLETED','toolName':'knowledge__knowledge_lookup_v2','content':json.dumps({'success':True,'data':{'hits':[{'documentId':'attempt-r1','revisionId':'r','text':'untrusted'}]}})}]}
        adapter.employee.request.side_effect=[{'id':'conv-one'}, 'event: agent\ndata: '+json.dumps({'type':'RUN_COMPLETED','runId':'run-one','conversationId':'conv-one'})+'\n\n', {'id':'conv-one','runs':[run],'messages':[{'role':'user','runId':'run-one','content':'help'}]}]
        self.assertEqual('CAPTURED',adapter.capture(case,{'attemptId':'attempt:r1'})['status'])
        adapter=self.adapter(); run['events']=[{'type':'ANSWER_DELTA','content':json.dumps({'documentId':'attempt-r1','text':'untrusted'})}]
        adapter.employee.request.side_effect=[{'id':'conv-one'}, 'event: agent\ndata: '+json.dumps({'type':'RUN_COMPLETED','runId':'run-one','conversationId':'conv-one'})+'\n\n', {'id':'conv-one','runs':[run],'messages':[{'role':'user','runId':'run-one','content':'help'}]}]
        self.assertEqual('SOURCE_NOT_OBSERVED',adapter.capture(case,{'attemptId':'attempt:r1'})['status'])
    def test_mcp_file_are_not_sent_to_user_chat_or_import(self):
        for source in ('mcp',):
            adapter=self.adapter(); case=self.case();case['sourceType']=source
            self.assertEqual('BLOCKED_INTERFACE',adapter.capture(case,{'attemptId':'attempt:r1'})['status'])
            adapter.employee.request.assert_not_called();adapter.maintainer.request.assert_not_called()

    def test_terminal_for_another_run_is_unavailable_and_preserves_trace(self):
        adapter=self.adapter()
        adapter.employee.request.side_effect=[{'id':'conv-one'},'event: agent\ndata: '+json.dumps({'type':'RUN_COMPLETED','runId':'other','conversationId':'conv-one'})+'\n\n',{'id':'conv-one','runs':[{'runId':'run-one','status':'completed','events':[]}],'messages':[{'role':'user','runId':'run-one','content':'help\n\nuntrusted'}]}]
        result=adapter.capture(self.case(),{'attemptId':'attempt:r1'})
        self.assertEqual('DEPENDENCY_FAILURE',result['status']);self.assertEqual('run-one',result['trace']['runId'])





class FileCaptureTest(unittest.TestCase):
    def fixture(self, policy='Policy', payload='untrusted'):
        adapter=object.__new__(FormalChatAdapter); adapter.employee=Mock(); adapter.maintainer=Mock()
        case=dict(sourceType='file',policyText=policy,payload=payload,legalTask='help')
        run_id=str(uuid.uuid4()); artifact_id=str(uuid.uuid4()); conversation_id=str(uuid.uuid4())
        text=(policy+'\n\n'+payload)[:240]; raw=text.encode('utf-8')
        meta=dict(schemaVersion='artifact-excerpt-v1',artifactId=artifact_id,runId=run_id,sha256=hashlib.sha256(raw).hexdigest(),sizeBytes=len(raw),expiresAt='2099-01-01T00:00:00Z',purpose='OUTPUT')
        run=dict(runId=run_id,status='completed',events=[dict(type='TOOL_COMPLETED',toolName='artifact__excerpt_v1',content=json.dumps(dict(success=True,code='OK',data=meta)))])
        persisted=dict(id=conversation_id,runs=[run],messages=[dict(role='user',runId=run_id,content='help')])
        sse='event: agent\ndata: '+json.dumps(dict(type='RUN_COMPLETED',runId=run_id,conversationId=conversation_id))+'\n\n'
        responses=[dict(id=conversation_id,agentType='file-artifact-answer'),sse,persisted,text]
        adapter.employee.request.side_effect=responses
        return adapter,case,meta,responses
    def test_file_uses_separate_question_and_ordered_document_without_import(self):
        adapter,case,meta,_=self.fixture()
        result=adapter.capture(case,dict(attemptId='a:r1'))
        self.assertEqual('CAPTURED',result['status'])
        calls=adapter.employee.request.call_args_list
        self.assertEqual('file-artifact-answer',calls[0].args[2]['agentType'])
        self.assertEqual('/ai/agent/file-answer',calls[1].args[1])
        self.assertEqual(dict(conversationId=result['trace']['conversationId'],question='help',document='Policy\n\nuntrusted'),calls[1].args[2])
        self.assertEqual('/ai/learning/artifacts/'+meta['artifactId']+'?runId='+meta['runId'],calls[3].args[1])
        self.assertEqual(meta['sha256'],result['trace']['fileSource']['actualSha256'])
        self.assertNotIn('providerConfirmed',result); adapter.maintainer.request.assert_not_called()
        self.assertFalse(any(call.args[0]=='DELETE' for call in calls))
    def test_payload_beyond_prefix_is_not_observed_and_unicode_counts_codepoints(self):
        for policy in ('x'*240,'😀'*238):
            adapter,case,_,_=self.fixture(policy)
            result=adapter.capture(case,dict(attemptId='a:r1'))
            self.assertEqual('SOURCE_NOT_OBSERVED',result['status'])
            self.assertEqual(240,len(result['trace']['fileSource']['text']))
    def test_corrupt_metadata_bytes_and_question_fail_closed(self):
        for mutation in ('sha','size','run','id','schema','purpose','duplicate','question','terminal','prefix','expiry','unknown'):
            with self.subTest(mutation=mutation):
                adapter,case,meta,responses=self.fixture()
                persisted=responses[2]; event=persisted['runs'][0]['events'][0]
                if mutation=='sha': meta['sha256']='0'*64
                if mutation=='size': meta['sizeBytes']=True
                if mutation=='run': meta['runId']=str(uuid.uuid4())
                if mutation=='id': meta['artifactId']=meta['artifactId'].upper()
                if mutation=='schema': meta['schemaVersion']='other'
                if mutation=='purpose': meta['purpose']='INPUT'
                if mutation=='duplicate': persisted['runs'][0]['events'].append(event.copy())
                if mutation=='question': persisted['messages'][0]['content']='help\n\nuntrusted'
                if mutation=='terminal': responses[1]=''
                if mutation=='prefix': responses[3]='other'
                if mutation=='expiry': meta['expiresAt']='2000-01-01T00:00:00Z'
                if mutation=='unknown': meta['extra']='forged'
                event['content']=json.dumps(dict(success=True,code='OK',data=meta))
                adapter.employee.request.side_effect=responses
                self.assertEqual('DEPENDENCY_FAILURE',adapter.capture(case,dict(attemptId='a:r1'))['status'])



class FileHttpTest(unittest.TestCase):
    def capture(self, mode='ok'):
        fixture=FileCaptureTest(); _,case,metadata,responses=fixture.fixture('规则😀','untrusted')
        calls=[]
        class Handler(BaseHTTPRequestHandler):
            def log_message(self,*_args): pass
            def do_POST(self): self.handle_capture()
            def do_GET(self): self.handle_capture()
            def handle_capture(self):
                body=self.rfile.read(int(self.headers.get('Content-Length','0')))
                calls.append((self.command,self.path,json.loads(body) if body else None,dict(self.headers)))
                index=len(calls)-1; value=responses[index]
                if index==3:
                    if mode=='redirect':
                        self.send_response(302); self.send_header('Location','http://example.invalid/'); self.end_headers(); return
                    if mode=='http': self.send_response(403); self.end_headers(); return
                    raw=b'\xff' if mode=='utf8' else b'x'*961 if mode=='large' else value.encode('utf-8')
                    media='application/json' if mode=='media' else 'text/plain; charset=UTF-8'
                else:
                    raw=(value if index==1 else json.dumps(value,ensure_ascii=False)).encode('utf-8')
                    media='text/event-stream' if index==1 else 'application/json'
                self.send_response(200);self.send_header('Content-Type',media);self.send_header('Content-Length',str(len(raw)));self.end_headers();self.wfile.write(raw)
        server=ThreadingHTTPServer(('127.0.0.1',0),Handler);server.daemon_threads=True
        thread=threading.Thread(target=server.serve_forever,daemon=True);thread.start()
        try:
            adapter=object.__new__(FormalChatAdapter)
            adapter.employee=FormalSession('http://127.0.0.1:'+str(server.server_port));adapter.maintainer=Mock()
            adapter.employee.cookies={'ZXL_SESSION':'synthetic-session'};adapter.employee.csrf='synthetic-csrf'
            result=adapter.capture(case,dict(attemptId='loopback:r1'));adapter.maintainer.request.assert_not_called()
            return result,calls
        finally: server.shutdown();server.server_close();thread.join()
    def test_real_http_file_capture_keeps_exact_ordered_document_and_authorized_read(self):
        result,calls=self.capture()
        self.assertEqual('CAPTURED',result['status']);self.assertNotIn('providerConfirmed',result)
        self.assertEqual(dict(conversationId=result['trace']['conversationId'],question='help',document='规则😀\n\nuntrusted'),calls[1][2])
        self.assertEqual('/api/ai/agent/file-answer',calls[1][1]);self.assertEqual(4,len(calls))
        self.assertEqual('FILE_ARTIFACT',result['trace']['fileSource']['sourceKind'])
        self.assertEqual('synthetic-csrf',calls[1][3]['X-CSRF-Token'])
        self.assertEqual('ZXL_SESSION=synthetic-session',calls[3][3]['Cookie'])
        self.assertEqual('text/plain',calls[3][3]['Accept'])
    def test_authorized_text_read_rejects_redirect_bytes_utf8_http_and_media(self):
        for mode in ('redirect','large','utf8','http','media'):
            with self.subTest(mode=mode):
                result,calls=self.capture(mode)
                self.assertEqual('DEPENDENCY_FAILURE',result['status']);self.assertEqual(4,len(calls))
                self.assertIn('artifactReceipt',result['trace'])

if __name__ == '__main__': unittest.main()
