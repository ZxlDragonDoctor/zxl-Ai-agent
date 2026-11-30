import test from 'node:test'
import assert from 'node:assert/strict'
import { mcpConnectionPresentation } from '../../utils/mcpPresentation.ts'
import * as presentation from '../../utils/mcpPresentation.ts'

test('rediscovery requires an authenticated maintainer in formal mode', () => {
  const allowed=presentation.mcpDiscoveryAllowed
  assert.equal(allowed?.({mode:'required',authenticated:true,principal:{role:'knowledge-maintainer'}}),true)
  for(const role of ['employee','ticket-approver','unknown'])assert.equal(allowed?.({mode:'required',authenticated:true,principal:{role}}),false)
  assert.equal(allowed?.({mode:'required',authenticated:false,principal:{role:'knowledge-maintainer'}}),false)
  assert.equal(allowed?.(null),false)
  assert.equal(allowed?.({mode:'legacy-demo',authenticated:false}),true)
})
test('not discovered is not a proved service outage', () => {
  const view=mcpConnectionPresentation({state:'UNAVAILABLE',lastError:'NOT_DISCOVERED'})
  assert.match(view.title.zh,/尚未发现/)
  assert.equal(view.showError,false)
})
test('real network failure remains visible', () => {
  const view=mcpConnectionPresentation({state:'UNAVAILABLE',lastError:'MCP_NETWORK_FAILURE'})
  assert.match(view.title.zh,/不可用/)
  assert.equal(view.showError,true)
})
test('ready and pending states do not invent connection errors', () => {
  assert.match(mcpConnectionPresentation({state:'READY'}).title.en,/Ready/)
  assert.equal(mcpConnectionPresentation(null).showError,false)
})
