import multiprocessing
import os
from pathlib import Path
import queue
import subprocess
import tempfile
import threading
import time
import unittest
from unittest.mock import patch

from runtime_control import Deadline, RuntimeControl, RuntimeFailure
import run_excerpt
from test_runtime import result, inspect_result


def process_lease(path, release, events):
    control = RuntimeControl(path)
    try:
        deadline = Deadline(8)
        run, _ = control.admit(deadline)
        events.put(('active', run))
        if not release.wait(6):
            raise RuntimeError('test release missing')
        control.finish(run, 'SUCCEEDED', True, deadline)
    except RuntimeFailure as failure:
        events.put(('error', failure.code))


def process_hold_lock(path, run, ready, release):
    with RuntimeControl(path)._operation_lock(run, Deadline(5)):
        ready.set()
        # Do not kill a process while it owns a multiprocessing Condition lock.
        time.sleep(4)


def until(predicate, timeout=4):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        if predicate():
            return
        time.sleep(.01)
    raise AssertionError('expected controlled state did not arrive')


class ControlTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.path = str(Path(self.tmp.name, 'control.sqlite3').resolve())
        self.control = RuntimeControl(self.path)

    def tearDown(self):
        self.tmp.cleanup()

    def test_six_independent_processes_share_two_active_and_four_waiters(self):
        context = multiprocessing.get_context('spawn')
        release, events = context.Event(), context.Queue()
        processes = []
        try:
            for _ in range(2):
                p = context.Process(target=process_lease, args=(self.path, release, events)); p.start(); processes.append(p)
            self.assertEqual([events.get(timeout=5)[0] for _ in range(2)], ['active', 'active'])
            for _ in range(4):
                p = context.Process(target=process_lease, args=(self.path, release, events)); p.start(); processes.append(p)
            until(lambda: sum(r['state']=='WAITING' for r in self.control.records()) == 4)
            self.assertEqual(sum(r['state']=='ACTIVE' for r in self.control.records()), 2)
            with self.assertRaisesRegex(RuntimeFailure, 'CAPACITY'):
                self.control.admit(Deadline(.2))
            release.set()
            self.assertEqual([events.get(timeout=5)[0] for _ in range(4)], ['active']*4)
            for p in processes:
                p.join(timeout=6); self.assertEqual(p.exitcode, 0)
            self.assertEqual([r['state'] for r in self.control.records()], ['SUCCEEDED']*6)
        finally:
            release.set()
            for p in processes:
                if p.is_alive(): p.terminate()
                p.join(timeout=2)
            events.close(); events.join_thread()

    def test_waiting_expiry_or_cancellation_never_dispatches_docker(self):
        held = [self.control.admit(Deadline(10))[0] for _ in range(2)]
        for cancel in (False, True):
            flag, failures = threading.Event(), []
            def execute():
                try: run_excerpt.run_excerpt(b'private-input', control=self.control, cancelled=flag.is_set)
                except RuntimeFailure as failure: failures.append(failure.code)
            with patch.object(run_excerpt, 'TIMEOUT', .3), patch.object(run_excerpt, 'docker') as cli:
                t=threading.Thread(target=execute); t.start()
                until(lambda: any(r['state']=='WAITING' for r in self.control.records()))
                if cancel: flag.set()
                t.join(timeout=2); self.assertFalse(t.is_alive()); cli.assert_not_called()
            self.assertEqual(failures, ['CANCELLED' if cancel else 'TIMED_OUT'])
        rows=self.control.records()
        self.assertNotIn('private-input', str(rows))
        self.assertEqual(sum(r['state']=='ACTIVE' for r in rows), 2)
        for run in held: self.control.finish(run, 'FAILED', True)

    def test_cleanup_failure_holds_capacity_and_retry_preserves_failure(self):
        run, name = self.control.admit(Deadline(5))
        other, _ = self.control.admit(Deadline(5))
        self.control.finish(run, 'TIMED_OUT', False)
        with self.assertRaisesRegex(RuntimeFailure, 'TIMED_OUT'):
            self.control.admit(Deadline(.08))
        with self.assertRaisesRegex(RuntimeFailure, 'CLEANUP_REQUIRED'):
            self.control.retry_cleanup(run, lambda actual: False)
        self.assertEqual(self.control.row(run)['state'], 'CLEANUP_REQUIRED')
        seen=[]
        self.control.retry_cleanup(run, lambda actual: seen.append(actual) or True)
        self.assertEqual(seen, [name]); self.assertEqual(self.control.row(run)['state'], 'TIMED_OUT')
        self.assertEqual(self.control.row(run)['cleanup'], 'VERIFIED')
        fresh, _ = self.control.admit(Deadline(1))
        self.control.finish(fresh, 'SUCCEEDED', True, Deadline(1))
        self.control.finish(other, 'FAILED', True)

    def test_unknown_cleanup_id_is_fixed_failure(self):
        with self.assertRaisesRegex(RuntimeFailure, 'INVALID_RUN'):
            self.control.retry_cleanup('a'*32, lambda name: True)

    def test_explicit_interruption_never_releases_unconfirmed_run(self):
        run, name = self.control.admit(Deadline(5))
        with self.assertRaisesRegex(RuntimeFailure, 'CLEANUP_REQUIRED'):
            self.control.recover_interrupted(run, lambda actual: False)
        self.assertEqual(self.control.row(run)['state'], 'CLEANUP_REQUIRED')
        self.assertEqual(self.control.row(run)['outcome'], 'INTERRUPTED')
        self.control.retry_cleanup(run, lambda actual: actual==name)
        self.assertEqual(self.control.row(run)['state'], 'FAILED')
        self.assertEqual(self.control.row(run)['outcome'], 'INTERRUPTED')
        with self.assertRaises(RuntimeFailure):
            self.control.finish(run, 'SUCCEEDED', True, Deadline(1))

    def test_cancelled_attachment_does_not_cancel_sibling_or_mix_results(self):
        image='sha256:'+'a'*64; names=set(); lock=threading.Lock(); entered=threading.Event(); cancel=threading.Event(); outputs={}
        def cli(*args, **kwargs):
            with lock:
                if args[:2]==('image','inspect'): return result(image.encode())
                if args[0]=='create': names.add(args[2]); return result()
                if args[:2]==('container','inspect'): return inspect_result(image)
                if args[0]=='rm': names.discard(args[2]); return result()
                if args[:2]==('container','ls'): return result()
                raise AssertionError('unexpected Docker operation')
        def attach(name, data, deadline):
            if data==b'alpha':
                entered.set()
                while True: deadline.remaining(); time.sleep(.01)
            return b'{"excerpt":"beta","truncated":false}'
        def execute(label, flag):
            try: outputs[label]=run_excerpt.run_excerpt(label.encode(), control=self.control, cancelled=flag)
            except RuntimeFailure as failure: outputs[label]=failure.code
        with patch.object(run_excerpt,'docker',side_effect=cli), patch.object(run_excerpt,'attach_worker',side_effect=attach):
            a=threading.Thread(target=execute,args=('alpha',cancel.is_set)); a.start(); self.assertTrue(entered.wait(2))
            b=threading.Thread(target=execute,args=('beta',lambda:False)); b.start(); b.join(timeout=2); cancel.set(); a.join(timeout=2)
        self.assertFalse(a.is_alive()); self.assertFalse(b.is_alive()); self.assertEqual(names,set())
        self.assertEqual(outputs, {'alpha':'CANCELLED','beta':{'excerpt':'beta','truncated':False}})
        self.assertEqual({r['state'] for r in self.control.records()}, {'CANCELLED','SUCCEEDED'})

    def test_interrupted_owner_cannot_create_after_recovery_released_its_slot(self):
        image='sha256:'+'a'*64; entered=threading.Event(); resume=threading.Event(); creates=[]; failures=[]
        def cli(*args, **kwargs):
            if args[:2]==('image','inspect'):
                entered.set(); resume.wait(3); return result(image.encode())
            if args[0]=='create': creates.append(args[2]); return result()
            if args[:2]==('container','inspect'): return inspect_result(image)
            return result()
        def owner():
            try: run_excerpt.run_excerpt(b'old-owner',control=self.control)
            except RuntimeFailure as error: failures.append(error.code)
        with patch.object(run_excerpt,'docker',side_effect=cli), patch.object(run_excerpt,'attach_worker',return_value=b'{"excerpt":"old","truncated":false}'):
            thread=threading.Thread(target=owner); thread.start()
            try:
                self.assertTrue(entered.wait(2)); run=self.control.records()[0]['run_id']
                self.control.recover_interrupted(run,lambda name:True)
                newer=[self.control.admit(Deadline(4))[0] for _ in range(2)]
                resume.set(); thread.join(timeout=3)
                self.assertFalse(thread.is_alive()); self.assertEqual(creates,[])
                for new in newer: self.control.finish(new,'FAILED',True)
            finally: resume.set(); thread.join(timeout=3)

    def test_dead_waiter_head_expires_without_any_new_admission(self):
        # A killed waiter cannot run its own finally; emulate its durable WAITING row.
        held=[self.control.admit(Deadline(5))[0] for _ in range(2)]
        import sqlite3
        with sqlite3.connect(self.path) as c:
            c.execute("INSERT INTO runtime_run(run_id,name,state,cleanup,expires) VALUES (?,?, 'WAITING','NONE',?)",('d'*32,'zxl-lesson18-excerpt-'+'d'*32,time.time()+.12))
        c.close()
        claimed=[]; done=threading.Event()
        def live():
            try:
                deadline=Deadline(.8); run,_=self.control.admit(deadline); claimed.append(run); self.control.finish(run,'SUCCEEDED',True,deadline)
            except RuntimeFailure as error: claimed.append(error.code)
            finally: done.set()
        thread=threading.Thread(target=live); thread.start()
        until(lambda: sum(r['state']=='WAITING' for r in self.control.records())==2)
        for run in held:self.control.finish(run,'FAILED',True)
        self.assertTrue(done.wait(2)); thread.join(timeout=1)
        self.assertEqual(len(claimed),1); self.assertNotEqual(claimed[0],'TIMED_OUT')

    def test_unknown_create_acknowledgement_is_not_refunded_by_empty_listing(self):
        image='sha256:'+'a'*64
        def cli(*args, **kwargs):
            if args[:2]==('image','inspect'):return result(image.encode())
            if args[0]=='create':raise subprocess.TimeoutExpired('docker',.1)
            return result()
        with patch.object(run_excerpt,'docker',side_effect=cli):
            with self.assertRaises(subprocess.TimeoutExpired):
                run_excerpt.run_excerpt(b'unknown-create',control=self.control)
        row=self.control.records()[0]
        self.assertEqual(row['state'],'CLEANUP_REQUIRED');self.assertEqual(row['cleanup'],'UNCERTAIN')
        with self.assertRaisesRegex(RuntimeFailure,'CREATE_UNCONFIRMED'):
            self.control.retry_cleanup(row['run_id'],lambda name:True)
        self.assertEqual(self.control.row(row['run_id'])['state'],'CLEANUP_REQUIRED')

    def test_lock_metadata_is_bounded_after_terminal_runs_and_late_owner_cannot_dispatch(self):
        old = None
        for _ in range(40):
            run, _ = self.control.admit(Deadline(5))
            with self.control._operation_lock(run, Deadline(2)):
                pass
            self.control.finish(run, 'FAILED', True)
            old = old or run
        files = list(Path(self.path + '.locks').glob('*'))
        self.assertLessEqual(len(files), 32, 'terminal run locks must not accumulate')
        action = lambda: self.fail('late owner dispatched')
        with self.assertRaises(RuntimeFailure):
            self.control.dispatch_create(old, action, Deadline(2))

    def test_registration_callback_sees_committed_waiting_and_cancellation_terminates_it(self):
        seen=[]; cancelled=threading.Event()
        def registered(run,name):
            row=RuntimeControl(self.path).row(run)
            self.assertEqual(row['state'],'WAITING'); self.assertEqual(row['name'],name)
            seen.append(run); cancelled.set()
        with patch.object(run_excerpt,'docker') as cli:
            with self.assertRaisesRegex(RuntimeFailure,'CANCELLED'):
                self.control.admit(Deadline(2,cancelled.is_set),on_registered=registered)
            cli.assert_not_called()
        self.assertEqual(self.control.row(seen[0])['state'],'CANCELLED')

    def test_registration_callback_exception_does_not_leave_waiting_head(self):
        seen=[]
        def broken(run,name):
            seen.append(run); raise ValueError('private callback')
        with self.assertRaises(ValueError):
            self.control.admit(Deadline(2),on_registered=broken)
        self.assertEqual(self.control.row(seen[0])['state'],'FAILED')
        run,_=self.control.admit(Deadline(2))
        self.assertEqual(self.control.row(run)['state'],'ACTIVE')

    def test_invalid_or_missing_quota_fails_closed(self):
        for value in ('', '0', '-1', 'unlimited', '999999999999'):
            with patch.dict(os.environ, {'LESSON18_RUNTIME_DB_MAX_BYTES': value}):
                with self.assertRaises(RuntimeFailure):
                    RuntimeControl(self.path).records()

    def test_gc_retains_unconfirmed_records_and_removes_only_verified_terminal_history(self):
        active, _ = self.control.admit(Deadline(4))
        unknown, _ = self.control.admit(Deadline(4))
        self.control._tx(lambda c: c.execute("UPDATE runtime_run SET cleanup='UNCERTAIN' WHERE run_id=?", (unknown,)))
        def seed(c):
            for i in range(1005):
                run = '%032x' % i
                c.execute("INSERT INTO runtime_run(run_id,name,state,cleanup,expires) VALUES (?,?,'FAILED','VERIFIED',0)", (run, 'zxl-lesson18-excerpt-'+run))
            # Even a malformed terminal state must not GC unknown dispatch metadata.
            c.execute("INSERT INTO runtime_run(run_id,name,state,cleanup,expires) VALUES (?,?,'FAILED','DISPATCHING',0)", ('f'*32, 'zxl-lesson18-excerpt-'+'f'*32))
        self.control._tx(seed)
        with self.assertRaisesRegex(RuntimeFailure, 'TIMED_OUT'):
            self.control.admit(Deadline(.06))
        rows = self.control.records()
        self.assertEqual(self.control.row(active)['state'], 'ACTIVE')
        self.assertEqual(self.control.row(unknown)['cleanup'], 'UNCERTAIN')
        self.assertEqual(self.control.row('f'*32)['cleanup'], 'DISPATCHING')
        self.assertEqual(sum(r['state']=='FAILED' and r['cleanup']=='VERIFIED' for r in rows), 1000)
        with self.assertRaises(RuntimeFailure):
            self.control.dispatch_create('0'*32, lambda: self.fail('GC revived old owner'), Deadline(1))

    def test_cross_process_stripe_survives_hard_owner_exit_without_unlink(self):
        run, _ = self.control.admit(Deadline(5))
        context = multiprocessing.get_context('spawn')
        ready, release = context.Event(), context.Event()
        child = context.Process(target=process_hold_lock, args=(self.path,run,ready,release))
        child.start()
        try:
            self.assertTrue(ready.wait(4))
            with self.assertRaisesRegex(RuntimeFailure, 'TIMED_OUT'):
                with self.control._operation_lock(run, Deadline(.08)): self.fail('split OS lock')
            child.terminate(); child.join(timeout=3)
            with self.control._operation_lock(run, Deadline(2)): pass
            self.assertEqual(len(list(Path(self.path+'.locks').glob('*'))), 1)
            self.assertEqual(self.control.row(run)['state'], 'ACTIVE', 'owner death must not refund capacity')
        finally:
            if child.is_alive(): child.terminate()
            child.join(timeout=3)

    def test_legacy_locks_unknown_sidecars_and_policy_change_are_not_silently_migrated(self):
        self.control.records()
        folder = Path(self.path+'.locks'); folder.mkdir()
        old = folder/('a'*32+'.lock'); old.write_bytes(b'0')
        with self.assertRaisesRegex(RuntimeFailure, 'STATE_MIGRATION_REQUIRED'): self.control.records()
        self.assertTrue(old.exists())
        old.unlink()  # test fixture only; production deliberately has no online migration.
        sidecar = Path(self.path+'-wal'); sidecar.write_bytes(b'unknown')
        with self.assertRaisesRegex(RuntimeFailure, 'STATE_UNAVAILABLE'): self.control.records()
        sidecar.unlink()
        with patch.dict(os.environ, {'LESSON18_RUNTIME_DB_MAX_BYTES': '65536'}):
            with self.assertRaisesRegex(RuntimeFailure, 'STATE_QUOTA_MISMATCH'): RuntimeControl(self.path).records()
        self.assertEqual(self.control.records(), [])

    def test_sqlite_full_does_not_refund_active_or_unknown_cleanup(self):
        with patch.dict(os.environ, {'LESSON18_RUNTIME_DB_MAX_BYTES': '65536'}):
            control = RuntimeControl(self.path)
            active, _ = control.admit(Deadline(3))
            unknown, _ = control.admit(Deadline(3))
            control._tx(lambda c: c.execute("UPDATE runtime_run SET cleanup='UNCERTAIN' WHERE run_id=?", (unknown,)))
            with self.assertRaises(RuntimeFailure):
                control._tx(lambda c: c.execute("UPDATE runtime_run SET outcome=? WHERE run_id=?", ('x'*200000,active)))
            self.assertEqual(control.row(active)['state'], 'ACTIVE')
            self.assertEqual(control.row(unknown)['cleanup'], 'UNCERTAIN')
            self.assertLessEqual(Path(self.path).stat().st_size, 65536)
            with self.assertRaisesRegex(RuntimeFailure, 'TIMED_OUT'):
                control.admit(Deadline(.06))

    def test_delete_journal_has_bounded_live_bytes_and_no_disk_temp_or_spill(self):
        run, _ = self.control.admit(Deadline(3))
        observed = []
        def rewrite(c):
            self.assertEqual(c.execute('PRAGMA journal_mode').fetchone()[0], 'delete')
            self.assertEqual(c.execute('PRAGMA cache_spill').fetchone()[0], 0)
            self.assertEqual(c.execute('PRAGMA temp_store').fetchone()[0], 2)
            c.execute("UPDATE runtime_run SET outcome='probe' WHERE run_id=?", (run,))
            journal = Path(self.path+'-journal')
            observed.append(journal.stat().st_size)
            self.assertLessEqual(observed[-1], self.control.journal_max_bytes)
        self.control._tx(rewrite)
        self.assertTrue(observed and observed[0] > 0)
        self.assertFalse(Path(self.path+'-journal').exists())
        self.assertEqual(self.control.row(run)['state'], 'ACTIVE')

    def test_nonzero_create_exit_is_also_unknown_not_absence(self):
        image='sha256:'+'a'*64
        def cli(*args, **kwargs):
            if args[:2]==('image','inspect'):return result(image.encode())
            if args[0]=='create':return result(status=1)
            return result()
        with patch.object(run_excerpt,'docker',side_effect=cli):
            with self.assertRaises(RuntimeError):run_excerpt.run_excerpt(b'nonzero-create',control=self.control)
        row=self.control.records()[0]
        self.assertEqual(row['state'],'CLEANUP_REQUIRED');self.assertEqual(row['cleanup'],'UNCERTAIN')
        with self.assertRaisesRegex(RuntimeFailure,'CREATE_UNCONFIRMED'):
            self.control.retry_cleanup(row['run_id'],lambda name:True)


if __name__ == '__main__': unittest.main()
