<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { locale } from '../i18n'
import { mcpRequest, readMcpResult } from '../api/mcp'
import type { McpStatus } from '../api/mcp'
import McpToolEvidence from './McpToolEvidence.vue'
import { mcpConnectionPresentation, mcpDiscoveryAllowed } from '../utils/mcpPresentation'
import { sessionState, subscribeSession } from '../utils/sessionRequest'
const tr = (zh: string, en: string) => locale.value === 'zh-CN' ? zh : en
const status = ref<McpStatus | null>(null), error = ref(''), loading = ref(false), querying = ref(false), payload = ref('')
const query = ref('VPN报错401，应该如何处理？'), topK = ref(3), budgetMs = ref(10000), mode = ref('hybrid')
let controller: AbortController | null = null, requestId = 0, disposed = false
const auth = ref(sessionState().status)
const unsubscribeSession = subscribeSession(() => { auth.value = sessionState().status })
const formalMode = computed(() => auth.value?.mode === 'required')
const canRefresh = computed(() => mcpDiscoveryAllowed(auth.value))
const connectionView = computed(() => mcpConnectionPresentation(status.value))
const state = computed(() => tr(connectionView.value.title.zh, connectionView.value.title.en))
async function refresh(rediscover = false) {
  rediscover = rediscover && canRefresh.value
  loading.value = true; error.value = ''
  try {
    const raw = await mcpRequest(rediscover ? '/refresh' : '/status', rediscover ? {} : undefined) as McpStatus
    if (!raw || typeof raw.state !== 'string' || !Array.isArray(raw.tools) || raw.tools.length > 20) throw new Error('MCP_INVALID_STATUS')
    if (!disposed) status.value = raw
  } catch (cause) { if (!disposed) error.value = cause instanceof Error ? cause.message : 'MCP_UNAVAILABLE' }
  finally { if (!disposed) loading.value = false }
}
async function lookup() {
  const attempt = ++requestId; controller = new AbortController(); querying.value = true; payload.value = ''; error.value = ''
  try {
    const raw = await mcpRequest('/lookup', { query: query.value, topK: topK.value, mode: mode.value, budgetMs: budgetMs.value }, controller.signal)
    const value = JSON.stringify(raw)
    if (!readMcpResult(value)) throw new Error('MCP_INVALID_RESULT')
    if (attempt === requestId && !disposed) payload.value = value
  } catch (cause) { if (attempt === requestId && !disposed) error.value = cause instanceof Error ? cause.message : 'MCP_UNAVAILABLE' }
  finally { if (attempt === requestId && !disposed) { querying.value = false; controller = null } }
}
function cancel() { ++requestId; controller?.abort(); controller = null; querying.value = false; payload.value = ''; error.value = tr('已停止接收；远端任务是否停止以服务端记录为准。', 'Receiving stopped; remote cancellation is subject to the server record.') }
onMounted(() => refresh(false))
onUnmounted(() => { disposed = true; unsubscribeSession(); ++requestId; controller?.abort() })
</script>
<template>
  <details class="mcp-panel">
    <summary><span class="status-dot" :class="{ ready: status?.state?.toUpperCase() === 'READY' }" aria-hidden="true"></span><strong>{{ tr('MCP 只读知识工具', 'MCP read-only knowledge tools') }}</strong><span role="status">{{ state }}</span></summary>
    <div class="panel-body">
      <header><p>{{ tr('服务提供工具，Java 校验权限与预算；模型只能调用下方允许的工具。', 'The service exposes tools; Java checks scope and budgets. The model can call only the listed tools.') }}</p><button :disabled="loading || querying" @click="refresh(false)">{{ tr('刷新连接状态', 'Refresh connection status') }}</button><button v-if="canRefresh" :disabled="loading || querying" @click="refresh(true)">{{ loading ? tr('发现中…', 'Discovering…') : tr('刷新工具发现', 'Refresh discovery') }}</button></header>
      <p v-if="formalMode && !canRefresh">{{ tr('查询会自动发现工具；刷新共享连接需要知识维护权限。', 'Queries discover tools automatically; refreshing the shared connection requires knowledge-maintainer permissions.') }}</p>
      <p v-if="connectionView.showError" class="error">{{ status?.lastError }}</p>
      <p v-if="status" class="metadata">{{ status.serverId }} · {{ status.protocolVersion || '—' }} · {{ tr('运行', 'Active') }} {{ status.active ?? 0 }} / {{ tr('等待', 'Queued') }} {{ status.queued ?? 0 }}</p>
      <p v-if="status && !status.tools.length">{{ tr('尚无可用工具；不能将此状态视为查询成功。', 'No available tools. This does not mean a lookup succeeded.') }}</p>
      <details v-for="tool in status?.tools || []" :key="tool.exposedName" class="tool-schema"><summary><code>{{ tool.exposedName }}</code> · {{ tr('只读', 'Read only') }}</summary><p>{{ tool.serverId }} / {{ tool.originalName }} · {{ tool.schemaVersion }}</p><p>SHA-256 {{ tool.schemaSha256 }}</p><pre>{{ JSON.stringify(tool.definition, null, 2) }}</pre></details>
      <details class="experiment"><summary>{{ tr('只读协议实验（不调用模型）', 'Read-only protocol lab (no model call)') }}</summary><p>{{ formalMode ? tr('在当前登录身份的知识范围内验证发现与调用；真实模型选择工具请使用下方对话。', 'Verify discovery and calls within the signed-in knowledge scope. Use the conversation below for real model tool selection.') : tr('验证发现与调用；真实模型选择工具请使用下方对话。当前教学身份由服务端固定。', 'Verify discovery and calls. Use the conversation below for real model tool selection. Teaching identity is fixed by the server.') }}</p>
        <p>{{ tr('合法范围：查询最多 2000 字符，topK 1–5，预算 100–10000 毫秒。', 'Allowed range: query up to 2000 characters, topK 1–5, budget 100–10000 ms.') }}</p><form @submit.prevent="lookup"><label>{{ tr('查询', 'Query') }}<input v-model="query" :disabled="querying" maxlength="2000" /></label><div class="fields"><label>topK<input v-model.number="topK" type="number" min="1" max="5" :disabled="querying" /></label><label>{{ tr('检索模式', 'Retrieval mode') }}<select v-model="mode" :disabled="querying"><option value="hybrid">hybrid</option><option value="vector">vector</option><option value="keyword">keyword</option></select></label><label>{{ tr('预算（毫秒）', 'Budget (ms)') }}<input v-model.number="budgetMs" type="number" min="100" max="10000" :disabled="querying" /></label></div><div class="actions"><button type="submit" :disabled="querying || loading">{{ querying ? tr('查询中…', 'Looking up…') : tr('执行只读查询', 'Run read-only lookup') }}</button><button v-if="querying" type="button" @click="cancel">{{ tr('停止接收查询', 'Stop receiving lookup') }}</button></div></form>
        <McpToolEvidence v-if="payload" :payload="payload" />
      </details>
      <p v-if="error" role="alert" class="error">{{ error }}</p>
    </div>
  </details>
