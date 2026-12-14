<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { locale } from '../i18n'
import { deleteArtifact, readArtifact } from '../api/artifacts'
import type { ArtifactMetadata } from '../api/artifacts'
import { subscribeSession } from '../utils/sessionRequest'

const props = defineProps<{ metadata: ArtifactMetadata }>()
const tr = (zh: string, en: string) => locale.value === 'zh-CN' ? zh : en
const preview = ref(''), error = ref(''), busy = ref(false), deleted = ref(false)
let epoch = 0, request: AbortController | undefined
function clear() { epoch++; request?.abort(); request = undefined; preview.value = ''; error.value = ''; busy.value = false }
const unsubscribe = subscribeSession(clear)
// History projection recreates objects on parent renders; only a changed artifact
// binding invalidates local state. Conversation/session/refresh still unmount or clear.
watch(() => JSON.stringify(props.metadata), () => { clear(); deleted.value = false })
onBeforeUnmount(() => { clear(); unsubscribe() })
async function act(action: 'read' | 'download' | 'delete') {
  if (busy.value || deleted.value) return
  clear(); const current = epoch; request = new AbortController(); busy.value = true
  try {
    if (action === 'delete') {
      await deleteArtifact(props.metadata, request.signal)
      if (current === epoch) deleted.value = true
    } else {
      // Download always reauthorizes; it never reuses a previous preview.
      const text = await readArtifact(props.metadata, request.signal)
      if (current !== epoch) return
      if (action === 'read') preview.value = text
      else {
        const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }))
        const link = document.createElement('a'); link.href = url; link.download = `excerpt-${props.metadata.artifactId}.txt`
        link.click(); setTimeout(() => URL.revokeObjectURL(url), 0)
      }
    }
  } catch { if (current === epoch) error.value = tr('无法访问摘录，请确认权限、有效期或删除状态后重试。', 'Excerpt unavailable. Check access, expiry or deletion, then retry.') }
  finally { if (current === epoch) busy.value = false }
}
</script>

<template>
  <section class="artifact-result" :aria-label="tr('隔离摘录产物', 'Isolated excerpt artifact')" :aria-busy="busy">
    <div class="artifact-heading"><strong>{{ tr('文本摘录', 'Text excerpt') }}</strong><span>{{ metadata.sizeBytes }} B</span></div>
    <p class="artifact-expiry">{{ tr('有效期至', 'Expires') }} {{ metadata.expiresAt }}</p>
    <p v-if="deleted" role="status">{{ tr('已删除。已读取或下载的内容不会被收回。', 'Deleted. Previously read or downloaded content is not recalled.') }}</p>
    <div v-else class="artifact-actions">
      <button type="button" :disabled="busy" @click="act('read')">{{ tr('读取摘录', 'Read excerpt') }}</button>
      <button type="button" :disabled="busy" @click="act('download')">{{ tr('下载', 'Download') }}</button>
      <button type="button" :disabled="busy" @click="act('delete')">{{ tr('删除', 'Delete') }}</button>
      <button v-if="preview" type="button" @click="clear">{{ tr('关闭预览', 'Close preview') }}</button>
    </div>
    <p v-if="busy" role="status">{{ tr('正在核对当前访问权限…', 'Checking current access…') }}</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <pre v-if="preview" tabindex="0" :aria-label="tr('临时摘录预览', 'Temporary excerpt preview')">{{ preview }}</pre>
  </section>
</template>

<style scoped>
.artifact-result{margin:12px 0;padding:12px 14px;border:1px solid var(--color-border);border-left:3px solid var(--color-primary);border-radius:0 9px 9px 0;background:var(--color-bg-alt);font-size:12px}
.artifact-heading{display:flex;justify-content:space-between;gap:12px}.artifact-heading span,.artifact-expiry{color:var(--color-text-secondary)}.artifact-expiry{margin:5px 0 10px;overflow-wrap:anywhere}.artifact-actions{display:flex;flex-wrap:wrap;gap:8px}button{padding:7px 11px;border:1px solid var(--color-border);border-radius:6px;color:var(--color-text)}button:hover{border-color:var(--color-primary)}button:disabled{opacity:.5}button:focus-visible,pre:focus-visible{outline:2px solid var(--color-primary);outline-offset:3px}pre{white-space:pre-wrap;overflow-wrap:anywhere;max-height:260px;overflow:auto;margin:12px 0 0;padding:10px;border-top:1px solid var(--color-border);font:inherit}p[role=alert]{color:var(--color-error)}

.artifact-result { border-radius: 18px; border-style: dashed; border-left-style: solid; background: var(--color-surface, #fffaf2); padding: 15px 17px; }
button { border-radius: 12px; padding: 9px 12px; background: var(--color-surface, #fffaf2); }
pre { border-radius: 12px; border: 1px solid var(--color-border-light, #e8dac6); background: var(--color-bg-alt, #f4ecdf); padding: 12px; font-family: var(--font-mono, ui-monospace, monospace); }

</style>
