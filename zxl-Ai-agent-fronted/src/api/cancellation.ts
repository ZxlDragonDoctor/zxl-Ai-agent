import { requireSuccessfulResponse, sessionFetch, sessionGeneration, sessionState, SessionRequestError } from '../utils/sessionRequest.ts'
export interface CancellationReceipt { runId: string; requested: boolean }
export async function cancelBeforeDisconnect(runId: string, disconnect: () => void, current: () => boolean = () => true): Promise<CancellationReceipt> {
  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(runId)) throw new SessionRequestError('INVALID_RUN')
  const status = sessionState().status
  if (status?.mode !== 'required' || !status.authenticated) throw new SessionRequestError('UNAUTHENTICATED')
  const generation = sessionGeneration()
  const response = await sessionFetch(`/api/ai/agent/runs/${runId}/cancel`, { method: 'POST', cache: 'no-store' })
  await requireSuccessfulResponse(response, generation)
  const result = await response.json()
  if (!result || result.runId !== runId || typeof result.requested !== 'boolean') throw new SessionRequestError('INVALID_CANCELLATION_RESPONSE')
  if (current()) disconnect()
  return { runId, requested: result.requested }
}
