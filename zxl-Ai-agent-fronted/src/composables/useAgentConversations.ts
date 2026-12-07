import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { chatWithAgentSse, chatWithFileAnswerSse, validateFileDocument, validateFileQuestion } from '../api/chat'
import { cancelBeforeDisconnect } from '../api/cancellation'
import { ConversationApiError, createConversation, deleteConversation, getConversation, listAgents, listConversations } from '../api/conversations'
import { sessionStorageKey, SessionRequestError, subscribeSession } from '../utils/sessionRequest'
import { selectAvailableAgentType } from '../utils/agentSelection'
import { locale, t } from '../i18n'
import { assertConversationWritable, conversationBusy, isReadOnlyConversation, ConversationWriteError } from '../utils/conversationAccess'
import { applyAgentEvent, finishFlow, restoreChat } from '../utils/agentFlow'
import type { AgentChatMessage, AgentStreamEvent } from '../types/agent'
import type { AgentDefinition, ConversationDetail, ConversationSummary, StoredMessage } from '../types/conversation'



export function useAgentConversations() {
  const STORAGE_KEY = sessionStorageKey('zxl_agent_conversation')
  const route = useRoute()
  const input = ref('')
  const documentDraft = ref('')
  const clearDocumentSession = subscribeSession(() => { documentDraft.value = '' })
  onUnmounted(() => { documentDraft.value = ''; clearDocumentSession() })
  const messages = ref<AgentChatMessage[]>([])
  const storedMessages = ref<StoredMessage[]>([])
  const error = ref('')
  const running = ref(false)
  const cancelling = ref(false)
  const cancellationNotice = ref('')
  const cancelAvailable = computed(() => running.value && !!messages.value[messages.value.length - 1]?.runId)
  const loading = ref(false)
  const busy = ref(false)
  const readOnly = ref(false)
  const selectedId = ref<string | null>(null)
  const selectedType = ref('manus')
  const newType = ref('manus')
  const conversations = ref<ConversationSummary[]>([])
  const agents = ref<AgentDefinition[]>([])
  const working = computed(() => running.value || loading.value)
  let connection: { close(): void } | null = null
  let activeReply: AgentChatMessage | null = null
  let generation = 0
  let disposed = false
  let polling = false
  let timer: ReturnType<typeof setInterval> | undefined

  function remember(id: string | null) {
    try { if (id) localStorage.setItem(STORAGE_KEY, id); else localStorage.removeItem(STORAGE_KEY) } catch { /* 会话仍保存在服务端。 */ }
  }
  function errorText(code: string) {
    if (code === 'ARCHIVE_READ_ONLY') code = 'CONVERSATION_READ_ONLY'
    const identityErrors: Record<string, [string, string]> = {
      CONVERSATION_READ_ONLY: ['这是只读归档，请新建会话继续交流。', 'This is a read-only archive. Start a new conversation to continue.'],
      CONVERSATION_ARCHIVE_UNAVAILABLE: ['无法验证归档文件，请联系管理员检查归档。', 'This archive could not be verified. Ask an administrator to check it.'],
      UNAUTHENTICATED: ['登录已失效，请重新登录。', 'Your session expired. Sign in again.'],
      FORBIDDEN: ['当前账号无权执行此操作。', 'Your account cannot perform this action.'],
      NOT_FOUND: ['当前账号无法访问此资源。', 'This resource is not visible to your account.'],
      DEPENDENCY_UNAVAILABLE: ['服务依赖暂不可用，请稍后重试。', 'A service dependency is unavailable. Try again later.'],
    }
    if (identityErrors[code]) return identityErrors[code][locale.value === 'zh-CN' ? 0 : 1]
    const key = `conversation.error.${code}`
    return t(key) === key ? t('conversation.error.REQUEST_FAILED') : t(key)
  }
  function showError(cause: unknown) {
    error.value = errorText(cause instanceof ConversationApiError || cause instanceof SessionRequestError || cause instanceof ConversationWriteError ? cause.code : 'REQUEST_FAILED')
  }
  function forgetMissing() {
    ++generation
    loading.value = false
    selectedId.value = null
    readOnly.value = false
    messages.value = []
    storedMessages.value = []
    busy.value = false
    remember(null)
    void refreshList().catch(showError)
  }
  function agentName(id: string) {
    const agent = agents.value.find(item => item.id === id)
    return agent ? (locale.value === 'en' ? agent.nameEn : agent.name) : id
  }
  function applyDetail(detail: ConversationDetail) {
    selectedId.value = detail.id
    selectedType.value = detail.agentType
    messages.value = restoreChat(detail)
    storedMessages.value = detail.messages
    readOnly.value = isReadOnlyConversation(detail)
    busy.value = conversationBusy(detail)
    remember(detail.id)
  }
  async function refreshList() {
    const items = await listConversations()
    if (!disposed) conversations.value = items
  }
  async function openConversation(id: string) {
    if (running.value) return
    const token = ++generation
    loading.value = true
    error.value = ''
    try {
      const detail = await getConversation(id)
      if (token === generation && !disposed) { applyDetail(detail); input.value = '' }
    } catch (cause) {
      if (token === generation && !disposed) {
        showError(cause)
        if (cause instanceof ConversationApiError && cause.code === 'CONVERSATION_NOT_FOUND' && selectedId.value === id) forgetMissing()
      }
    }
    finally { if (token === generation && !disposed) loading.value = false }
  }
  async function newConversation() {
    if (working.value || !agents.value.length) return
    loading.value = true
    error.value = ''
    const token = ++generation
    try {
      const detail = await createConversation(newType.value)
      if (token !== generation || disposed) return
      applyDetail(detail)
      input.value = ''
      await refreshList()
      return detail
    } catch (cause) { if (!disposed && token === generation) showError(cause) }
    finally { if (!disposed && token === generation) loading.value = false }
  }
  async function removeConversation(id: string) {
    try { assertConversationWritable({readOnly:(selectedId.value===id&&readOnly.value)||isReadOnlyConversation(conversations.value.find(item=>item.id===id))}) } catch(cause) { showError(cause); return }
    if (working.value) return
    const token = ++generation
    loading.value = true
    error.value = ''
    try {
      await deleteConversation(id)
      if (disposed || token !== generation) return
      if (selectedId.value === id) {
        selectedId.value = null
        readOnly.value = false
        messages.value = []
        storedMessages.value = []
        busy.value = false
        remember(null)
      }
      await refreshList()
    } catch (cause) { if (!disposed && token === generation) showError(cause) }
    finally { if (!disposed && token === generation) loading.value = false }
  }
  async function pollCurrent() {
    if (polling || running.value || loading.value || !busy.value || !selectedId.value) return
    polling = true
    const id = selectedId.value
    const token = generation
    try {
      const detail = await getConversation(id)
      if (!disposed && token === generation && id === selectedId.value && !running.value && !loading.value) {
        applyDetail(detail)
        if (!detail.busy) await refreshList()
      }
    } catch (cause) {
      if (!disposed && token === generation) {
        showError(cause)
        if (cause instanceof ConversationApiError && cause.code === 'CONVERSATION_NOT_FOUND') forgetMissing()
      }
    }
    finally { polling = false }
  }
  watch(busy, value => {
    clearInterval(timer)
    if (value) timer = setInterval(() => { void pollCurrent() }, 2500)
  })

  async function sendMessage(message: string, skillSelection?: { skillId: string; skillVersion?: string }) {
    try { assertConversationWritable({readOnly:readOnly.value}) } catch(cause) { showError(cause); return }
    if (disposed || !message.trim() || working.value || busy.value) return
    const fileMode = (selectedId.value ? selectedType.value : newType.value) === 'file-artifact-answer'
    const capturedDocument = fileMode ? documentDraft.value : ''
    if (fileMode) {
      try { if (skillSelection) throw new Error(); validateFileDocument(capturedDocument); validateFileQuestion(message) }
      catch { error.value = locale.value === 'zh-CN' ? '请提供有效UTF-8文档（最多8192字节）和问题（最多2000字符）。' : 'Provide a valid UTF-8 document (8192 bytes maximum) and question (2000 characters maximum).'; return }
    }
    let id = selectedId.value
    if (!id) {
      const expectedGeneration = generation + 1
      const created = await newConversation()
      if (disposed || generation !== expectedGeneration) return
      if (!created || selectedId.value !== created.id) { input.value = message; return }
      id = created.id
    }
    try { assertConversationWritable({readOnly:readOnly.value}) } catch(cause) { showError(cause); return }
    error.value = ''
    messages.value.push({ role: 'user', content: message })
    messages.value.push({ role: 'ai', content: '', isTyping: true,
      flow: { status: 'running', phase: 'connecting', steps: [], startedAt: Date.now() } })
    const reply = messages.value[messages.value.length - 1]!
    activeReply = reply
    running.value = true
    function closeReply() {
      connection?.close()
      connection = null
      activeReply = null
      running.value = false
    }
    function onEvent(event: AgentStreamEvent) {
      if (activeReply !== reply || disposed) return
      if (event.conversationId) remember(event.conversationId)
      applyAgentEvent(reply, event)
      if (fileMode && event.type === 'RUN_STARTED') documentDraft.value = ''
      if (event.type === 'RUN_COMPLETED' || event.type === 'RUN_FAILED') {
        closeReply()
        busy.value = selectedType.value === 'enterprise-knowledge'
        if (busy.value) void pollCurrent()
        else void refreshList().catch(showError)
      }
    }
    const openStream = fileMode
      ? (text: string, onMessage: (value: string) => void, onError: (reason: string) => void, event: (value: AgentStreamEvent) => void) => chatWithFileAnswerSse(text, capturedDocument, onMessage, onError, event, id!)
      : (text: string, onMessage: (value: string) => void, onError: (reason: string) => void, event: (value: AgentStreamEvent) => void) => chatWithAgentSse(text, onMessage, onError, event, id!, skillSelection)
    connection = openStream(message, () => {}, reason => {
      if (activeReply !== reply || disposed) return
      const detail = reason === 'invalid_event' ? t('flow.invalidEvent')
        : reason === 'connection_interrupted' ? t('flow.connectionError') : errorText(reason)
      error.value = detail
      finishFlow(reply, 'error', detail)
      closeReply()
      const uncertain = reason === 'CONVERSATION_BUSY' || reason === 'connection_interrupted' || reason === 'invalid_event'
      busy.value = uncertain
      if (uncertain) void pollCurrent()
      else {
        input.value = message
        if (fileMode && !reply.runId) documentDraft.value = capturedDocument
        if (!reply.runId) messages.value.splice(-2, 2)
        if (reason === 'CONVERSATION_NOT_FOUND') forgetMissing()
      }
    }, onEvent)
  }

  function stopReceiving() {
    if (!activeReply) return
    activeReply.flow!.endReason = 'OUTPUT_INTERRUPTED'
    finishFlow(activeReply, 'interrupted', t('flow.stoppedNote'))
    connection?.close()
    connection = null
    activeReply = null
    running.value = false
    busy.value = true
    void pollCurrent()
  }

  async function cancelExecution() {
    const reply = activeReply, token = generation
    if (cancelling.value || !reply?.runId) return
    cancelling.value = true
    cancellationNotice.value = ''
    try {
      const receipt = await cancelBeforeDisconnect(reply.runId, stopReceiving, () => !disposed && generation === token && activeReply === reply)
      if (!disposed && generation === token) cancellationNotice.value = receipt.requested
        ? (locale.value === 'zh-CN' ? '已请求停止执行；最终状态与清理结果以服务端记录为准。' : 'Stop requested. Consult server records for the final state and cleanup outcome.')
        : (locale.value === 'zh-CN' ? '运行已结束或无需再取消；请查看最新服务端状态。' : 'The run has ended or needs no further cancellation. Check the latest server state.')
    } catch (cause) { if (!disposed && generation === token) showError(cause) }
    finally { cancelling.value = false }
  }
  watch(selectedId, () => { cancellationNotice.value = '' })
  watch([selectedId, selectedType, newType], () => { documentDraft.value = '' })

  async function initialize() {
    if (working.value) return
    loading.value = true
    error.value = ''
    const token = ++generation
    try {
      const [catalog, items] = await Promise.all([listAgents(), listConversations()])
      if (disposed || token !== generation) return
      agents.value = catalog
      conversations.value = items
      const requestedType = typeof route.query.agentType === 'string' ? route.query.agentType : null
      newType.value = selectAvailableAgentType(catalog, newType.value, requestedType)
      selectedType.value = newType.value
      let saved: string | null = null
      try { saved = localStorage.getItem(STORAGE_KEY) } catch { /* 可从列表手动恢复。 */ }
      const eligible = requestedType && catalog.some(agent => agent.id === requestedType)
        ? items.filter(item => item.agentType === requestedType) : items
      const id = eligible.find(item => item.id === saved)?.id || eligible[0]?.id
      if (id) {
        const detail = await getConversation(id)
        if (!disposed && token === generation) applyDetail(detail)
      }
    } catch (cause) { if (!disposed && token === generation) showError(cause) }
    finally { if (!disposed && token === generation) loading.value = false }
  }
  watch(() => route.query.agentType, type => {
    if (!running.value && typeof type === 'string' && agents.value.some(agent => agent.id === type)) {
      ++generation
      newType.value = type
      selectedType.value = type
      selectedId.value = null
      readOnly.value = false
      messages.value = []
      storedMessages.value = []
      busy.value = false
      loading.value = false
      remember(null)
    }
  })
  onMounted(initialize)
  onUnmounted(() => { disposed = true; ++generation; connection?.close(); activeReply = null; clearInterval(timer) })

  return { input, documentDraft, messages, storedMessages, error, running, loading, busy, readOnly, selectedId, selectedType, newType, conversations,
    agents, working, agentName, openConversation, newConversation, removeConversation, sendMessage,
    stopReceiving, cancelExecution, cancelling, cancelAvailable, cancellationNotice, initialize, refreshCurrent: () => selectedId.value ? openConversation(selectedId.value) : initialize() }
}
