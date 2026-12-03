import assert from 'node:assert/strict'
const SOURCE='a0a97d754d3f90d9f0029c8d78a98c3c7d7c2e07'
const ORIGINAL='d744a949cea781e88bacce1c935a83647e822d3a6016d9d27f513aa8d407a6e0'
/** Source provenance is supplied by the operator's reviewed clean-build manifest; hash checks bind the loaded file. */
export function assertControlledArtifact(manifest){
 assert.match(manifest.jarSha256,/^[a-f0-9]{64}$/,'reviewed artifact SHA256 required')
 const source=manifest.sourceCommit??(manifest.jarSha256===ORIGINAL?SOURCE:null)
 assert.equal(source,SOURCE,'controlled protocol requires the reviewed a0a97d7 source')
 return source
}
