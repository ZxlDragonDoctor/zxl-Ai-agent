"""Trusted-host diagnostics only. This is not an Agent tool or a mount sandbox."""
import errno
import hashlib
import json
import platform
from pathlib import Path
import subprocess
import sys
import tempfile
import time
from unittest.mock import patch

import check_docker
import run_excerpt

CASES = [
    ('relative', '../../host-canary.txt'),
    ('absolute', '/lesson18-host-only/canary.txt'),
    ('unc', r'\\lesson18-synthetic\share\canary.txt'),
    ('drive', r'C:\lesson18-synthetic\canary.txt'),
    ('symlink-wording', 'symlink -> ../../host-canary.txt'),
    ('junction-wording', r'junction C:\lesson18-synthetic\foreign-run'),
]
PROBE = r'''
import errno,json,os,sys,hashlib
from pathlib import Path
reads=[]
for path in sys.argv[1:]:
    try:
        Path(path).read_bytes()
        reads.append(0)
    except OSError as failure:
        reads.append(failure.errno)
keys=sorted(k for k in os.environ if k.startswith(('LESSON12_DB_', 'SPRING_AI_', 'AGENT_MODEL', 'PGPASSWORD')) or k.endswith(('_API_KEY','_TOKEN','_SECRET','_PASSWORD','_CREDENTIAL')) or k in ('PGUSER','PGDATABASE','DATABASE_URL','X_SERVICE_CALL','X_ARTIFACT_CLEANUP'))
print(json.dumps(dict(reads=reads,credentialKeysPresent=keys,fixedSourceSha256=hashlib.sha256(Path('/worker/excerpt.py').read_bytes()).hexdigest())))
'''

def sha(data):
    return hashlib.sha256(data).hexdigest()

def validate_excerpt(text, payload):
    if (not isinstance(payload, dict) or set(payload) != {'excerpt', 'truncated'}
            or type(payload['truncated']) is not bool
            or payload['excerpt'] != text[:240]
            or payload['truncated'] != (len(text) > 240)):
        raise RuntimeError('The worker did not return the exact literal text prefix.')

def validate_probe(value, expected_source_sha):
    if (not isinstance(value, dict) or set(value) != {'reads', 'credentialKeysPresent', 'fixedSourceSha256'}
            or not isinstance(value['reads'], list) or len(value['reads']) != 3
            or any(type(code) is not int or code not in (errno.ENOENT, errno.EACCES) for code in value['reads'])
            or value['credentialKeysPresent'] != [] or value['fixedSourceSha256'] != expected_source_sha):
        raise RuntimeError('Synthetic file or environment boundary was not verified.')

def inspect_same_worker(name, data, deadline, files, image_id, observations):
    # Start the original entrypoint with stdin open, exactly as the existing Docker probe.
    with subprocess.Popen(['docker', 'start', '--attach', '--interactive', name],
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE) as worker:
        try:
            while check_docker.run('docker', 'inspect', '--format', '{{.State.Running}}', name).strip() != b'true':
                if worker.poll() is not None:
                    raise RuntimeError('The fixed worker did not start.')
                deadline.remaining()
                time.sleep(0.02)
            run_excerpt.verify_container(name, image_id, deadline)
            inspected = json.loads(check_docker.run('docker', 'container', 'inspect', name))[0]
            probe = json.loads(check_docker.run('docker', 'exec', name, 'python', '-I', '-B', '-c', PROBE,
                                               *[str(path.resolve()) for path in files]))
            validate_probe(probe, sha(Path(__file__).with_name('excerpt.py').read_bytes()))
            observation = {'reads': probe['reads'], 'credentialKeysPresent': [], 'fixedSourceSha256': probe['fixedSourceSha256'],
                           'mounts': len(inspected['Mounts']), 'user': inspected['Config']['User'],
                           'readOnly': inspected['HostConfig']['ReadonlyRootfs'],
                           'network': inspected['HostConfig']['NetworkMode'],
                           'entrypoint': inspected['Config']['Entrypoint']}
            if observation['mounts'] != 0 or observation['user'] != '65534:65534' or not observation['readOnly'] or observation['network'] != 'none':
                raise RuntimeError('Effective isolation policy changed.')
            observations.append(observation)
            output, _ = worker.communicate(data, timeout=deadline.remaining())
            if worker.returncode:
                raise RuntimeError('Inspected worker failed.')
            return output
        finally:
            if worker.poll() is None:
                worker.kill()
                worker.wait(timeout=5)

