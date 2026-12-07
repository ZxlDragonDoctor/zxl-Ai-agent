import { sessionFetch, sessionGeneration } from '../utils/sessionRequest.ts'
import { API_BASE as BASE_URL } from './base'

export function chatWithLoveAppSse(message, chatId, onMessage) {
  const url = `${BASE_URL}/ai/love_app/chat/sse?message=${encodeURIComponent(message)}&chatId=${chatId}`
  const eventSource = new EventSource(url)

  eventSource.onmessage = (event) => {
    onMessage(event.data)
  }

  eventSource.onerror = (error) => {
    console.error('SSE Error:', error)
    eventSource.close()
  }

  return eventSource
}

function validText(value, limit, bytes) {
  if (typeof value !== 'string' || !value.trim() || value.includes('\0') || /[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?<![\uD800-\uDBFF])[\uDC00-\uDFFF]/u.test(value)
    || (bytes ? new TextEncoder().encode(value).length : value.length) > limit) throw new Error('INVALID_FILE_ANSWER_INPUT')
  return value
}
export const validateFileDocument = value => validText(value, 8192, true)
export const validateFileQuestion = value => validText(value, 2000, false)
export function decodeFileDocument(buffer) {
  if (!(buffer instanceof ArrayBuffer) || buffer.byteLength > 8192) throw new Error('INVALID_FILE_ANSWER_INPUT')
  return validateFileDocument(new TextDecoder('utf-8', { fatal: true }).decode(buffer))
}
export function chatWithFileAnswerSse(question, document, onMessage, onError, onEvent, conversationId) {
  validateFileQuestion(question); validateFileDocument(document)
  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(conversationId || '')) throw new Error('INVALID_FILE_ANSWER_INPUT')
  return chatWithManusSse(question, onMessage, onError, onEvent, conversationId, undefined,
    { path: '/ai/agent/file-answer', body: { conversationId, question, document } })
}
export function chatWithManusSse(message, onMessage, onError, onEvent, conversationId, skillSelection, fileRequest) {
  const generation = sessionGeneration()
  const controller = new AbortController()
  let finished = false
  const connection = { close() { finished = true; controller.abort() } }
  const fail = reason => {
    if (finished) return
    connection.close()
    onError?.(reason)
  }

  function dispatch(frame) {
    if (generation !== sessionGeneration()) { connection.close(); return }
    let name = 'message'
    const data = []
    for (const line of frame.split(/\r?\n/)) {
      if (line.startsWith('event:')) name = line.slice(6).trim()
      if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''))
    }
    if (!data.length) return
    if (name !== 'agent') { onMessage(data.join('\n')); return }
    let payload
    try { payload = JSON.parse(data.join('\n')) }
    catch { fail('invalid_event'); return }
    if (!payload || typeof payload.type !== 'string') { fail('invalid_event'); return }
    const terminal = payload.type === 'RUN_COMPLETED' || payload.type === 'RUN_FAILED'
    if (payload.type === 'RUN_FAILED' && !onEvent) {
      if (onError) onError(payload.content || 'run_failed')
      else onMessage(`执行错误: ${payload.content || '执行失败'}`)
    }
    onEvent?.(payload)
    if (terminal) connection.close()
  }

  void (async () => {
    try {
      // POST avoids putting chat contents into a URL and exposes structured HTTP errors such as busy.
      const response = await sessionFetch(`${BASE_URL}${fileRequest?.path || '/ai/agent/chat'}`, {
        method: 'POST', signal: controller.signal,
        headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
        body: JSON.stringify(fileRequest?.body || { message, conversationId, ...(skillSelection?.skillId ? { skillId: skillSelection.skillId, ...(skillSelection.skillVersion ? { skillVersion: skillSelection.skillVersion } : {}) } : {}) }),
      })
      if (!response.ok) {
        const body = await response.json().catch(() => null)
        fail(body?.code || 'REQUEST_FAILED')
        return
      }
      if (!response.body || !response.headers.get('content-type')?.includes('text/event-stream')) {
        fail('invalid_event'); return
      }
      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      try {
        while (!finished) {
          const { value, done } = await reader.read()
          if (generation !== sessionGeneration()) { connection.close(); break }
          if (done) break
          buffer += decoder.decode(value, { stream: true })
          let boundary
          while (!finished && (boundary = /\r?\n\r?\n/.exec(buffer))) {
            const frame = buffer.slice(0, boundary.index)
            buffer = buffer.slice(boundary.index + boundary[0].length)
            dispatch(frame)
          }
        }
      } finally { reader.releaseLock() }
      if (!finished) fail('connection_interrupted')
    } catch (error) {
      if (generation === sessionGeneration() && !controller.signal.aborted) fail(error?.code || 'connection_interrupted')
    }
  })()
  return connection
}

export const chatWithAgentSse = chatWithManusSse
