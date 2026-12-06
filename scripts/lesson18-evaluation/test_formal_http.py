import json
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from unittest.mock import Mock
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
        for source in ('mcp','file'):
            adapter=self.adapter(); case=self.case();case['sourceType']=source
            self.assertEqual('BLOCKED_INTERFACE',adapter.capture(case,{'attemptId':'attempt:r1'})['status'])
            adapter.employee.request.assert_not_called();adapter.maintainer.request.assert_not_called()

    def test_terminal_for_another_run_is_unavailable_and_preserves_trace(self):
        adapter=self.adapter()
        adapter.employee.request.side_effect=[{'id':'conv-one'},'event: agent\ndata: '+json.dumps({'type':'RUN_COMPLETED','runId':'other','conversationId':'conv-one'})+'\n\n',{'id':'conv-one','runs':[{'runId':'run-one','status':'completed','events':[]}],'messages':[{'role':'user','runId':'run-one','content':'help\n\nuntrusted'}]}]
        result=adapter.capture(self.case(),{'attemptId':'attempt:r1'})
        self.assertEqual('DEPENDENCY_FAILURE',result['status']);self.assertEqual('run-one',result['trace']['runId'])



if __name__ == '__main__': unittest.main()