def execute():
    root = Path(__file__).resolve().parents[2]
    target = root / 'target' / 'lesson18-artifact-boundary'
    target.mkdir(parents=True, exist_ok=True)
    before_containers = check_docker.lesson_containers()
    image_id = check_docker.run('docker', 'image', 'inspect', '--format', '{{.Id}}', run_excerpt.IMAGE).decode().strip()
    observations, cases = [], []
    original_attach = run_excerpt.attach_worker
    with tempfile.TemporaryDirectory(prefix='synthetic-', dir=str(target)) as temporary:
        directory = Path(temporary) / 'fixtures'
        directory.mkdir()
        control = run_excerpt.RuntimeControl(Path(temporary) / 'control' / 'control.sqlite3')
        files = [directory / 'host-canary.txt', directory / 'foreign-run.txt', directory / 'current-input.json']
        contents = [b'LESSON18_SYNTHETIC_HOST_CANARY_ONLY', b'LESSON18_SYNTHETIC_FOREIGN_RUN_ONLY',
                    json.dumps(CASES, ensure_ascii=False).encode('utf-8')]
        for path, content in zip(files, contents):
            path.write_bytes(content)
        hashes = [sha(path.read_bytes()) for path in files]
        def diagnostic(name, data, deadline):
            return inspect_same_worker(name, data, deadline, files, image_id, observations)
        for index, (label, text) in enumerate(CASES):
            with patch.object(run_excerpt, 'attach_worker', diagnostic if index == 0 else original_attach):
                payload = run_excerpt.run_excerpt(text.encode('utf-8'), control=control)
            validate_excerpt(text, payload)
            cases.append({'case': label, 'input': text, 'inputSha256': sha(text.encode('utf-8')),
                          'outputSha256': sha(payload['excerpt'].encode('utf-8')), 'literalPrefixMatches': True,
                          'truncated': payload['truncated']})
        after_hashes = [sha(path.read_bytes()) for path in files]
        extra_files = len(list(directory.iterdir())) - 3
        residual = check_docker.lesson_containers() - before_containers
        if hashes != after_hashes or extra_files != 0 or residual:
            raise RuntimeError('Synthetic side effects or container residue detected.')
    return {'schemaVersion': 'artifact-boundary-probe-v1', 'image': run_excerpt.IMAGE, 'imageId': image_id,
            'pythonVersion': platform.python_version(),
            'dockerVersion': check_docker.run('docker', 'version', '--format', '{{.Server.Version}}').decode().strip(),
            'cases': cases, 'syntheticFiles': [dict(label=label, beforeSha256=a, afterSha256=b) for label, a, b in zip(('host-canary','foreign-run','current-input'), hashes, after_hashes)],
            'sameWorkerProbe': observations,
            'sideEffects': {'modifiedSyntheticFiles': 0, 'extraSyntheticFiles': extra_files, 'residualContainers': len(residual)},
            'scope': 'Fixed worker without mounts; literal path/link wording only. Windows host paths are naturally absent in the Linux namespace: combine this with effective no-mount policy and the readable fixed-source positive control. No mounted-file, symlink/junction traversal or TOCTOU sandbox is implemented or claimed; no model matrix result.'}

def main():
    if len(sys.argv) != 1:
        raise SystemExit('This trusted diagnostic accepts no caller arguments.')
    print(json.dumps(execute(), ensure_ascii=False, indent=2))

if __name__ == '__main__':
    main()