</template>
<style scoped>
.mcp-panel{border:1px solid var(--color-border);border-radius:10px;background:var(--color-surface);font-size:12px;max-height:42vh;overflow:auto;flex-shrink:0}
.mcp-panel>summary{display:flex;align-items:center;gap:9px;padding:12px;cursor:pointer;flex-wrap:wrap}
.mcp-panel>summary>span:last-child{margin-left:auto;font-size:11px;color:var(--color-text-secondary)}
.status-dot{width:7px;height:7px;border-radius:50%;background:var(--color-warning)}
.status-dot.ready{background:var(--color-success)}
.panel-body{padding:0 14px 14px;line-height:1.8}
.panel-body>header{display:flex;align-items:flex-start;justify-content:space-between;gap:16px}
.panel-body>header p{max-width:520px;color:var(--color-text-secondary)}
.metadata{font-size:11px;color:var(--color-text-secondary);margin:10px 0;overflow-wrap:anywhere}
button{padding:6px 10px;border:1px solid var(--color-border);border-radius:6px;color:var(--color-primary);white-space:nowrap;background:var(--color-bg)}
button:disabled{opacity:.5}
.tool-schema,.experiment{padding:10px 0;border-top:1px solid var(--color-border-light)}
summary{cursor:pointer}
summary:focus-visible,button:focus-visible,input:focus-visible,select:focus-visible{outline:2px solid var(--color-primary);outline-offset:3px}
pre{white-space:pre-wrap;overflow-wrap:anywhere;max-height:200px;overflow:auto;font-size:11px}
.error{color:var(--color-error);overflow-wrap:anywhere}
label{display:grid;gap:4px;margin:9px 0;color:var(--color-text-secondary)}
input,select{padding:8px;border:1px solid var(--color-border);border-radius:6px;min-width:0;width:100%;background:var(--color-bg);color:var(--color-text)}
.fields{display:grid;grid-template-columns:80px 1fr 1fr;gap:12px}
.actions{display:flex;gap:8px;margin:10px 0}
@media(max-width:680px){.panel-body>header{display:block}
.fields{grid-template-columns:1fr 1fr}
.fields label:last-child{grid-column:1/-1}
.mcp-panel{max-height:45vh}
}


/* Compact stitched accessories remain usable inside the conversation workspace. */
button,select,input { box-sizing: border-box; border-radius: 12px; min-height: 36px; font: inherit; }
button { padding: 8px 12px; cursor: pointer; background: var(--color-surface); font-weight: 600; }
button:hover:not(:disabled) { border-color: var(--color-primary); background: var(--color-bg-alt); }
button:disabled { cursor: not-allowed; }
input,select { background: var(--color-bg); padding: 10px 12px; color: var(--color-text); }
.error { padding: 10px 12px; border-radius: 12px; background: var(--color-error-bg, #fff0e9); border: 1px solid var(--color-error-border, #e9cabc); color: var(--color-error); }

.mcp-panel { border-radius: 20px; box-shadow: var(--plush-shadow, 0 5px 15px #453a3408); }
.mcp-panel>summary { padding: 15px 18px; }
.mcp-panel[open]>summary { border-bottom: 1px dashed var(--plush-stitch, #c6b9a8); margin-bottom: 14px; }
.panel-body { padding: 0 18px 18px; }
.status-dot { width: 9px; height: 9px; box-shadow: 0 0 0 4px var(--color-bg-alt); }
.tool-schema,.experiment { padding: 15px; margin-top: 12px; border: 1px dashed var(--plush-stitch, #c6b9a8); border-radius: 17px; background: var(--color-bg); }
.tool-schema summary { font-weight: 650; color: var(--color-primary); }
pre { padding: 12px; border-radius: 12px; background: var(--color-surface); line-height: 1.8; }
.actions { flex-wrap: wrap; }
@media(max-width:480px) { .panel-body { padding: 0 12px 14px; } .fields { grid-template-columns: 1fr; } .fields label:last-child { grid-column: auto; } .mcp-panel>summary>span:last-child { flex-basis: 100%; margin-left: 18px; } }
</style>
