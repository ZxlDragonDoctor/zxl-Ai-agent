import { assertSessionGeneration, requireSuccessfulResponse, sessionFetch, sessionGeneration, sessionState, SessionRequestError } from '../utils/sessionRequest.ts'

export interface ArtifactMetadata {
  schemaVersion: 'artifact-excerpt-v1'; artifactId: string; runId: string
  sha256: string; sizeBytes: number; expiresAt: string; purpose: 'OUTPUT'
}
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
function valid(value: unknown): value is ArtifactMetadata {
  if (!value || typeof value !== 'object') return false
  const m = value as ArtifactMetadata
  return Object.keys(m).sort().join(',') === 'artifactId,expiresAt,purpose,runId,schemaVersion,sha256,sizeBytes'
    && m.schemaVersion === 'artifact-excerpt-v1' && m.purpose === 'OUTPUT'
    && typeof m.artifactId === 'string' && uuid.test(m.artifactId) && typeof m.runId === 'string' && uuid.test(m.runId)
    && typeof m.sha256 === 'string' && /^[0-9a-f]{64}$/.test(m.sha256)
    && Number.isInteger(m.sizeBytes) && m.sizeBytes >= 0 && m.sizeBytes <= 8192
    && typeof m.expiresAt === 'string' && /^\d{4}-\d{2}-\d{2}T/.test(m.expiresAt) && Number.isFinite(Date.parse(m.expiresAt))
}
export function artifactResults(tools: { name: string; status: string; result: string }[], runId?: string): ArtifactMetadata[] {
  const found = new Map<string, ArtifactMetadata>()
  for (const tool of tools) {
    if (tool.name !== 'artifact__excerpt_v1' || tool.status !== 'completed' || tool.result.length > 4096) continue
    try {
      const envelope = JSON.parse(tool.result)
      if (envelope.success === true && valid(envelope.data) && envelope.data.runId === runId)
        found.set(envelope.data.artifactId, envelope.data)
    } catch { /* Malformed history never creates a download target. */ }
  }
  return [...found.values()]
}
function path(metadata: ArtifactMetadata): string {
  if (!valid(metadata)) throw new SessionRequestError('INVALID_ARTIFACT')
  const session = sessionState().status
  if (session?.mode !== 'required' || !session.authenticated) throw new SessionRequestError('UNAUTHENTICATED')
  return `/api/ai/learning/artifacts/${metadata.artifactId}?runId=${metadata.runId}`
}
export async function readArtifact(metadata: ArtifactMetadata, signal?: AbortSignal): Promise<string> {
  const generation = sessionGeneration()
  const response = await sessionFetch(path(metadata), { cache: 'no-store', signal, headers: { Accept: 'text/plain' } })
  await requireSuccessfulResponse(response, generation)
  if (!/^text\/plain(?:\s*;\s*charset=utf-8)?$/i.test(response.headers.get('Content-Type') || '') || !response.body)
    throw new SessionRequestError('INVALID_ARTIFACT_RESPONSE')
  const reader = response.body.getReader(); const chunks: Uint8Array[] = []; let size = 0
  try {
    while (true) {
      const { done, value } = await reader.read()
      assertSessionGeneration(generation)
      if (done) break
      size += value.byteLength
      if (size > 8192) throw new SessionRequestError('ARTIFACT_TOO_LARGE')
      chunks.push(value)
    }
  } catch (error) { await reader.cancel().catch(() => undefined); throw error }
  finally { reader.releaseLock() }
  const bytes = new Uint8Array(size); let offset = 0
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.length }
  const hash = Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256', bytes)), b => b.toString(16).padStart(2, '0')).join('')
  assertSessionGeneration(generation)
  if (size !== metadata.sizeBytes || hash !== metadata.sha256) throw new SessionRequestError('ARTIFACT_CHANGED')
  return new TextDecoder('utf-8', { fatal: true }).decode(bytes)
}
export async function deleteArtifact(metadata: ArtifactMetadata, signal?: AbortSignal): Promise<void> {
  const generation = sessionGeneration()
  const response = await sessionFetch(path(metadata), { method: 'DELETE', cache: 'no-store', signal })
  await requireSuccessfulResponse(response, generation)
}
