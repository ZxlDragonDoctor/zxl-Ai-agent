<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { decodeFileDocument, validateFileDocument } from '../api/chat'
import { locale } from '../i18n'
const props = defineProps<{ modelValue: string; disabled?: boolean }>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()
const issue = ref(''); let revision = 0
const tr = (zh: string, en: string) => locale.value === 'zh-CN' ? zh : en
const bytes = computed(() => new TextEncoder().encode(props.modelValue).length)
watch(() => props.modelValue, () => { revision++; issue.value = '' })
onBeforeUnmount(() => { revision++ })
function edit(value: string) { revision++; emit('update:modelValue', value) }
async function load(event: Event) {
  const element = event.target as HTMLInputElement, file = element.files?.[0]; element.value = ''
  if (!file || props.disabled) return
  const token = ++revision; issue.value = ''
  try {
    if (file.size > 8192) throw new Error()
    const document = decodeFileDocument(await file.arrayBuffer())
    if (token === revision && !props.disabled) emit('update:modelValue', document)
  } catch { if (token === revision) issue.value = tr('文件必须是有效UTF-8文本，最多8192字节；不会按扩展名信任内容。', 'Use valid UTF-8 text, at most 8192 bytes. Extensions do not establish trust.') }
}
const invalid = computed(() => { if (!props.modelValue) return false; try { validateFileDocument(props.modelValue); return false } catch { return true } })
</script>
<template>
  <section class="document-input" :aria-label="tr('来源文档', 'Source document')">
    <label for="file-source-text">{{ tr('来源文档 · 与问题分开提交', 'Source document · submitted separately from the question') }}</label>
    <textarea id="file-source-text" :value="modelValue" :disabled="disabled" :aria-invalid="invalid" rows="4" @input="edit(($event.target as HTMLTextAreaElement).value)" />
    <div><label class="pick-file">{{ tr('读取本地文本', 'Read a local text file') }}<input type="file" accept=".txt,.md,text/plain,text/markdown" :disabled="disabled" @change="load"></label><span>{{ bytes }} / 8192 B</span><button type="button" :disabled="disabled || !modelValue" @click="edit('')">{{ tr('清空文档', 'Clear document') }}</button></div>
    <p>{{ tr('仅在当前页面内存暂存；提交后正文保存为受授权产物。不会发送文件名或本地路径。下方聊天输入框只填写问题（最多2000字符）。', 'Held only in page memory before submission; submitted text becomes an authorized artifact. Filenames and local paths are not sent. Enter only the question below (up to 2000 characters).') }}</p>
    <p v-if="issue || invalid" role="alert">{{ issue || tr('文档为空白、超限或含非法字符。', 'The document is blank, too large or contains invalid characters.') }}</p>
  </section>
</template>
<style scoped>
.document-input{padding:12px 14px;border:1px solid var(--color-border);border-left:3px solid var(--color-primary);border-radius:8px;background:var(--color-bg-alt);font-size:12px}label{display:block;font-weight:600}textarea{display:block;width:100%;box-sizing:border-box;margin:8px 0;padding:9px;border:1px solid var(--color-border);border-radius:6px;background:var(--color-bg);color:var(--color-text);font:inherit;resize:vertical;max-height:240px}.document-input>div{display:flex;align-items:center;gap:10px;flex-wrap:wrap}.pick-file{font-weight:400}input[type=file]{display:block;max-width:240px;font:inherit;margin-top:4px}button{padding:6px 9px;border:1px solid var(--color-border);border-radius:6px}p{margin:7px 0 0;color:var(--color-text-secondary);line-height:1.6}p[role=alert]{color:var(--color-error)}textarea:focus-visible,button:focus-visible,input:focus-visible{outline:2px solid var(--color-primary);outline-offset:2px}

.document-input { border-radius: 19px; border-style: dashed; border-left-style: solid; background: var(--color-surface, #fffaf2); padding: 15px 17px; }
textarea { border-radius: 13px; background: var(--color-bg-alt, #f4ecdf); padding: 12px; box-shadow: inset 0 2px 3px #70543708; }
button { border-radius: 12px; background: var(--color-surface, #fffaf2); padding: 9px 12px; color: var(--color-text, #453a34); }
input[type=file]::file-selector-button { border: 1px solid var(--color-border, #dfcdb5); border-radius: 10px; padding: 7px 10px; margin-right: 8px; background: var(--color-bg-alt, #f4ecdf); color: var(--color-text, #453a34); font: inherit; cursor: pointer; }

</style>
