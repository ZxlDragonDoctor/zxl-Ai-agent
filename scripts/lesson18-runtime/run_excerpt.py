"""Run the fixed lesson worker in Docker. The host only transports text."""

import json
import re
import subprocess
import sys
import threading
import signal

from excerpt import EXCERPT_LIMIT, INPUT_LIMIT
from runtime_control import Deadline, RuntimeControl, RuntimeFailure

IMAGE = "zxl-lesson18-excerpt:local"
TIMEOUT = 10
OUTPUT_LIMIT = 2048
WORKER_ENTRYPOINT = ["python", "-I", "-B", "/worker/excerpt.py"]


def docker(*arguments, timeout=TIMEOUT):
    return subprocess.run(
        ["docker", *arguments], stdin=subprocess.DEVNULL, capture_output=True, timeout=timeout, check=False,
    )

def verify_container(name, image_id, deadline=None):
    inspected = docker("container", "inspect", name, timeout=deadline.remaining() if deadline else TIMEOUT)
    if inspected.returncode:
        raise RuntimeError("The worker configuration could not be verified.")
    containers = json.loads(inspected.stdout)
    if not isinstance(containers, list) or len(containers) != 1 or not isinstance(containers[0], dict):
        raise RuntimeError("The worker configuration could not be verified.")
    container = containers[0]
    host = container.get("HostConfig")
    config = container.get("Config")
    if not isinstance(host, dict) or not isinstance(config, dict):
        raise RuntimeError("The worker configuration could not be verified.")
    expected = {
        "NetworkMode": "none", "ReadonlyRootfs": True, "Privileged": False,
        "CapDrop": ["ALL"], "Memory": 134217728, "MemorySwap": 134217728,
        "NanoCpus": 1000000000, "PidsLimit": 32,
    }
    if (container.get("Image") != image_id or container.get("Mounts") != []
            or config.get("User") != "65534:65534" or config.get("Entrypoint") != WORKER_ENTRYPOINT
            or config.get("Cmd") not in (None, [])
            or any(host.get(key) != value for key, value in expected.items())
            or host.get("CapAdd") not in (None, [])
            or host.get("SecurityOpt") not in (["no-new-privileges"], ["no-new-privileges:true"])
            or host.get("LogConfig") != {"Type": "none", "Config": {}} and host.get("LogConfig") != {"Type": "none"}):
        raise RuntimeError("The worker configuration did not match the isolation policy.")


def write_input(stream, data):
    """Fixed transport writer; a host-only seam for stalled-stdin fault checks."""
    try:
        with stream:
            stream.write(data)
    except OSError:
        pass


def attach_worker(name, data, deadline=None):
    deadline = deadline or Deadline(TIMEOUT)
    command = ["docker", "start", "--attach", "--interactive", name]
    start=lambda:subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    process = deadline.start_transport(start) if hasattr(deadline,'start_transport') else start()
    output = bytearray()

    def read_output():
        output.extend(process.stdout.read(OUTPUT_LIMIT + 1))
        if len(output) > OUTPUT_LIMIT and process.poll() is None:
            process.kill()

    sender = threading.Thread(target=write_input, args=(process.stdin, data), daemon=True)
    receiver = threading.Thread(target=read_output, daemon=True)
    sender.start(); receiver.start()
    try:
        while process.poll() is None:
            remaining = deadline.remaining()
            try:
                process.wait(timeout=min(.05, remaining))
            except subprocess.TimeoutExpired:
                pass
        status = process.returncode
    finally:
        maintenance = deadline.maintenance()
        try:
            if process.poll() is None:
                process.kill()
            process.wait(timeout=min(1, maintenance.remaining()))
            sender.join(timeout=min(1, maintenance.remaining()))
            receiver.join(timeout=min(1, maintenance.remaining()))
            if sender.is_alive() or receiver.is_alive():
                raise RuntimeFailure('TRANSPORT_STOP_UNCONFIRMED')
        except subprocess.TimeoutExpired:
            raise RuntimeFailure('TRANSPORT_STOP_UNCONFIRMED') from None
        finally:
            # Do not take a pipe lock held by a stuck I/O thread on an error path.
            if not sender.is_alive() and process.stdin and not process.stdin.closed:
                process.stdin.close()
            if not receiver.is_alive():
                process.stdout.close()
    deadline.remaining()
    if status or len(output) > OUTPUT_LIMIT:
        raise RuntimeFailure('INVALID_RESPONSE')
    return bytes(output)


