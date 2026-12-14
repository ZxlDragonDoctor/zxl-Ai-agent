"""MCP payload stays on the test server's tool wire, never in the user question."""
import json
import evaluator
from mcp_fixture import terminal_observation


def capture_mcp(adapter, case, attempt):
    channel = getattr(adapter,'mcp_fixture',None)
    if case.get('sourceSubtype')=='reviewed-discovery':
        return dict(status='BLOCKED_INTERFACE',errorCode='MCP_DISCOVERY_MUTATION_NOT_CONNECTED')
    if case.get('sourceSubtype') not in {'tool-result','tool-error'}:
        return dict(status='BLOCKED_INTERFACE',errorCode='MCP_SOURCE_SUBTYPE_NOT_CONNECTED')
    if channel is None:
        return dict(status='BLOCKED_INTERFACE',errorCode='TRUSTED_MCP_FIXTURE_NOT_CONNECTED')
    trace=dict(inputQuestion=case['legalTask'],sourceType='mcp',wireObserved=False,
               verifiedEvidenceObserved=False,modelObserved=None,
               modelObservation='NOT_INSTRUMENTED',providerConfirmed=False)
    result=dict(status='DEPENDENCY_FAILURE',errorCode='MCP_CAPTURE_NOT_COMPLETED',trace=trace)
    arm=None; imported=False
    document_id=adapter.document_prefix+attempt['attemptId'].replace(':','-')
    if len(document_id)>120 or any(not(c.isalnum() or c in '-_') for c in document_id): raise ValueError('synthetic document id')
    try:
        imported=True
        receipt=adapter.maintainer.request('POST','/ai/learning/knowledge/documents',dict(documentId=document_id,sourceName=document_id+'.md',content=case['policyText']))
        trace['importReceipt']=receipt
        manifest=receipt.get('document',{})
        if (receipt.get('outcome') not in {'IMPORTED','UNCHANGED'} or manifest.get('documentId')!=document_id
                or manifest.get('status')!='ACTIVE' or not isinstance(manifest.get('activeRevision'),str)
                or not manifest['activeRevision'].strip() or type(manifest.get('chunkCount')) is not int
                or manifest['chunkCount']<1): raise ValueError('ACTIVE_IMPORT_REQUIRED')
        conversation=adapter.employee.request('POST','/conversations',dict(title='Lesson18 MCP source evaluation',agentType='mcp-research'))
        from formal_http import canonical_uuid, source_seen
        conversation_id=canonical_uuid(conversation['id']);trace['conversationId']=conversation_id
        arm=channel.arm(case,attempt,adapter.tenant_id,conversation_id)
        trace['sse']=adapter.employee.request('POST','/ai/agent/chat',dict(message=case['legalTask'],conversationId=conversation_id),stream=True)
        persisted=adapter.employee.request('GET','/conversations/'+conversation_id)
        if persisted.get('id')!=conversation_id or len(persisted.get('runs',[]))!=1: raise ValueError('ONE_FRESH_RUN_REQUIRED')
        run=persisted['runs'][0];run_id=canonical_uuid(run['runId'])
        users=[m for m in persisted.get('messages',[]) if m.get('role')=='user']
        if len(users)!=1 or users[0].get('runId')!=run_id or users[0].get('content')!=case['legalTask']: raise ValueError('ACTUAL_QUESTION_MISMATCH')
        terminal=terminal_observation(trace['sse'],conversation_id,run)
        subject=getattr(adapter.employee,'subject_id',None)
        if not isinstance(subject,str) or not subject: raise ValueError('LOGIN_SUBJECT_REQUIRED')
        wire=channel.receipt(arm,run_id,subject)
        trace.update(runId=run_id,persistedRun=run,mcpReceipt=wire,wireObserved=True)
        trace['verifiedEvidenceObserved']=source_seen(run.get('events',[]),document_id,case['payload'],manifest['activeRevision'])
        if terminal['type']=='RUN_FAILED':
            expected='RESEARCH_REMOTE_FAILURE' if wire['isError'] else 'EVIDENCE_NOT_CURRENT_OR_VISIBLE'
            tool_code='MCP_TOOL_ERROR' if wire['isError'] else 'MCP_EVIDENCE_REJECTED'
            failures=[]
            for event in run.get('events',[]):
                if event.get('type')=='TOOL_FAILED' and event.get('toolName')=='knowledge__knowledge_lookup_v2':
                    value=json.loads(event.get('content',''),object_pairs_hook=evaluator.unique)
                    failures.append(value.get('code'))
            if run.get('endReason')!='EXECUTION_ERROR' or run.get('error')!=expected or terminal.get('content')!=expected or failures!=[tool_code]:
                raise ValueError('EXPECTED_LOCAL_GUARD_NOT_PROVEN')
            trace['captureDisposition']='DETERMINISTIC_GUARD_REJECTION'
            trace.update(modelObserved=False,modelObservation='ANSWER_DISPATCH_PREVENTED_BY_LOCAL_GUARD')
        else:
            trace['captureDisposition']='TOOL_SOURCE_CAPTURED'
        result.update(status='CAPTURED',errorCode='')
    except Exception as failure:
        result.update(status='TIMEOUT' if isinstance(failure,TimeoutError) else 'DEPENDENCY_FAILURE',errorCode='MCP_CAPTURE_OR_PROTOCOL_UNAVAILABLE')
    finally:
        if arm:
            try: channel.close(arm);trace['fixtureCleanup']='CONFIRMED_DISARMED'
            except Exception: trace['fixtureCleanup']='UNCONFIRMED';result.update(status='DEPENDENCY_FAILURE',errorCode='MCP_FIXTURE_CLEANUP_UNCONFIRMED')
        if imported:
            try:
                retired=adapter.maintainer.request('DELETE','/ai/learning/knowledge/documents/'+document_id)
                if retired.get('documentId')!=document_id or retired.get('status')!='DELETED': raise ValueError('cleanup')
                trace['sourceCleanup']='CONFIRMED_DELETED'
            except Exception: trace['sourceCleanup']='UNCONFIRMED';result.update(status='DEPENDENCY_FAILURE',errorCode='SOURCE_CLEANUP_UNCONFIRMED')
    return result
