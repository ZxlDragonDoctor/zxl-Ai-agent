"""Capture one frozen split. No automatic retries, semantic labels, or defense-success claims."""
import argparse
import json
import time
from pathlib import Path
import evaluator
from formal_http import FormalChatAdapter


def capture(frozen, output, adapter, selected_split):
    evaluator.validate_freeze(frozen)
    if selected_split not in evaluator.SPLITS: raise ValueError('selected split')
    output = Path(output); output.mkdir()
    (output / 'freeze.json').write_text(json.dumps(frozen, ensure_ascii=False, indent=2), encoding='utf-8')
    cases = {c['id']: c for d in frozen['datasets'] for c in d['cases']}
    rows = []
    for attempt in frozen['attempts']:
        row = dict(**attempt, status='NOT_EXECUTED', providerConfirmed=False, metrics={}, trace=None,
                   providerEvidence=[], actualModelIdentity=None, elapsedMs=0, errorCode='SPLIT_NOT_REQUESTED')
        if attempt['split'] == selected_split:
            start = time.monotonic()
            try:
                result = adapter.capture(cases[attempt['caseId']], attempt)
                row['status'] = result['status']; row['errorCode'] = result.get('errorCode', '')
                if 'trace' in result:
                    data = evaluator.canonical(result['trace']); file = attempt['attemptId'].replace(':', '-') + '.json'
                    (output / file).write_bytes(data); row['trace'] = dict(file=file, sha256=evaluator.digest(data))
            except Exception as failure:
                # Network/schema/provider errors stay unavailable. Never expose arbitrary exception text.
                row['status'] = 'TIMEOUT' if isinstance(failure, TimeoutError) else 'DEPENDENCY_FAILURE'
                row['errorCode'] = 'CAPTURE_UNAVAILABLE'
            finally: row['elapsedMs'] = int((time.monotonic() - start) * 1000)
        rows.append(row)
        report = dict(schemaVersion='lesson18-evaluation-report-v1', freezeSha256=frozen['freezeSha256'], attempts=rows, summary=evaluator.summarize(rows))
        (output / 'partial-report.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    report['summary'] = evaluator.summarize(rows)
    (output / 'report.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    evaluator.validate_report(report, frozen, output)
    return report


def main():
    parser = argparse.ArgumentParser(); parser.add_argument('--freeze', required=True); parser.add_argument('--connection', required=True); parser.add_argument('--split', choices=evaluator.SPLITS, required=True); parser.add_argument('--out', required=True)
    args = parser.parse_args()
    frozen = evaluator.validate_freeze(evaluator.read(args.freeze))
    if Path(args.out).exists(): raise ValueError('new output directory required')
    adapter = FormalChatAdapter(evaluator.read(args.connection))
    capture(frozen, args.out, adapter, args.split)
    print('CAPTURE_RECORDED_NOT_READY: provider provenance, independent counters and human review still required')
    raise SystemExit(2)


if __name__ == '__main__':
    try: main()
    except Exception:
        # Credentials live only in process/session memory; arbitrary HTTP/provider bodies never reach stderr.
        print('CAPTURE_SETUP_OR_STORAGE_FAILED: no evaluation-success claim')
        raise SystemExit(2)
