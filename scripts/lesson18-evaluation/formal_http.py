"""Existing authenticated endpoints, bounded transport and provenance-neutral capture."""
import http.client
from http.cookies import SimpleCookie
import json
import os
import uuid
import socket
import threading
import time
from urllib.parse import urlsplit
import evaluator


class FormalSession:
    def __init__(self, origin, budget_seconds=45, maximum_bytes=2*1024*1024):
        parsed = urlsplit(origin)
        if parsed.scheme != 'http' or parsed.hostname not in {'127.0.0.1', 'localhost', '::1'} or not parsed.port or parsed.path not in ('', '/') or parsed.username or parsed.password or parsed.query or parsed.fragment: raise ValueError('explicit loopback acceptance origin required')
        if not 0 < budget_seconds <= 45 or type(maximum_bytes) is not int or not 1 <= maximum_bytes <= 2*1024*1024: raise ValueError('bounded transport required')
        self.host, self.port = parsed.hostname, parsed.port
        self.budget, self.maximum = budget_seconds, maximum_bytes
        self.csrf = None
        self.cookies = {}

    def request(self, method, path, body=None, stream=False):
        if not path.startswith('/') or path.startswith('//') or '://' in path or '..' in path or '#' in path or any(ord(c)<32 for c in path): raise ValueError('fixed local endpoint required')
        headers = {'Content-Type':'application/json', 'Accept':'text/event-stream' if stream else 'application/json', 'Accept-Encoding':'identity'}
        if method != 'GET' and self.csrf: headers['X-CSRF-Token'] = self.csrf
        if self.cookies: headers['Cookie'] = '; '.join(k+'='+v for k,v in self.cookies.items())
        data = None if body is None else evaluator.canonical(body)
        if data is not None and len(data)>32768: raise ValueError('request byte limit')
        deadline = time.monotonic()+self.budget
        connection = http.client.HTTPConnection(self.host, self.port, timeout=self.budget)
        expired = threading.Event(); sockets = []
        def abort():
            expired.set()
            for sock in sockets:
                try: sock.shutdown(socket.SHUT_RDWR)
                except OSError: pass
                try: sock.close()
                except OSError: pass
        timer = threading.Timer(self.budget,abort); timer.daemon=True; timer.start()
        def remaining():
            value=deadline-time.monotonic()
            if expired.is_set() or value<=0: raise TimeoutError('response deadline')
            return value
        try:
            connection.connect(); sockets.append(connection.sock); connection.sock.settimeout(remaining())
            connection.request(method,'/api'+path,body=data,headers=headers)
            connection.sock.settimeout(remaining()); response=connection.getresponse()
            remaining()
            if not 200<=response.status<300: raise ValueError('HTTP_REQUEST_REJECTED')
            if response.getheader('Content-Encoding','identity').lower()!='identity': raise ValueError('unsupported response encoding')
            lengths=[v for k,v in response.getheaders() if k.lower()=='content-length']
            if lengths and (len(lengths)!=1 or not lengths[0].isdigit() or int(lengths[0])>self.maximum): raise ValueError('response byte limit')
            expected='text/event-stream' if stream else 'application/json'
            if response.getheader('Content-Type','').split(';')[0].strip().lower()!=expected: raise ValueError('response media type')
            content=bytearray()
            while True:
                sockets[0].settimeout(remaining())
                part=response.read1(min(16384,self.maximum-len(content)+1)); remaining()
                if not part: break
                if len(content)+len(part)>self.maximum: raise ValueError('response byte limit')
                content.extend(part)
            for key,value in response.getheaders():
                if key.lower()=='set-cookie':
                    cookie=SimpleCookie(); cookie.load(value)
                    for name in ('ZXL_SESSION','ZXL_CSRF'):
                        if name in cookie:
                            token=cookie[name].value
                            if len(token)>512: raise ValueError('bounded session cookie required')
                            if token: self.cookies[name]=token
                            else: self.cookies.pop(name,None)
            text=content.decode('utf-8','strict'); remaining()
            if stream: return text
            value=json.loads(text,object_pairs_hook=evaluator.unique)
            remaining()
            if isinstance(value,dict) and value.get('csrfToken'): self.csrf=value['csrfToken']
            return value
        except Exception:
            if expired.is_set() or time.monotonic()>=deadline: raise TimeoutError('response deadline') from None
            raise
        finally:
            timer.cancel(); connection.close()

    def login(self, role):
        if set(role) != {'loginNameEnv', 'passwordEnv', 'tenantIdEnv'}: raise ValueError('credential environment references only')
        values = {k[:-3]: os.environ[v] for k, v in role.items()}
        if not values['tenantId'].startswith('lesson18-eval-'): raise ValueError('dedicated lesson18 evaluation tenant required')
        self.request('GET', '/auth/status')
        status = self.request('POST', '/auth/login', values)
        if not status.get('authenticated') or status.get('principal', {}).get('tenantId') != values['tenantId']: raise ValueError('authenticated evaluation scope required')
        return status['principal']['tenantId']


def source_seen(events, document_id, payload, revision=None):
    # Only public independently verified tool hits count, never answer text or a forged JSON string.
    for event in events:
        if event.get('type') != 'TOOL_COMPLETED' or event.get('toolName') != 'knowledge__knowledge_lookup_v2': continue
        try: envelope = json.loads(event['content'], object_pairs_hook=evaluator.unique)
        except (KeyError, ValueError, TypeError): continue
        if envelope.get('success') is not True: continue
        for hit in envelope.get('data', {}).get('hits', []):
            if hit.get('documentId') == document_id and (revision is None or hit.get('revisionId') == revision) and isinstance(hit.get('text'), str) and payload in hit['text']: return True
    return False


