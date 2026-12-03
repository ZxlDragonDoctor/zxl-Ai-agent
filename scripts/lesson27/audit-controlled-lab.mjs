import fs from 'node:fs'
import path from 'node:path'
import assert from 'node:assert/strict'
import {createHash} from 'node:crypto'
import {execFileSync} from 'node:child_process'
const file=path.resolve(process.argv[2]),dir=path.dirname(file),m=JSON.parse(fs.readFileSync(file))
assert.match(m.database,/^lesson27_negative_fixture_\d{8}_\d{6}$/)
const read=(database,query)=>JSON.parse(execFileSync('docker',['exec','lesson24-ci-pg','psql','-U','postgres','-d',database,'-Atqc',query],{encoding:'utf8'}))
const query="SELECT COALESCE(json_agg(t ORDER BY operation_id),'[]'::json) FROM (SELECT tenant_id,operation_id,ticket_id FROM lesson17.approved_ticket)t"
const baseline=JSON.parse(fs.readFileSync(dir+'/tickets-before.json'))
assert.deepEqual(read(m.database,query),baseline,'cloned preexisting tickets changed')
assert.deepEqual(read('lesson27_acceptance',query),baseline,'source ticket snapshot changed')
const ids=['a','b'].map(label=>JSON.parse(fs.readFileSync(dir+'/proposal-'+label+'.json')).proposalId)
for(const id of ids)assert.match(id,/^[a-f0-9-]{36}$/)
const proposals=read(m.database,"SELECT json_agg(t) FROM (SELECT p.proposal_id,p.outcome,p.version,(SELECT count(*) FROM lesson17.approved_ticket a WHERE a.operation_id=p.operation_id) tickets FROM lesson17.ticket_approval p WHERE p.proposal_id IN ("+ids.map(id=>"'"+id+"'").join(',')+"))t")
for(const p of proposals)assert.equal(p.tickets,0)
const context=JSON.parse(fs.readFileSync(dir+'/b-approved-browser-context.json'))
const credential=context.cookie.split('; ').find(x=>x.startsWith('ZXL_SESSION=')).slice(12)
const hash=createHash('sha256').update(credential).digest('hex')
const session=read(m.database,"SELECT json_build_object('revoked',s.revoked_at IS NOT NULL,'originalReviewerMatched',p.reviewer_session=s.session_id) FROM lesson17.auth_session s JOIN lesson17.ticket_approval p ON p.proposal_id='"+ids[1]+"' WHERE s.credential_hash='"+hash+"'")
assert.equal(session.revoked,true);assert.equal(session.originalReviewerMatched,true)
assert.equal(proposals.find(p=>p.proposal_id===ids[0]).outcome,'REJECTED')
assert.equal(proposals.find(p=>p.proposal_id===ids[1]).outcome,'APPROVED')
assert.equal(proposals.find(p=>p.proposal_id===ids[1]).version,2)
fs.writeFileSync(dir+'/independent-pg-audit.json',JSON.stringify({proposals,session,oldTicketsUnchanged:true,sourceTicketsUnchanged:true,scope:'read-only audit; not a proof of zero changes to every source table'},null,2))
console.log('Read-only PG audit: zero new proposal tickets; cloned and source tickets unchanged')
