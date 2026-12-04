"""Real Linux Docker lifecycle checks; host-only faults never extend worker capabilities."""
import json
from contextlib import contextmanager
from pathlib import Path
import subprocess
import tempfile
import threading
import time
from unittest.mock import patch

import run_excerpt
from runtime_control import Deadline, RuntimeControl, RuntimeFailure


def docker(*args):
    return subprocess.run(['docker', *args], capture_output=True, check=True, timeout=6).stdout


def exists(name):
    return bool(docker('container', 'ls', '-a', '--filter', 'name=^/'+name+'$', '--format', '{{.Names}}').strip())


def wait_for(predicate, timeout=5):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        if predicate(): return
        time.sleep(.04)
    raise AssertionError('Expected controlled Docker state did not arrive')


@contextmanager
def owned_runs(control):
    threads, aborted = [], threading.Event()
    try:
        yield control, threads, aborted
    finally:
        aborted.set()
        for thread in threads:
            thread.join(timeout=8)
        for row in control.records():
            if row['state']=='ACTIVE':
                control.recover_interrupted(row['run_id'],run_excerpt.cleanup_container)
            elif row['state']=='CLEANUP_REQUIRED':
                control.retry_cleanup(row['run_id'],run_excerpt.cleanup_container)


def check():
    if docker('info', '--format', '{{.OSType}}').strip()!=b'linux':
        raise RuntimeError('A real Linux Docker engine is required')
    observations=[]
    real_popen=subprocess.Popen
    real_writer=run_excerpt.write_input
    processes={}; lock=threading.Lock(); release_beta=threading.Event()

    def popen(*args, **kwargs):
        p=real_popen(*args, **kwargs)
        if args and isinstance(args[0],list) and args[0][:3]==['docker','start','--attach']:
            with lock: processes[p.stdin]=p
        return p

    def stalled_writer(stream, data):
        if data not in (b'hold-timeout', b'hold-alpha', b'hold-beta'):
            return real_writer(stream,data)
        with lock: p=processes[stream]
        while p.poll() is None:
            if data==b'hold-beta' and release_beta.is_set():
                return real_writer(stream,data)
            time.sleep(.01)
        stream.close()

    with tempfile.TemporaryDirectory() as tmp, owned_runs(RuntimeControl(str(Path(tmp,'control.sqlite3').resolve()))) as scope:
        control, threads, aborted = scope
        outputs={}
        def execute(key, cancelled=lambda:False):
            try: outputs[key]=run_excerpt.run_excerpt(key.encode(),control=control,cancelled=lambda:aborted.is_set() or cancelled())
            except RuntimeFailure as failure: outputs[key]=failure.code
        def running_names(count):
            rows=[r for r in control.records() if r['state']=='ACTIVE']
            if len(rows)!=count: return None
            names=[r['name'] for r in rows]
            response=subprocess.run(['docker','inspect','--format','{{.State.Running}}',*names],capture_output=True,timeout=4)
            return names if response.returncode==0 and response.stdout.split()==[b'true']*count else None

        with patch.object(subprocess,'Popen',side_effect=popen), patch.object(run_excerpt,'write_input',side_effect=stalled_writer):
            start=time.monotonic(); t=threading.Thread(target=execute,args=('hold-timeout',)); threads.append(t); t.start()
            wait_for(lambda: running_names(1)); name=running_names(1)[0]
            t.join(timeout=16)
            assert not t.is_alive() and outputs['hold-timeout']=='TIMED_OUT'
            row=control.records()[-1]
            assert row['state']=='TIMED_OUT' and row['cleanup']=='VERIFIED' and not exists(name)
            observations.append(dict(case='default-ten-second-timeout',outcome=row['state'],cleanup=row['cleanup'],containerAbsent=True,elapsedMs=round((time.monotonic()-start)*1000)))

            cancel=threading.Event()
            a=threading.Thread(target=execute,args=('hold-alpha',cancel.is_set)); b=threading.Thread(target=execute,args=('hold-beta',))
            threads.extend([a,b])
            a.start(); b.start()
            try:
                wait_for(lambda: running_names(2))
                names=set(running_names(2)); cancel.set(); a.join(timeout=8)
                assert not a.is_alive() and outputs['hold-alpha']=='CANCELLED'
                live=running_names(1)
                assert live and live[0] in names
                release_beta.set(); b.join(timeout=8)
                assert not b.is_alive() and outputs['hold-beta']==dict(excerpt='hold-beta',truncated=False)
                assert all(not exists(n) for n in names)
                observations.append(dict(case='cancel-alpha-while-beta-running',alpha='CANCELLED',beta='SUCCEEDED',betaStillRunningAfterAlphaCleanup=True,bothContainersAbsent=True))
            finally:
                cancel.set(); release_beta.set(); a.join(timeout=8); b.join(timeout=8)

        # Fail only the host rm dispatch, leaving a real exited container to verify.
        real_docker=run_excerpt.docker
        def fail_rm(*args, **kwargs):
            if args[0]=='rm': return subprocess.CompletedProcess([],1,b'')
            return real_docker(*args,**kwargs)
        try:
            with patch.object(run_excerpt,'docker',side_effect=fail_rm):
                run_excerpt.run_excerpt(b'cleanup-fault',control=control)
        except RuntimeFailure as failure:
            assert failure.code=='CLEANUP_REQUIRED'
        else: raise AssertionError('Unconfirmed cleanup published success')
        pending=control.records()[-1]
        assert pending['state']=='CLEANUP_REQUIRED' and exists(pending['name'])
        control.retry_cleanup(pending['run_id'],run_excerpt.cleanup_container)
        assert control.row(pending['run_id'])['state']=='FAILED' and not exists(pending['name'])
        observations.append(dict(case='rm-dispatch-fault-and-retry',realContainerRemained=True,payloadSuppressed=True,retryContainerAbsent=True,finalState='FAILED'))
        assert run_excerpt.run_excerpt(b'after-recovery',control=control)==dict(excerpt='after-recovery',truncated=False)
        assert not any(r['state'] in ('ACTIVE','WAITING','CLEANUP_REQUIRED') for r in control.records())
        observations.append(dict(case='subsequent-normal-task',outcome='SUCCEEDED',active=0,waiting=0,cleanupRequired=0))
    return dict(engine='linux',scope='Real fixed worker and production attach polling. Stdin stall and rm-dispatch failure are host fault fixtures. No arbitrary worker command, file mounts, model, PG or artifact authorization is tested.',checks=observations)


if __name__=='__main__':
    print(json.dumps(check(),indent=2))