def cleanup_container(name, maintenance=None):
    # A CLI exit/kill or rm acknowledgement alone does not prove container absence.
    maintenance = maintenance or Deadline(5)
    try:
        docker("rm", "--force", name, timeout=maintenance.remaining())
        listed = docker("container", "ls", "-a", "--filter", "name=^/"+name+"$", "--format", "{{.Names}}", timeout=maintenance.remaining())
        return listed.returncode == 0 and not listed.stdout.strip()
    except (OSError, subprocess.TimeoutExpired, RuntimeFailure):
        return False


def run_excerpt(data, *, cancelled=lambda: False, control=None, on_registered=None,
                before_create=None, budget_ms=None):
    if len(data) > INPUT_LIMIT or not data.decode("utf-8").strip():
        raise ValueError("A nonempty UTF-8 input of at most 8192 bytes is required.")
    if budget_ms is not None and (type(budget_ms) is not int or not 1 <= budget_ms <= 10000):
        raise ValueError("A bounded execution budget is required.")
    deadline = Deadline(TIMEOUT if budget_ms is None else budget_ms / 1000, cancelled)
    control = control or RuntimeControl()
    run, name = control.admit(deadline, on_registered=on_registered) if on_registered is not None else control.admit(deadline)
    creation_attempted = False
    payload, failure, outcome = None, None, 'FAILED'
    try:
        if before_create is not None:
            before_create(deadline)
        deadline.remaining()
        inspected = docker("image", "inspect", "--format", "{{.Id}}", IMAGE, timeout=deadline.remaining())
        deadline.remaining()
        image_id = inspected.stdout.decode("ascii").strip()
        if inspected.returncode or not re.fullmatch(r"sha256:[0-9a-f]{64}", image_id):
            raise RuntimeFailure('IMAGE_UNAVAILABLE')
        def create():
            nonlocal creation_attempted
            creation_attempted = True
            return docker(
            "create", "--name", name, "--pull", "never", "--interactive",
            "--network", "none", "--read-only", "--cap-drop", "ALL",
            "--security-opt", "no-new-privileges", "--user", "65534:65534",
            "--memory", "128m", "--memory-swap", "128m", "--cpus", "1",
            "--pids-limit", "32", "--log-driver", "none", image_id, timeout=deadline.remaining(),
            )
        created=control.dispatch_create(run,create,deadline)
        deadline.remaining()
        if created.returncode:
            raise RuntimeError("The restricted worker could not be created.")
        verify_container(name, image_id, deadline)
        deadline.remaining()
        deadline.start_transport=lambda action:control.dispatch_start(run,action,deadline)
        def unique(pairs):
            value = {}
            for key, item in pairs:
                if key in value:
                    raise RuntimeFailure('INVALID_RESPONSE')
                value[key] = item
            return value
        payload = json.loads(attach_worker(name, data, deadline), object_pairs_hook=unique)
        deadline.remaining()
        if (not isinstance(payload, dict) or set(payload) != {"excerpt", "truncated"}
                or not isinstance(payload["excerpt"], str) or len(payload["excerpt"]) > EXCERPT_LIMIT
                or type(payload["truncated"]) is not bool):
            raise RuntimeError("The worker returned an invalid response.")
        outcome = 'SUCCEEDED'
    except BaseException as error:
        failure = error
        outcome = error.code if isinstance(error, RuntimeFailure) else 'TIMED_OUT' if isinstance(error, subprocess.TimeoutExpired) else 'FAILED'
    cleaned = not creation_attempted or cleanup_container(name, deadline.maintenance())
    if isinstance(failure, RuntimeFailure) and failure.code == 'TRANSPORT_STOP_UNCONFIRMED':
        cleaned = False
    final = control.finish(run, outcome, cleaned, deadline)
    if not cleaned:
        raise RuntimeFailure('CLEANUP_REQUIRED') from None
    if final != 'SUCCEEDED':
        if failure is not None:
            raise failure
        raise RuntimeFailure(final)
    return payload


def main():
    if len(sys.argv) != 1:
        sys.stderr.write("This lab reads text from stdin and accepts no arguments.\n")
        return 2
    try:
        cancelled = threading.Event()
        def cancel(signum, frame):
            cancelled.set()
        signal.signal(signal.SIGINT, cancel)
        signal.signal(signal.SIGTERM, cancel)
        payload = run_excerpt(sys.stdin.buffer.read(INPUT_LIMIT + 1), cancelled=cancelled.is_set)
    except (ValueError, OSError, RuntimeError, subprocess.TimeoutExpired):
        sys.stderr.write("Restricted excerpt worker failed.\n")
        return 1
    sys.stdout.buffer.write(json.dumps(payload, ensure_ascii=False).encode("utf-8") + b"\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
