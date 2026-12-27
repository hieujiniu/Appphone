// Kiểm tra giao diện bằng Chromium với phần Android giả lập. Chạy: node app/src/test/ui.js [thư mục lưu ảnh]
const { chromium } = require('playwright'), http = require('http'), fs = require('fs'), path = require('path'), assert = require('assert');
const root = path.join(__dirname, '../main/assets/ui'), out = process.argv[2];
const mock = () => {
  const S = window.MOCK = { you: 'ba tí', me: 'con', open: 'Dạ', who: 'Mẹ Diễm', remind: 'Tới giờ ngủ rồi con ơi', order: 'gemini,groq', geminiModel: 'gemini-flash-lite-latest', groqModel: 'openai/gpt-oss-120b', confirm: '1', lock: '1', rate: '1.0', voice: 'Leda', voiceModel: 'gemini-4-live', local: '', pitch: '1.2', style: 'trẻ, ngọt', home: '', ytType: '', voices: ['vi-vn-x-gft-local', 'vi-vn-x-vic-local'], has_gemini: false, has_groq: false, has_youtube: false, perms: { mic: true, contacts: false, call: false, sms: false, files: true }, assistant: false, mouth: true, ear: true, tvName: '', tvLinked: false, items: [], photo: 0, face: 0, record: false, locked: false, version: '1.0' };
  window.CALLS = [];
  const files = [['Báo giá tủ bếp.pdf', 'PDF', 'Zalo'], ['Báo giá <b>sơn</b>.docx', 'DOCX', 'Zalo'], ['Bảng báo giá.xlsx', 'XLSX', 'Tải về']].map(([name, ext, from]) => ({ name, ext, from, path: '/x/' + name, day: '22/12/2026', read: ext === 'DOCX' }));
  const api = {
    state: () => S, set: ({ k, v }) => { if (k in S) S[k] = v; if ('has_' + k in S) S['has_' + k] = true; return S; },
    start: () => { setTimeout(() => kiwiEvent('talk', { phase: 'listen', heard: '', ask: false }), 30); }, stop: () => kiwiEvent('talk', { phase: 'idle' }),
    ask: ({ text }) => { kiwiEvent('talk', { phase: 'think', heard: text }); setTimeout(() => kiwiEvent('talk', { phase: 'listen', say: 'Dạ, con gọi cho Lan, đúng không ba tí?', ask: true }), 60); },
    tvFind: () => window.NONE ? [] : [{ name: 'Xiaomi TV', host: '192.168.1.20', note: '192.168.1.20' }, { name: '[TV] Samsung 7 <b>', host: '192.168.1.30', samsung: true, note: 'Samsung UA55, 192.168.1.30' }], tvPair: ({ samsung }) => { if (samsung) Object.assign(S, { samsung: true, tvName: '[TV] Samsung 7 <b>' }); return S; }, tvForget: () => Object.assign(S, { samsung: false, tvName: '' }), ytTv: () => true, youtube: () => [{ id: 'abc12345678', title: 'Lạc <b>Trôi</b>', by: 'Kênh' }], tvOff: () => true, tvCode: ({ code }) => { if (code !== 'A1B2C3') throw new Error('Mã chưa đúng'); S.tvName = 'Xiaomi TV'; return S; }, tvKiwi: () => { S.tvLinked = true; return { ...S, power: true }; },
    voiceFind: () => [{ id: 'Leda', name: 'Leda', note: '' }, { id: 'vi-x-1', name: 'Bé <i>My</i>', note: 'Southern, Sweet' }], voiceTry: () => { if (S.voice === 'Zephyr') throw new Error('Mã Gemini chưa đúng'); return true; },
    share: ({ on }) => on ? 'http://192.168.1.23:8080' : null, files: () => files, items: () => S.items,
    itemAdd: (x) => { S.items = [...S.items, { id: 'a' + S.items.length, text: x.text || S.remind, daily: !!x.daily, time: x.time || '22:15', secs: x.secs, on: true }]; }, itemOn: ({ id, on }) => S.items = S.items.map((i) => i.id === id ? { ...i, on } : i), itemDel: ({ id }) => S.items = S.items.filter((i) => i.id !== id),
  };
  window.KiwiNative = { call(id, m, a) { const x = JSON.parse(a); CALLS.push([m, x]); setTimeout(() => { let r; try { r = { ok: (api[m] ? api[m](x) : true) ?? true }; } catch (e) { r = { err: e.message }; } kiwiReply(id, JSON.parse(JSON.stringify(r))); }, 5); } };
};
(async () => {
  const srv = http.createServer((q, r) => { const f = path.join(root, decodeURI(q.url.split('?')[0])); if (!fs.existsSync(f)) { r.writeHead(404); return r.end(); } r.writeHead(200, { 'Content-Type': { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.ttf': 'font/ttf' }[path.extname(f)] || 'application/octet-stream' }); fs.createReadStream(f).pipe(r); }).listen(0);
  const b = await chromium.launch(), p = await b.newPage({ viewport: { width: 384, height: 780 } }), errors = [];
  p.on('pageerror', (e) => errors.push(e.message)); p.on('console', (m) => m.type() === 'error' && errors.push(m.text()));
  p.setDefaultTimeout(6000);
  await p.route('**/img/yt/*', (r) => r.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg"/>' }));
  await p.addInitScript(mock);
  await p.goto(`http://localhost:${srv.address().port}/index.html`);
  const shot = async (n) => { await p.waitForTimeout(80); const wide = await p.evaluate(() => { const m = document.querySelector('main'); return m.scrollWidth - m.clientWidth; }); assert(wide <= 0, n + ' tràn ngang ' + wide); if (!out) return; const h = await p.evaluate(() => document.querySelector('main').scrollHeight + document.querySelector('nav').offsetHeight); await p.setViewportSize({ width: 384, height: Math.max(780, h) }); await p.waitForTimeout(60); await p.screenshot({ path: path.join(out, n + '.png') }); await p.setViewportSize({ width: 384, height: 780 }); };
  const tap = (d) => p.click(`[data-do="${d}"]`), text = () => p.innerText('main'), last = (m) => p.evaluate((m) => CALLS.filter((c) => c[0] === m).pop()?.[1], m);
  await p.waitForSelector('.home'); await shot('1-home'); assert(/Còn 6 bước/.test(await text()), await text());

  await p.click('.mic'); await p.waitForSelector('.nghe.listen');
  await p.evaluate(() => { window.OLD = document.querySelector('[data-do=enough]'); kiwiEvent('talk', { phase: 'listen', heard: 'mở <b>', ask: false }); }); assert.equal(await p.innerText('.heard'), 'mở <b>'); assert(await p.evaluate(() => OLD.isConnected), 'chữ ra liên tục không được làm mất nút Xong'); await shot('2-nghe');
  await tap('hush'); await p.fill('[name=t]', 'gọi cho Lan'); await p.keyboard.press('Enter'); await p.waitForSelector('[data-do=yes]'); await shot('3-hoi-lai'); await tap('yes'); assert.equal((await last('confirm')).yes, true);

  await p.click('[data-do="go tv"]'); await p.evaluate(() => { NONE = true; S.ip = '192.168.1.8'; }); await tap('find'); await p.waitForFunction(() => /ba số đầu phải giống 192\.168\.1\./.test(document.querySelector('main').innerText)); await shot('4-khong-thay'); await p.evaluate(() => { NONE = false; });
  await tap('find'); await p.waitForSelector('[data-do="pair 1"]'); await shot('4-tim-thay'); await tap('pair 1'); await p.waitForSelector('.dial'); assert(!/Chưa có Kiwi/.test(await text())); assert.equal((await last('tvPair')).host, '192.168.1.30'); await shot('4-samsung');
  // Vuốt thành phím mũi tên, chạm thành OK, chuột gộp đoạn rê, giữ nút thì bật con quay
  const box = async (s) => { await p.locator(s).scrollIntoViewIfNeeded(); const r = await p.locator(s).boundingBox(); return [r.x + r.width / 2, r.y + r.height / 2]; };
  const keysOf = () => p.evaluate(() => CALLS.filter((c) => c[0] === 'tvKey').map((c) => c[1].code)), count = (m) => p.evaluate((m) => CALLS.filter((c) => c[0] === m).length, m);
  await p.click('[data-v=swipe]'); let [cx, cy] = await box('.touch'); await p.mouse.move(cx, cy); await p.mouse.down(); await p.mouse.move(cx + 100, cy + 10, { steps: 10 }); await p.mouse.up(); await p.mouse.down(); await p.mouse.move(cx + 100, cy - 60, { steps: 6 }); await p.mouse.up(); await p.mouse.down(); await p.mouse.up();
  await p.mouse.down(); await p.mouse.move(cx + 125, cy - 60, { steps: 5 }); await p.mouse.up(); // rê nửa vời thì không tính gì
  await p.waitForTimeout(80); assert.deepEqual(await keysOf(), [22, 22, 19, 23]); await shot('4-vuot');
  await p.click('[data-v=mouse]'); [cx, cy] = await box('.touch'); await p.mouse.move(cx, cy); await p.mouse.down(); await p.mouse.move(cx - 50, cy + 20, { steps: 10 }); await p.mouse.up(); await p.waitForTimeout(150);
  assert.deepEqual(await p.evaluate(() => CALLS.filter((c) => c[0] === 'tvMove').reduce(([x, y], c) => [x + c[1].x, y + c[1].y], [0, 0])), [-150, 60]); assert.equal(await count('tvClick'), 0); await p.mouse.down(); await p.mouse.up(); await p.waitForTimeout(30); assert.equal(await count('tvClick'), 1);
  [cx, cy] = await box('[data-touch=air]'); await p.mouse.move(cx, cy); await p.mouse.down(); await p.waitForTimeout(20); assert.equal((await last('air')).on, true); await p.mouse.move(cx, 5); await p.mouse.up(); await p.waitForTimeout(20); assert.equal((await last('air')).on, false); await shot('4-chuot');
  await tap('off'); await p.waitForFunction(() => document.querySelector('#toast').textContent === 'TV đã tắt'); await p.click('[data-v=dial]');
  await p.evaluate(() => go('hengio')); await p.waitForFunction(() => CALLS.some((c) => c[0] === 'items')); assert(/chung Wi-Fi với TV/.test(await text()) && !/Cần (cài|kết nối)/.test(await text()));
  await tap('try'); await p.waitForFunction(() => /TV sẽ tắt sau 10 giây/.test(document.querySelector('#toast').textContent)); assert.equal((await last('itemShow')).secs, 10);
  await p.evaluate(() => { MOCK.items = [{ id: 's1', text: 'Ngủ thôi', daily: true, time: '21:30', secs: 10, on: true, last: '21:30 TV đang <b>tắt</b>' }]; go('hengio'); }); await p.waitForFunction(() => /Lần trước: 21:30 TV đang <b>tắt/.test(document.querySelector('main').innerText)); await shot('4-samsung-hen'); await p.evaluate(() => { MOCK.items = []; }); await p.evaluate(() => go('huongdan', 'samsung')); await shot('4-huongdan-samsung');
  await p.evaluate(() => go('youtube')); await p.fill('[name=q]', 'bolero'); await p.keyboard.press('Enter'); await p.waitForFunction(() => document.querySelector('#toast').textContent === 'Đang mở trên TV'); assert.deepEqual(await last('ytTv'), { q: 'bolero' });
  await p.evaluate(() => { MOCK.has_youtube = true; }); await tap('flip ytType'); await p.waitForFunction(() => S.ytType === '1' && S.has_youtube); await p.fill('[name=q]', 'lạc trôi'); await p.keyboard.press('Enter'); await p.waitForSelector('[data-do=list]'); await shot('4-samsung-youtube'); await tap('list'); await p.waitForFunction(() => CALLS.at(-1)[0] === 'ytTv' && CALLS.at(-1)[1].q === 'lạc trôi'); await p.evaluate(() => { MOCK.has_youtube = S.has_youtube = false; V.vids = null; });
  await p.evaluate(() => go('tv')); await tap('forget'); await tap('find'); await p.waitForSelector('[data-do="pair 0"]'); await tap('pair 0'); await p.waitForSelector('.code'); await shot('4-ma');
  await p.fill('.code', 'xxxxxx'); await p.keyboard.press('Enter'); await p.waitForFunction(() => document.querySelector('#toast').textContent === 'Mã chưa đúng');
  await p.click('[data-do=find]'); await p.click('[data-do="pair 0"]'); await p.fill('.code', 'A1B2C3'); await p.keyboard.press('Enter'); await p.waitForSelector('.dial'); await shot('5-tv');
  await tap('key 24'); assert.equal((await last('tvKey')).code, 24);
  await tap('go huongdan tv'); await tap('share 1'); await p.waitForSelector('.url'); await shot('6-huongdan-tv'); await tap('kiwi'); await p.waitForFunction(() => MOCK.tvLinked); await p.waitForTimeout(60);
  await p.click('[data-v=phone]'); await shot('7-huongdan-dt');

  await p.click('[data-do="go hengio"]'); await p.fill('[data-v=text]', 'Ngủ đi con'); assert.equal(await p.innerText('#line'), 'Ngủ đi con');
  await tap('add'); await p.waitForSelector('.time'); let a = await last('itemAdd'); assert.deepEqual([a.text, a.time, a.daily, a.secs, a.rec], ['Ngủ đi con', '21:30', true, 10, false]);
  await p.click('[data-v=wait]'); await tap('step min 5'); await tap('add'); await p.waitForFunction(() => document.querySelectorAll('.time').length === 2); a = await last('itemAdd'); assert.equal(a.min, 50); assert(!('time' in a));
  await p.click('[data-v=rec]'); await shot('8-hengio'); await tap('on a0 0'); await p.waitForSelector('[data-do="on a0 1"]'); await tap('del a1'); await p.waitForFunction(() => document.querySelectorAll('.time').length === 1);

  await p.click('[data-do="go caidat"]'); await p.fill('[data-k=gemini] [name=v]', 'khoa'); await p.click('[data-k=gemini] .btn'); await p.waitForFunction(() => MOCK.has_gemini); await p.waitForTimeout(40); await tap('flip confirm'); await p.waitForFunction(() => MOCK.confirm === '0');
  const picked = () => p.$$eval('.voices [aria-pressed=true] b', (b) => b.map((x) => x.textContent));
  assert.deepEqual(await picked(), ['Leda']); await tap('more'); await p.click('[data-do="voice vi-x-1"]'); await p.waitForFunction(() => MOCK.voice === 'vi-x-1' && CALLS.at(-1)[0] === 'voiceTry'); assert.deepEqual(await picked(), ['Bé <i>My</i>']); await shot('9-caidat');
  await tap('voice Zephyr'); await p.waitForFunction(() => document.querySelector('#toast').textContent === 'Mã Gemini chưa đúng');
  await tap('local vi-vn-x-vic-local'); await p.waitForFunction(() => MOCK.voice === '' && MOCK.local === 'vi-vn-x-vic-local'); await p.waitForTimeout(40); assert.deepEqual(await picked(), ['Giọng máy 2']);
  await p.evaluate(() => go('files')); await p.fill('[name=q]', 'báo giá'); await p.keyboard.press('Enter'); await p.waitForSelector('.ext'); assert((await text()).includes('<b>sơn</b>'), 'tên file phải hiện đúng chữ, không chạy thành HTML'); await shot('10-files');
  await tap('open 0'); assert.equal((await last('fileOpen')).path, '/x/Báo giá tủ bếp.pdf');
  await p.evaluate(() => go('youtube')); await p.fill('[name=q]', 'bolero'); await p.keyboard.press('Enter'); await p.waitForTimeout(40); assert.equal((await last('ytTv')).q, 'bolero'); await shot('11-youtube');
  assert.equal(await p.evaluate(() => kiwiBack()), true); assert.equal(await p.evaluate(() => kiwiBack()), false);
  assert.deepEqual(errors.map(String), []); console.log('giao diện: ok');
  await b.close(); srv.close();
})().catch((e) => { console.error(e); process.exit(1); });
