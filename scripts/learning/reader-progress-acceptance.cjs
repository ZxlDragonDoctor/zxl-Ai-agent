// Actual browser regression. Requires an existing production preview, no mocked API.
// PLAYWRIGHT_MODULE must resolve playwright-core; browser data stays in a new context.
const fs = require('node:fs'), path = require('node:path'), assert = require('node:assert/strict');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright-core');
const origin = process.env.LEARNING_ORIGIN || 'http://127.0.0.1:19382';
if (new URL(origin).hostname !== '127.0.0.1') throw Error('LOOPBACK_PREVIEW_REQUIRED');
const out = path.resolve(process.env.LEARNING_EVIDENCE_DIR || 'target/reader-progress-acceptance');
fs.mkdirSync(out, { recursive: true });
const key = 'zxl-agent-learning-progress', checks = [];
const rich = { schemaVersion: 1, records: {
  'lesson-17': { state:'inProgress', note:'Synthetic restore check: keep this note.', scrollTop:240, updatedAt:'2026-12-01T00:00:00.000Z' },
  'lesson-02': { state:'notStarted', note:'Unrelated synthetic note must survive.', scrollTop:0, updatedAt:'2026-12-02T00:00:00.000Z' },
} };
let browser;
(async () => {
  browser = await chromium.launch({ executablePath:process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe', headless:true });
  const context = await browser.newContext({viewport:{width:1500,height:1100},bypassCSP:false});
  const page = await context.newPage();
  page.setDefaultTimeout(20000);
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  async function settle() { await page.evaluate(() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(() => requestAnimationFrame(() => requestAnimationFrame(resolve)))))); }
  async function open(id) {
    await page.goto(`${origin}/learning?node=${id}`,{waitUntil:'domcontentloaded'});
    await page.getByRole('button',{name:'所选知识',exact:true}).click();
    await page.locator('.learning-reader__scroll').waitFor();
    await settle();
  }
  async function restore(value) {
    const chooser = page.waitForEvent('filechooser');
    await page.getByRole('button',{name:'恢复完整备份',exact:true}).click();
    await (await chooser).setFiles({name:'synthetic-progress.json',mimeType:'application/json',buffer:Buffer.from(JSON.stringify(value))});
    await page.waitForFunction(({key,value}) => localStorage.getItem(key) === JSON.stringify(value), {key,value});
    await settle();
  }
  async function exported() {
    const downloading = page.waitForEvent('download');
    await page.getByRole('button',{name:'导出学习进度',exact:true}).click();
    const stream = await (await downloading).createReadStream(), chunks = [];
    for await (const chunk of stream) chunks.push(chunk);
    return JSON.parse(Buffer.concat(chunks).toString('utf8'));
  }
  async function shot(name) { await page.screenshot({path:path.join(out,name+'.png')}); checks.push({name,actual:'PASS'}); }
  try {
    await open('lesson-17');
    await restore(rich);
    assert.equal(await page.locator('.learning-reader__scroll').evaluate(el=>el.scrollTop),240);
    assert.deepEqual(await exported(),rich);
    await shot('24-rich-backup-restored');
    await page.locator('.learning-reader__scroll').hover();
    await page.mouse.wheel(0,220);
    await page.waitForFunction(key=>JSON.parse(localStorage.getItem(key)).records['lesson-17'].scrollTop>240,key);
    const changed = await exported();
    assert.equal(changed.records['lesson-17'].note,rich.records['lesson-17'].note);
    assert.equal(changed.records['lesson-17'].state,'inProgress');
    assert.deepEqual(changed.records['lesson-02'],rich.records['lesson-02']);
    await shot('25-user-scroll-still-persists');
    await open('lesson-02');
    assert.deepEqual(await exported(),changed,'Opening the next node at zero must not change any record');
    await open('lesson-17');
    assert.equal(await page.locator('.learning-reader__scroll').evaluate(el=>el.scrollTop),changed.records['lesson-17'].scrollTop);
    await restore(rich);
    assert.deepEqual(await exported(),rich,'Restore must replace timestamps, positions, notes and states exactly');
    await shot('26-restore-after-node-switch');
    const empty={schemaVersion:1,records:{}};
    await restore(empty);
    assert.equal(await page.locator('.learning-reader__scroll').evaluate(el=>el.scrollTop),0);
    assert.deepEqual(await exported(),empty);
    await shot('27-empty-backup-restored');
    assert.deepEqual(errors,[]);
    fs.writeFileSync(path.join(out,'reader-progress-observations.json'),JSON.stringify({scope:'Isolated actual UI restore and user-scroll regression; no business/model acceptance',checks,errors,fullJsonEquality:true,personalBrowserDataUsed:false},null,2));
    console.log('PASS rich/empty restore, node switch, user scroll and complete exported JSON comparison');
  } catch (error) {
    await page.screenshot({path:path.join(out,'reader-progress-failure-'+Date.now()+'.png')});
    fs.writeFileSync(path.join(out,'reader-progress-failure.json'),JSON.stringify({checks,error:error.message,errors},null,2));
    throw error;
  } finally { await context.close(); }
})().catch(error=>{console.error(error.message);process.exitCode=1}).finally(async()=>{if(browser)await browser.close()});
