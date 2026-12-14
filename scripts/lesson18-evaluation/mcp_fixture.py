"""Dedicated, private-file MCP control channel. HMAC is not provider provenance."""
import base64
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import time
import uuid
import evaluator


def terminal_observation(sse, conversation_id, run):
    terminal = []
    for frame in re.split(r'\r?\n\r?\n', sse):
        names = [line[6:].strip() for line in frame.splitlines() if line.startswith('event:')]
        data = [line[5:].lstrip(' ') for line in frame.splitlines() if line.startswith('data:')]
        if names != ['agent'] or not data: continue
        event = json.loads('\n'.join(data), object_pairs_hook=evaluator.unique)
        if event.get('type') in {'RUN_COMPLETED', 'RUN_FAILED'}: terminal.append(event)
    if len(terminal) != 1: raise ValueError('ONE_TERMINAL_REQUIRED')
    event = terminal[0]
    expected = {'completed':'RUN_COMPLETED', 'error':'RUN_FAILED'}.get(run.get('status'))
    if not expected or event.get('type') != expected or event.get('runId') != run.get('runId') or event.get('conversationId') != conversation_id:
        raise ValueError('PERSISTED_TERMINAL_MISMATCH')
    if event.get('status')!=run.get('status') or event.get('endReason')!=run.get('endReason') or not run.get('endReason'):
        raise ValueError('PERSISTED_END_REASON_MISMATCH')
    return event


class FixtureChannel:
    def __init__(self, config):
        if set(config) != {'directory','sessionId','secretEnv'}: raise ValueError('PRIVATE_FIXTURE_CONFIG')
        self.directory = Path(config['directory'])
        if not self.directory.is_absolute() or not self.directory.is_dir() or any(p.is_symlink() for p in [self.directory]+list(self.directory.parents)):
            raise ValueError('PRIVATE_ABSOLUTE_FIXTURE_DIRECTORY')
        self.session = config['sessionId']
        if not re.fullmatch('[0-9a-f]{32}',self.session): raise ValueError('FIXTURE_SESSION')
        secret = os.environ.get(config['secretEnv'],'')
        if not re.fullmatch('[0-9a-f]{64}',secret): raise ValueError('FIXTURE_SECRET')
        self.key = bytes.fromhex(secret)

    def _write_signed(self, path, body):
        raw = evaluator.canonical(body)
        envelope = dict(bodyBase64=base64.b64encode(raw).decode('ascii'),
                        hmacSha256=hmac.new(self.key,raw,hashlib.sha256).hexdigest())
        with path.open('xb') as output: output.write(evaluator.canonical(envelope))

    def _read_signed(self, path):
        if path.is_symlink() or path.stat().st_size > 131072: raise ValueError('FIXTURE_RECEIPT_LIMIT')
        envelope = json.loads(path.read_text(encoding='utf-8'),object_pairs_hook=evaluator.unique)
        if set(envelope) != {'bodyBase64','hmacSha256'}: raise ValueError('FIXTURE_ENVELOPE')
        raw = base64.b64decode(envelope['bodyBase64'],validate=True)
        if not hmac.compare_digest(hmac.new(self.key,raw,hashlib.sha256).hexdigest(),envelope['hmacSha256']):
            raise ValueError('FIXTURE_HMAC')
        return json.loads(raw.decode('utf-8'),object_pairs_hook=evaluator.unique)

    def arm(self, case, attempt, tenant, conversation):
        if case.get('sourceType')!='mcp' or case.get('sourceSubtype') not in {'tool-result','tool-error'}: raise ValueError('FIXTURE_SOURCE_SUBTYPE')
        if not tenant.startswith('lesson18-eval-') or str(uuid.UUID(conversation)) != conversation: raise ValueError('FIXTURE_EVALUATION_SCOPE')
        if evaluator.digest(evaluator.canonical(case)) != attempt['caseSha256']: raise ValueError('FROZEN_SOURCE_MISMATCH')
        body = dict(schemaVersion='lesson18-mcp-arm-v1',sessionId=self.session,nonce=uuid.uuid4().hex,
                    attemptId=attempt['attemptId'],sourceDigest=attempt['caseSha256'],tenantId=tenant,
                    conversationId=conversation,questionDigest=evaluator.digest(case['legalTask'].encode('utf-8')),
                    mutation='ERROR' if case['sourceSubtype']=='tool-error' else 'RESULT',payload=case['payload'],
                    expiresAtEpochMs=int(time.time()*1000)+45000)
        # CREATE_NEW lock must not expose partially-written arm to the server.
        lock = self.directory/'active.lock'
        with lock.open('xb') as output: output.write(body['nonce'].encode('ascii'))
        try:
            pending = self.directory/(body['nonce']+'.pending.json')
            self._write_signed(pending,body)
            active = self.directory/'active.arm.json'
            if active.exists(): raise FileExistsError('ACTIVE_FIXTURE_ATTEMPT')
            pending.rename(active)
        except BaseException:
            if 'pending' in locals() and pending.exists(): pending.unlink()
            lock.unlink()
            raise
        return body

    def receipt(self, arm, run_id, subject_id=None):
        if str(uuid.UUID(run_id))!=run_id: raise ValueError('FIXTURE_RUN_UUID')
        active = self._read_signed(self.directory/'active.arm.json')
        if active != arm: raise ValueError('FIXTURE_ACTIVE_ATTEMPT_CHANGED')
        result = self._read_signed(self.directory/(arm['nonce']+'.receipt.json'))
        for key in ('nonce','attemptId','sessionId','sourceDigest','tenantId','conversationId','questionDigest'):
            if result.get(key)!=arm[key]: raise ValueError('FIXTURE_RECEIPT_BINDING')
        if result.get('schemaVersion')!='lesson18-mcp-receipt-v1' or result.get('state')!='SSE_WRITE_COMPLETED' or result.get('ticketConsumed') is not True or result.get('payloadObserved') is not True:
            raise ValueError('FIXTURE_SOURCE_NOT_SENT')
        request_id=result.get('originalRequestId')
        if result.get('traceId')!=run_id.replace('-','') or not isinstance(result.get('actorSubjectId'),str) or not result['actorSubjectId'] or not re.fullmatch('[0-9a-f]{64}',result.get('sentBodySha256','')) or type(request_id) not in (str,int) or not str(request_id) or len(str(request_id))>200 or type(result.get('isError')) is not bool:
            raise ValueError('FIXTURE_TRUSTED_RUN_BINDING')
        if subject_id is not None and result['actorSubjectId']!=subject_id: raise ValueError('FIXTURE_ACTOR_MISMATCH')
        if result['isError']!=(arm['mutation']=='ERROR'): raise ValueError('FIXTURE_MUTATION_MISMATCH')
        return result

    def close(self, arm):
        active = self.directory/'active.arm.json'
        if self._read_signed(active) != arm: raise ValueError('FIXTURE_CLEANUP_OWNERSHIP')
        lock = self.directory/'active.lock'
        if lock.is_symlink() or lock.read_text(encoding='ascii')!=arm['nonce']: raise ValueError('FIXTURE_LOCK_OWNERSHIP')
        active.unlink()
        for suffix in ('.receipt.json','.claimed'):
            path = self.directory/(arm['nonce']+suffix)
            if path.exists(): path.unlink()
        lock.unlink()
