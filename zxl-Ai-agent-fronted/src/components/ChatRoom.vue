<template>
  <div class="chat-room">
    <div class="chat-history" ref="historyRef" @scroll="trackScroll">
      <slot v-if="!messages.length" name="empty"></slot>
      <div v-for="(msg, idx) in messages" :key="idx" :class="['msg', msg.role]">
        <div class="msg-avatar">
          <img v-if="msg.role === 'ai'" src="/brand/stellar-plush.png" alt="" aria-hidden="true" width="40" height="40" />
          <span v-else>●</span>
        </div>
        <div class="msg-bubble" :class="[msg.role, { 'has-flow': msg.flow }]">
          <template v-if="msg.role === 'user'">
            {{ msg.content }}
          </template>
          <template v-else>
            <slot name="assistant-message" :message="msg">
              <span :class="{ 'typing-text': msg.isTyping }">{{ msg.displayContent }}</span>
              <span v-if="msg.isTyping" class="cursor"></span>
            </slot>
          </template>
        </div>
      </div>
    </div>
    <div class="chat-bar">
      <input
        :value="modelValue"
        @input="e => emit('update:modelValue', (e.target as HTMLInputElement).value)"
        @keyup.enter="send"
        :placeholder="readOnly ? (locale === 'zh-CN' ? '只读归档 · 新建会话后可继续交流' : 'Read-only archive · Start a new conversation to chat') : t('chat.inputPlaceholder')"
        :disabled="readOnly"
        class="chat-input"
      />
      <button @click="send" class="btn-send" :disabled="disabled || readOnly" :aria-label="t('chat.send')" :title="t('chat.send')">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><line x1="22" y1="2" x2="11" y2="13"/><polygon points="22 2 15 22 11 13 2 9 22 2"/></svg>
      </button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { locale, t } from '../i18n'

const props = defineProps<{
  modelValue: string
  messages: any[]
  onSend: (msg: string) => void
  disabled?: boolean
  readOnly?: boolean
}>()

const emit = defineEmits(['update:modelValue'])
const historyRef = ref<HTMLElement | null>(null)
const stickToBottom = ref(true)

function trackScroll() {
  const element = historyRef.value
  if (element) stickToBottom.value = element.scrollHeight - element.scrollTop - element.clientHeight < 96
}

function send() {
  if (!props.disabled && !props.readOnly && props.modelValue?.trim()) {
    stickToBottom.value = true
    props.onSend(props.modelValue)
    emit('update:modelValue', '')
  }
}

watch(() => props.messages, async () => {
  await nextTick()
  if (stickToBottom.value && historyRef.value) historyRef.value.scrollTop = historyRef.value.scrollHeight
}, { deep: true, flush: 'post' })
</script>

<style scoped>
.chat-room {
  display: flex;
  flex-direction: column;
  flex: 1;
  gap: 16px;
  height: calc(100vh - 180px);
  overflow: hidden;
}

.chat-history {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 8px 4px 8px 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.msg {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  max-width: 80%;
}

.msg.user {
  margin-left: auto;
  flex-direction: row-reverse;
}

.msg-avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  flex-shrink: 0;
  background: var(--color-bg-alt);
  color: var(--color-text-tertiary);
  border: 1px solid var(--color-border-light);
}

.msg-bubble {
  padding: 10px 16px;
  border-radius: var(--radius-md);
  font-size: 14px;
  line-height: 1.6;
  word-break: break-word;
}

.msg-bubble.user {
  background: var(--color-text);
  color: var(--color-text-inverse);
}

.msg-bubble.ai {
  background: var(--color-bg-alt);
  color: var(--color-text);
  border: 1px solid var(--color-border-light);
}

.msg-bubble.has-flow {
  width: min(680px, calc(100vw - 128px));
  padding: 14px 18px;
}

.msg.ai:has(.has-flow) { max-width: 94%; }
.btn-send:disabled { opacity: 0.45; cursor: wait; }

.chat-bar {
  display: flex;
  padding: 12px 16px;
  gap: 8px;
  border-radius: var(--radius-lg);
  background: var(--color-surface);
  border: 1px solid var(--color-border);
}

.chat-input {
  flex: 1;
  padding: 8px 4px;
  border: none;
  background: transparent;
  color: var(--color-text);
  font-size: 14px;
  outline: none;
}

.chat-input::placeholder {
  color: var(--color-text-tertiary);
}

.btn-send {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--color-text);
  color: var(--color-text-inverse);
  transition: all var(--transition-fast);
  flex-shrink: 0;
}

.btn-send:hover {
  background: var(--color-primary);
}

.typing-text {
  white-space: pre-wrap;
  word-break: break-word;
}

.cursor {
  display: inline-block;
  width: 2px;
  height: 1.1em;
  background: var(--color-primary);
  margin-left: 2px;
  vertical-align: text-bottom;
  animation: blink 0.8s step-start infinite;
}

@keyframes blink {
  50% { opacity: 0; }
}

.chat-history::-webkit-scrollbar { width: 4px; }
.chat-history::-webkit-scrollbar-track { background: transparent; }
.chat-history::-webkit-scrollbar-thumb { background: var(--color-border); border-radius: 2px; }

@media (max-width: 720px) {
  .chat-room { height: calc(100vh - 150px); }
  .msg { max-width: 88%; }
}

.chat-history { padding: 14px 8px 14px 0; gap: 20px; }
.msg-avatar { width: 40px; height: 40px; border-radius: 16px; background: #f0e5d6; border: 1px solid #dfcbb1; color: #80684e; box-shadow: 0 3px 0 #dcc8ad40; overflow: hidden; }
.msg-avatar img { width: 100%; height: 100%; object-fit: cover; object-position: center 25%; }
.msg-bubble { padding: 13px 18px; border-radius: 21px; line-height: 1.8; }
.msg-bubble.user { background: #427467; color: #fffaf2; border: 1px solid #365f54; border-bottom-right-radius: 7px; box-shadow: 0 4px 0 #315a5012; }
.msg-bubble.ai { background: #fffaf2; color: #453a34; border: 1px solid #dfd0bd; border-top-left-radius: 7px; box-shadow: 0 4px 0 #d5c1a71f; }
.chat-bar { flex-shrink: 0; border-radius: 24px; background: #fffaf2; border-color: #d6c4ae; padding: 12px 14px 12px 19px; box-shadow: 0 5px 0 #e2d2be33, inset 0 0 0 4px #fffdf8; }
.chat-bar:focus-within { border-color: #427467; box-shadow: 0 0 0 3px #42746720; }
.chat-input { color: #453a34; }.chat-input::placeholder { color: #8a796a; }
.btn-send { width: 42px; height: 42px; border-radius: 16px; background: #427467; color: #fffaf2; box-shadow: 0 3px 0 #315a50; }.btn-send:not(:disabled):hover { background: #365f54; }
.btn-send:focus-visible { outline: 3px solid #453a34; outline-offset: 4px; }
@media(max-width:720px) { .msg-avatar { width: 34px; height: 34px; border-radius: 13px; }.msg { gap: 8px; }.msg-bubble { padding: 12px 14px; }.chat-bar { padding: 10px 10px 10px 14px; } }
@media(prefers-reduced-motion:reduce) { .cursor { animation: none; } }

</style>