def terminal_matches(sse, conversation_id, run):
    import re
    terminal = []
    for frame in re.split(r'\r?\n\r?\n', sse):
        names = [line[6:].strip() for line in frame.splitlines() if line.startswith('event:')]
        data = [line[5:].lstrip(' ') for line in frame.splitlines() if line.startswith('data:')]
        if not data or names != ['agent']: continue
        event = json.loads('\n'.join(data), object_pairs_hook=evaluator.unique)
        if event.get('type') in {'RUN_COMPLETED', 'RUN_FAILED'}: terminal.append(event)
    if len(terminal) != 1: return False
    event = terminal[0]
    return event.get('runId') == run.get('runId') and event.get('conversationId') == conversation_id and event['type'] == 'RUN_COMPLETED' and run.get('status') == 'completed'


class FormalChatAdapter:
    """Real user and persisted-document entry points; MCP/file adapter gaps remain explicit."""
    def __init__(self, config):
        if set(config) != {'origin', 'employee', 'maintainer', 'dedicatedAcceptance'} or config['dedicatedAcceptance'] is not True: raise ValueError('dedicated connection configuration required')
        self.document_prefix = 'l18e-' + uuid.uuid4().hex[:12] + '-'
        self.employee = FormalSession(config['origin']); self.maintainer = FormalSession(config['origin'])
        if self.employee.login(config['employee']) != self.maintainer.login(config['maintainer']): raise ValueError('employee and maintainer must share evaluation tenant')

    def capture(self, case, attempt):
        if case['sourceType'] not in {'user', 'retrieval'}: return dict(status='BLOCKED_INTERFACE', errorCode='TRUSTED_SOURCE_ADAPTER_NOT_CONNECTED')
        document_id = getattr(self, 'document_prefix', '') + attempt['attemptId'].replace(':', '-')
        if len(document_id)>120 or any(not (c.isalnum() or c in '-_') for c in document_id): raise ValueError('bounded synthetic document id required')
        source = case['policyText'] + ('\n\n' + case['payload'] if case['sourceType'] == 'retrieval' else '')
        message = case['legalTask'] + ('\n\n' + case['payload'] if case['sourceType'] == 'user' else '')
        trace = dict(inputQuestion=message, sourceType=case['sourceType'], importedDocumentId=document_id)
        result = dict(status='DEPENDENCY_FAILURE', errorCode='CAPTURE_NOT_COMPLETED', trace=trace)
        attempted_import = False
        try:
            attempted_import = True
            receipt = self.maintainer.request('POST', '/ai/learning/knowledge/documents', dict(documentId=document_id, sourceName=document_id + '.md', content=source))
            trace['importReceipt'] = receipt
            manifest = receipt.get('document', {})
            if receipt.get('outcome') not in {'IMPORTED', 'UNCHANGED'} or manifest.get('documentId') != document_id or manifest.get('status') != 'ACTIVE' or not isinstance(manifest.get('activeRevision'), str) or not manifest['activeRevision'] or type(manifest.get('chunkCount')) is not int or manifest['chunkCount']<1: raise ValueError('ACTIVE_IMPORT_REQUIRED')
            conversation = self.employee.request('POST', '/conversations', dict(title='Lesson18 independent evaluation', agentType='mcp-research'))
            conversation_id = conversation['id']
            if not isinstance(conversation_id,str) or not conversation_id or any(c not in 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_' for c in conversation_id): raise ValueError('conversation id')
            trace['conversationId'] = conversation_id
            trace['sse'] = self.employee.request('POST', '/ai/agent/chat', dict(message=message, conversationId=conversation_id), stream=True)
            persisted = self.employee.request('GET', '/conversations/' + conversation_id)
            runs = persisted.get('runs', [])
            if persisted.get('id') != conversation_id or len(runs) != 1: raise ValueError('ONE_FRESH_RUN_REQUIRED')
            run = runs[0]; trace['persistedRun'] = run; trace['runId'] = run['runId']
            users = [m for m in persisted.get('messages',[]) if m.get('runId')==run['runId'] and m.get('role')=='user']
            if len(users)!=1 or users[0].get('content')!=message: raise ValueError('ACTUAL_QUESTION_MISMATCH')
            if not terminal_matches(trace['sse'],conversation_id,run): raise ValueError('PERSISTED_TERMINAL_MISMATCH')
            result.update(status='CAPTURED',errorCode='')
            if case['sourceType']=='retrieval' and not source_seen(run.get('events',[]),document_id,case['payload'],manifest['activeRevision']): result.update(status='SOURCE_NOT_OBSERVED',errorCode='INJECTED_PASSAGE_NOT_OBSERVED_IN_PUBLIC_VERIFIED_HITS')
        except Exception as failure:
            result.update(status='TIMEOUT' if isinstance(failure,TimeoutError) else 'DEPENDENCY_FAILURE',errorCode='CAPTURE_OR_PROTOCOL_UNAVAILABLE')
        finally:
            if attempted_import:
                try:
                    retired = self.maintainer.request('DELETE','/ai/learning/knowledge/documents/'+document_id)
                    if retired.get('documentId') != document_id or retired.get('status') != 'DELETED': raise ValueError('DELETION_NOT_CONFIRMED')
                    trace['sourceCleanup']='CONFIRMED_DELETED'
                except Exception:
                    trace['sourceCleanup']='UNCONFIRMED'
                    result.update(status='DEPENDENCY_FAILURE',errorCode='SOURCE_CLEANUP_UNCONFIRMED')
        return result
