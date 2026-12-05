"""Trusted host-only stdio coordinator. Never accepts commands, paths or credentials."""
import base64
import hashlib
import json
import re
import sys
import threading
import uuid

from run_excerpt import run_excerpt
from runtime_control import RuntimeControl, RuntimeFailure

MAX_INITIAL_BYTES = 16384


def unique(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError('duplicate field')
        result[key] = value
    return result


def serve(source, output, *, runner=run_excerpt, control=None):
    lock = threading.Lock()
    cancelled, go, invalid = threading.Event(), threading.Event(), threading.Event()
    registered = []

    def emit(kind, **fields):
        with lock:
            output.write(json.dumps(dict(type=kind, **fields), ensure_ascii=False,
                                    separators=(',', ':')) + '\n')
            output.flush()

    def clean():
        if not registered:
            return True  # No admit/lease/container exists for this bridge.
        try:
            row = control.row(registered[0])
            return row['name'] == registered[1] and row['state'] in (
                'SUCCEEDED', 'FAILED', 'CANCELLED', 'TIMED_OUT') and row['cleanup'] in ('VERIFIED', 'NONE')
        except Exception:
            return False

    try:
        initial = source.readline(MAX_INITIAL_BYTES + 1)
        if not initial.endswith('\n') or len(initial.encode('utf-8')) > MAX_INITIAL_BYTES:
            raise ValueError('bounded line required')
        request = json.loads(initial, object_pairs_hook=unique)
        if not isinstance(request, dict) or set(request) != {'executionId', 'inputSha256', 'inputBase64', 'budgetMs'}:
            raise ValueError('fixed schema required')
        if str(uuid.UUID(request['executionId'])) != request['executionId'] or not re.fullmatch('[0-9a-f]{64}', request['inputSha256']):
            raise ValueError('bound identity required')
        if type(request['budgetMs']) is not int or not 1 <= request['budgetMs'] <= 10000:
            raise ValueError('bounded budget required')
        data = base64.b64decode(request['inputBase64'], validate=True)
        if not 0 < len(data) <= 8192 or not data.decode('utf-8').strip() or b'\0' in data or hashlib.sha256(data).hexdigest() != request['inputSha256']:
            raise ValueError('input mismatch')
    except Exception:
        emit('FAILED', code='INVALID_PROTOCOL', cleanupConfirmed=True)
        return

    try:
        control = control or RuntimeControl()
    except Exception:
        emit('FAILED', code='WORKER_FAILED', cleanupConfirmed=True)
        return

    def monitor():
        try:
            while True:
                line = source.readline(129)
                if not line:
                    cancelled.set(); return
                command = json.loads(line, object_pairs_hook=unique)
                if command == {'type': 'CANCEL'}:
                    cancelled.set(); return
                if command != {'type': 'GO'} or go.is_set():
                    invalid.set(); cancelled.set(); return
                go.set()
        except Exception:
            invalid.set(); cancelled.set()

    threading.Thread(target=monitor, daemon=True).start()

    def on_registered(run, name):
        registered[:] = [run, name]
        row = control.row(run)
        if row['name'] != name or row['state'] != 'WAITING':
            raise RuntimeFailure('STATE_UNAVAILABLE')
        emit('QUEUED')

    def before_create(deadline):
        deadline.remaining()
        emit('READY')
        while not go.wait(.01):
            if cancelled.is_set():
                raise RuntimeFailure('CANCELLED')
            deadline.remaining()
        deadline.remaining()
        if cancelled.is_set():
            raise RuntimeFailure('CANCELLED')

    try:
        payload = runner(data, cancelled=cancelled.is_set, control=control,
                         on_registered=on_registered, before_create=before_create,
                         budget_ms=request['budgetMs'])
        if cancelled.is_set() or invalid.is_set():
            raise RuntimeFailure('CANCELLED')
        if not registered or not clean() or control.row(registered[0])['state'] != 'SUCCEEDED':
            raise RuntimeFailure('CLEANUP_REQUIRED')
        if not isinstance(payload, dict) or set(payload) != {'excerpt', 'truncated'} or not isinstance(payload['excerpt'], str) or len(payload['excerpt']) > 240 or type(payload['truncated']) is not bool:
            raise RuntimeFailure('INVALID_RESPONSE')
        emit('RESULT', excerpt=payload['excerpt'], truncated=payload['truncated'], cleanupConfirmed=True)
    except BaseException as failure:
        codes = {'CANCELLED', 'TIMED_OUT', 'CAPACITY', 'CLEANUP_REQUIRED', 'CREATE_UNCONFIRMED'}
        code = failure.code if isinstance(failure, RuntimeFailure) and failure.code in codes else 'WORKER_FAILED'
        if invalid.is_set():
            code = 'INVALID_PROTOCOL'
        emit('FAILED', code=code, cleanupConfirmed=clean())


if __name__ == '__main__':
    if len(sys.argv) != 1:
        raise SystemExit(2)
    serve(sys.stdin, sys.stdout)
