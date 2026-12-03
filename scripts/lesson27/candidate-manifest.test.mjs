import test from 'node:test';import assert from 'node:assert/strict';import {assertRuntime} from './approval-negative.mjs';
test('a reviewed candidate manifest pins both source and artifact without relaxing role checks',()=>{
 const e={sourceCommit:'b'.repeat(40),jarSha256:'c'.repeat(64)};const r={...e,roles:{main:{pid:1,port:18561},worker:{pid:2,port:18562},mcp:{pid:3,port:18563}}};
 assert.doesNotThrow(()=>assertRuntime(r,e));assert.throws(()=>assertRuntime({...r,jarSha256:'d'.repeat(64)},e),/artifact/);assert.throws(()=>assertRuntime({...r,roles:{main:r.roles.main}},e),/roles/);
})
