import base64
import hashlib
import io
import json
import os
import threading
import time
import tempfile
import subprocess
import sys
from pathlib import Path
import unittest
from unittest.mock import patch

import artifact_bridge
import run_excerpt
from runtime_control import Deadline, RuntimeControl, RuntimeFailure


class BridgeTest(unittest.TestCase):
    def test_protocol_rejects_extra_fields_before_runner(self):
        called = []
        request = self.request()
        request['command'] = 'ignored-is-not-allowed'
        output = io.StringIO()
        artifact_bridge.serve(io.StringIO(json.dumps(request) + '\n'), output,
                              runner=lambda *_a, **_k: called.append(True))
        self.assertEqual(called, [])
        self.assertEqual(json.loads(output.getvalue())['code'], 'INVALID_PROTOCOL')

    @staticmethod
    def request():
        text = b'fixture text'
        return dict(executionId='16ae48b9-033c-4670-a8b4-09d72058b543',
                    inputSha256=hashlib.sha256(text).hexdigest(),
                    inputBase64=base64.b64encode(text).decode(), budgetMs=1000)

    def test_ready_cannot_start_before_go_and_result_requires_control_cleanup(self):
        read_fd, write_fd = os.pipe()
        reader = os.fdopen(read_fd, 'r', encoding='utf-8')
        writer = os.fdopen(write_fd, 'w', encoding='utf-8')
        output = io.StringIO()
        started = threading.Event()

        class Control:
            def row(self, _run):
                return dict(state='SUCCEEDED' if started.is_set() else 'WAITING',
                            cleanup='VERIFIED' if started.is_set() else 'NONE', name='fixture')

        def runner(data, *, on_registered, before_create, **_kwargs):
            on_registered('a' * 32, 'fixture')
            before_create(Deadline(1))
            started.set()
            return dict(excerpt=data.decode(), truncated=False)

        thread = threading.Thread(target=artifact_bridge.serve,
                                  args=(reader, output), kwargs=dict(runner=runner, control=Control()))
        thread.start()
        writer.write(json.dumps(self.request()) + '\n'); writer.flush()
        for _ in range(100):
            if 'READY' in output.getvalue(): break
            time.sleep(.005)
        self.assertIn('QUEUED', output.getvalue())
        self.assertIn('READY', output.getvalue())
        self.assertFalse(started.is_set())
        writer.write('{"type":"GO"}\n'); writer.flush()
        thread.join(2)
        self.assertFalse(thread.is_alive())
        frames = [json.loads(line) for line in output.getvalue().splitlines()]
        self.assertEqual(frames[-1]['type'], 'RESULT')
        self.assertTrue(frames[-1]['cleanupConfirmed'])
        writer.close(); reader.close()

    def test_eof_during_ready_cancels_and_cannot_report_result(self):
        def runner(_data, *, before_create, **_kwargs):
            before_create(Deadline(1))
            self.fail('EOF must not authorize dispatch')
        output = io.StringIO()
        artifact_bridge.serve(io.StringIO(json.dumps(self.request()) + '\n'), output, runner=runner)
        self.assertNotIn('"type":"RESULT"', output.getvalue())
        self.assertIn('CANCELLED', output.getvalue())

    def test_actual_control_registration_precedes_lease_and_host_gate_precedes_all_docker(self):
        with tempfile.TemporaryDirectory() as directory:
            control = RuntimeControl(Path(directory, 'control.sqlite3'))
            phases, registered = [], []
            def on_registered(run, _name):
                registered.append(run)
                phases.append(control.row(run)['state'])
            def before_create(_deadline):
                phases.append(control.row(registered[0])['state'])
                raise RuntimeFailure('CANCELLED')
            with patch.object(run_excerpt, 'docker') as docker:
                with self.assertRaisesRegex(RuntimeFailure, 'CANCELLED'):
                    run_excerpt.run_excerpt(b'fixture', control=control,
                                           on_registered=on_registered, before_create=before_create)
                docker.assert_not_called()
            self.assertEqual(phases, ['WAITING', 'ACTIVE'])
            self.assertEqual(control.row(registered[0])['state'], 'CANCELLED')
            self.assertEqual(control.row(registered[0])['cleanup'], 'VERIFIED')

    def test_success_payload_without_verified_control_cleanup_is_suppressed(self):
        class Control:
            def row(self, _run):
                return dict(state='WAITING', cleanup='NONE', name='fixture')
        def runner(_data, *, on_registered, **_kwargs):
            on_registered('a' * 32, 'fixture')
            return dict(excerpt='fixture', truncated=False)
        output = io.StringIO()
        artifact_bridge.serve(io.StringIO(json.dumps(self.request()) + '\n'), output,
                              runner=runner, control=Control())
        frames = [json.loads(line) for line in output.getvalue().splitlines()]
        self.assertEqual(frames[-1]['type'], 'FAILED')
        self.assertFalse(frames[-1]['cleanupConfirmed'])

    def test_subprocess_result_does_not_wait_for_owner_stdin_eof(self):
        program = '''import sys
import artifact_bridge
from runtime_control import Deadline
done = False
class Control:
 def row(self, run):
  return dict(name='fixture',state='SUCCEEDED' if done else 'WAITING',cleanup='VERIFIED' if done else 'NONE')
def runner(data, *, on_registered, before_create, **kwargs):
 global done
 on_registered('a'*32, 'fixture')
 before_create(Deadline(1))
 done = True
 return dict(excerpt=data.decode(),truncated=False)
artifact_bridge.serve(sys.stdin,sys.stdout,runner=runner,control=Control())
'''
        process = subprocess.Popen([sys.executable, '-B', '-c', program], stdin=subprocess.PIPE,
                                   stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True,
                                   cwd=Path(__file__).resolve().parent)
        try:
            process.stdin.write(json.dumps(self.request()) + '\n'); process.stdin.flush()
            self.assertEqual(json.loads(process.stdout.readline())['type'], 'QUEUED')
            self.assertEqual(json.loads(process.stdout.readline())['type'], 'READY')
            process.stdin.write('{"type":"GO"}\n'); process.stdin.flush()
            self.assertEqual(json.loads(process.stdout.readline())['type'], 'RESULT')
            self.assertEqual(process.wait(timeout=3), 0)
        finally:
            if process.poll() is None: process.kill(); process.wait()
            process.stdin.close(); process.stdout.close(); process.stderr.close()


if __name__ == '__main__':
    unittest.main()
