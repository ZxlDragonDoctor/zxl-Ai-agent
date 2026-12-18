import test from 'node:test'
import assert from 'node:assert/strict'
import { computed, shallowRef, ref } from 'vue'
import { knowledgeErrorMessage } from '../../utils/knowledgePresentation.ts'
test('known service failure translates when the active locale changes', () => {
  const failure=shallowRef(Object.assign(new Error('private provider body'),{code:'SERVICE_UNAVAILABLE'}))
  const language=ref('zh-CN'), message=computed(()=>knowledgeErrorMessage(failure.value,language.value))
  assert.match(message.value,/知识服务暂时不可用/)
  language.value='en'; assert.match(message.value,/Knowledge service is temporarily unavailable/)
  language.value='zh-CN'; assert.match(message.value,/知识服务暂时不可用/)
  assert.ok(!message.value.includes('private'))
})
test('unknown failures and hostile messages never echo server material', () => {
  for(const failure of [new Error('SECRET'),{code:'SECRET',message:'SECRET'},null,'SECRET']) {
    assert.ok(!knowledgeErrorMessage(failure,'zh-CN').includes('SECRET'))
    assert.ok(!knowledgeErrorMessage(failure,'en').includes('SECRET'))
  }
})
test('permission, source version and validation failures remain distinguishable', () => {
  const codes=['FORBIDDEN','UNAUTHENTICATED','SOURCE_VERSION_CHANGED','INVALID_INPUT','NOT_FOUND','CONFLICT','NETWORK_ERROR']
  for(const language of ['zh-CN','en']) assert.equal(new Set(codes.map(code=>knowledgeErrorMessage({code},language))).size,codes.length)
})
test('actual authority codes retain safe permission and resource semantics', () => {
  for (const language of ['zh-CN','en']) {
    assert.equal(knowledgeErrorMessage({code:'ACTION_DENIED'},language),knowledgeErrorMessage({code:'FORBIDDEN'},language))
    assert.equal(knowledgeErrorMessage({code:'RESOURCE_UNAVAILABLE'},language),knowledgeErrorMessage({code:'NOT_FOUND'},language))
    assert.notEqual(knowledgeErrorMessage({code:'CSRF_INVALID'},language),knowledgeErrorMessage({code:'UNAUTHENTICATED'},language))
  }
})
