'use strict';
const ICON = {
  home: 'M4 11.5 12 5l8 6.5V20h-5.5v-5h-5v5H4z', tv: 'M3.5 5.5h17v11h-17zM8.500 20h7', clock: 'M12 7.500V12l3 2M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17z',
  gear: 'M4 7h9M17 7h3M4 17h3M11 17h9M15 4.800a2.200 2.200 0 1 0 0 4.400 2.200 2.200 0 0 0 0-4.400zM9 14.800a2.200 2.200 0 1 0 0 4.400 2.200 2.200 0 0 0 0-4.400z',
  mic: 'M12 3.500a3 3 0 0 0-3 3V12a3 3 0 0 0 6 0V6.500a3 3 0 0 0-3-3zM5.500 11.500a6.500 6.500 0 0 0 13 0M12 18v3',
  call: 'M6.500 4h3l1.500 4-2 1.500a11 11 0 0 0 5.500 5.500l1.500-2 4 1.500v3a2 2 0 0 1-2 2A15.500 15.500 0 0 1 4.500 6a2 2 0 0 1 2-2z',
  msg: 'M4 5.500h16v11h-9L6.500 20v-3.500H4zM8 9.500h8M8 12.500h5', apps: 'M4.500 4.500h6v6h-6zM13.500 4.500h6v6h-6zM4.500 13.500h6v6h-6zM13.500 13.500h6v6h-6z',
  play: 'M3.500 6h17v12h-17zM10.300 9.300v5.400L15 12z', file: 'M6 3.500h7.500L18.500 8.500v12H6zM13 3.500V9h5.500M9 13h6M9 16.500h4',
  globe: 'M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17zM3.500 12h17M12 3.500c5 5 5 12 0 17M12 3.500c-5 5-5 12 0 17',
  search: 'M10.500 4a6.500 6.500 0 1 0 0 13 6.500 6.500 0 0 0 0-13zM15.500 15.500 20 20', power: 'M12 3.500V12M7 6.500a8 8 0 1 0 10 0',
  back: 'M9.500 5.500 4 11l5.500 5.500M4 11h10a5.500 5.500 0 0 1 0 8.500', mute: 'M4 9.500h3.500L12 5.500v13l-4.500-4H4zM16 9.500l4.500 5M20.500 9.500l-4.500 5',
  up: 'M6 15l6-6 6 6', down: 'M6 9l6 6 6-6', left: 'M15 6l-6 6 6 6', right: 'M9 6l6 6-6 6', plus: 'M12 5v14M5 12h14', minus: 'M5 12h14', x: 'M6 6l12 12M18 6 6 18',
  speak: 'M4 9.500h3.500L12 5.500v13l-4.500-4H4zM15.500 9a4 4 0 0 1 0 6M18 6.500a8 8 0 0 1 0 11', check: 'M5 12.500l4.500 4.500L19 7.500', input: 'M4 5h16v14H4zM9 12h11M13 8.500 16.500 12 13 15.500',
};
const $ = (s, e = document) => e.querySelector(s);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
const ic = (n, s = 24) => `<svg class="i" width="${s}" height="${s}" viewBox="0 0 24 24" aria-hidden="true"><path d="${ICON[n]}"/></svg>`;
const btn = (act, label, cls = '', icon = '') => `<button class="btn ${cls}" data-do="${esc(act)}">${icon ? ic(icon, 21) : ''}${esc(label)}</button>`;
const seg = (key, list, label) => `<div class="seg" role="group" aria-label="${label}">${list.map(([v, l]) => `<button data-pick="${key}" data-v="${v}" aria-pressed="${V[key] === v}">${l}</button>`).join('')}</div>`;
const sw = (act, on, label) => `<button class="sw" role="switch" aria-checked="${!!on}" aria-label="${esc(label)}" data-do="${esc(act)}"><i></i></button>`;
const step = (key, unit, by) => `<div class="step"><button class="ibtn" data-do="step ${key} -${by}" aria-label="Bớt ${by} ${unit}">${ic('minus')}</button><p><b class="metal">${V[key]}</b>${unit}</p><button class="ibtn" data-do="step ${key} ${by}" aria-label="Thêm ${by} ${unit}">${ic('plus')}</button></div>`;
const face = () => `<img class="face" alt="Kiwi" src="${S.face ? 'img/face?' + S.face : 'kiwi.svg'}">`;

let S = { perms: {}, items: [], you: 'ba tí', me: 'con', open: 'Dạ', who: 'Mẹ Diễm' };
let page = 'home', seq = 0, toastTimer;
const waits = {};
// Những gì đang chọn trên từng trang, không cần nhớ sau khi tắt app.
const V = { guide: 'phone', where: '', q: '', files: null, yq: '', vids: null, voice: 'tts', mode: 'clock', time: '21:30', daily: true, min: 45, secs: 10, text: '', tvs: null, code: false, share: '', rec: false, ctl: 'dial', busy: '', hint: '', more: null, talk: { phase: 'idle' }, last: '' };

const native = (method, args = {}) => new Promise((ok, no) => { waits[++seq] = [ok, no]; KiwiNative.call(seq, method, JSON.stringify(args)); });
window.kiwiReply = (id, r) => { const w = waits[id]; delete waits[id]; if (w) 'err' in r ? w[1](new Error(r.err)) : w[0](r.ok); };
window.kiwiBack = () => { if (page === 'home') return false; go('home'); return true; };
window.kiwiEvent = async (e, d) => {
  if (e === 'talk') {
    const live = d.phase === 'listen' && V.talk.phase === 'listen' && !!d.ask === !!V.talk.ask && !d.say && page === 'nghe' && $('.nghe.listen .heard');
    V.talk = { ...V.talk, ...d, say: d.say ?? (d.phase === 'think' ? '' : V.talk.say), heard: d.heard ?? V.talk.heard };
    // Chữ ra liên tục lúc đang nói: chỉ thay dòng chữ, vẽ lại cả trang thì nút "Xong" bấm hụt.
    if (live) live.textContent = V.talk.heard; else if (page === 'nghe') draw();
  }
  if (e === 'level') $('.ring')?.style.setProperty('--v', Math.max(0, Math.min(1, (d.v + 2) / 12)));
  if (e === 'again') go('nghe');
  if (e === 'toast') toast(d.t);
  if (e === 'files') { V.q = d.q; V.where = d.where; V.files = d.files; if (page === 'nghe' || page === 'files') { page = 'files'; draw(); } }
  if (e === 'state' || e === 'items') { S = await native('state'); if (!document.activeElement?.matches('input:not([type=range])')) draw(); }
};

function toast(t) { const el = $('#toast'); el.textContent = t; el.classList.add('on'); clearTimeout(toastTimer); toastTimer = setTimeout(() => el.classList.remove('on'), 4200); }

/** Chạy một việc lâu: khoá nút, báo lỗi bằng thông báo nhỏ. */
async function busy(label, f) {
  if (V.busy) return;
  V.busy = label; draw();
  try { return await f(); } catch (e) { toast(e.message); } finally { V.busy = ''; draw(); }
}

const head = (t, sub = '') => `<header><h1>${t}</h1>${sub ? `<p class="mute" style="margin-top:6px">${sub}</p>` : ''}</header>`;
const todo = () => ['assistant', 'mic', 'contacts', 'call', 'sms', 'files', 'mouth', 'has_gemini', 'tvLinked'].filter((k) => !(S[k] ?? S.perms[k]) && !(k === 'tvLinked' && S.samsung));

const PAGES = {
  home: () => `<div class="pad home">
<header style="display:flex;align-items:center;justify-content:space-between;padding:0 4px"><b class="metal" style="font-size:22px;font-weight:700">Kiwi</b><span class="mute" style="display:flex;align-items:center;gap:8px">${ic('tv', 19)}${S.tvName ? esc(S.tvName) : 'Chưa nối TV'}</span></header>
<h1>${esc(S.open)}, ${esc(S.you)} cần<br>${esc(S.me)} làm gì ạ?</h1>
<button class="hero" data-do="go nghe" aria-label="Chạm để nói với Kiwi">${face()}</button>
<p class="mute" style="text-align:center;margin-top:18px">${S.assistant ? 'Chạm vào Kiwi, hoặc giữ nút bên hông máy' : 'Chạm vào Kiwi để nói'}</p>
${todo().length ? `<button class="note" style="margin-top:16px" data-do="go huongdan"><span class="grow"><b>Còn ${todo().length} bước cài đặt</b><small>Bấm vào đây, ${esc(S.me)} chỉ từng bước</small></span>${ic('right')}</button>` : ''}
<div class="acts">
${[['call', 'Gọi điện', 'nghe gọi cho Lan'], ['msg', 'Nhắn tin', 'nghe nhắn cho Lan là con về trễ'], ['apps', 'Mở ứng dụng', 'nghe mở máy ảnh'], ['play', 'Tìm YouTube', 'youtube'], ['file', 'Tìm file', 'files'], ['globe', 'Hỏi thông tin', 'nghe hôm nay thời tiết thế nào']].map(([i, l, g]) => `<button data-do="go ${g}">${ic(i, 25)}<span>${l}</span></button>`).join('')}
</div></div>`,

  nghe: () => {
    const t = V.talk, long = (t.say || '').length > 28;
    const title = { speak: t.say, listen: t.ask ? t.say : `${S.me[0].toUpperCase() + S.me.slice(1)} đang nghe`, think: `${S.open}, chờ ${S.me} chút`, idle: t.say || `${S.open} ${S.me} nghe` }[t.phase];
    return `<div class="pad nghe ${t.phase}">
<h1 class="metal ${long && t.phase !== 'think' ? 'long' : ''}" aria-live="polite">${esc(title)}</h1>
<div class="ring">${face()}</div>
<p class="heard">${t.heard ? esc(t.heard) : ''}</p>
${!t.heard && V.hint ? `<p class="mute">Ví dụ: ${esc(V.hint)}</p>` : ''}
<div class="foot">${t.ask && t.phase !== 'think' ? `<div class="two">${btn('no', 'Không', 'big')}${btn('yes', 'Đồng ý', 'gold big')}</div>`
    : t.phase === 'listen' ? `<div class="two">${btn('hush', 'Thôi', 'big', 'x')}${btn('enough', 'Xong', 'gold big', 'check')}</div>`
    : t.phase === 'idle' ? `${btn('talk', 'Nói với Kiwi', 'gold big', 'mic')}<form data-form="ask" style="display:flex;gap:10px"><input class="field" name="t" aria-label="Gõ câu hỏi" placeholder="Hoặc gõ ở đây" autocomplete="off"><button class="ibtn" style="width:52px;height:52px" aria-label="Gửi">${ic('right')}</button></form>`
    : btn('hush', 'Dừng', 'big', 'x')}</div></div>`;
  },

  files: () => `<div class="pad" style="gap:18px">${head('Tìm file')}
<form data-form="files" style="display:flex;gap:10px"><input class="field" name="q" aria-label="Tên file" placeholder="Tên file, ví dụ: báo giá" value="${esc(V.q)}" autocomplete="off"><button class="ibtn" style="width:52px;height:52px" aria-label="Tìm">${ic('search')}</button></form>
${seg('where', [['', 'Tất cả'], ['zalo', 'Zalo'], ['drive', 'Drive']], 'Nơi tìm')}
${V.where === 'drive' ? `<p class="mute">Drive nằm trên mạng nên ${esc(S.me)} mở ứng dụng Drive và tìm sẵn cho ${esc(S.you)}.</p>${btn('drive', 'Tìm trong Drive', 'gold big', 'search')}`
    : !S.perms.files ? `<p class="mute">Cho Kiwi quyền xem tất cả file thì mới tìm được PDF, Word, Excel tải từ Zalo.</p>${btn('perm files', 'Cho phép xem file', 'gold big')}`
    : V.files == null ? '<p class="mute">Zalo chỉ lưu vào máy những file đã bấm tải. File chưa tải thì Kiwi không thấy.</p>'
    : !V.files.length ? '<p>Không thấy file nào. Thử ít chữ hơn, hoặc mở Zalo tải file về trước.</p>'
    : `<div class="rows">${V.files.map((f, n) => `<div><span class="ext">${esc(f.ext || 'FILE')}</span><button class="grow" style="text-align:left;min-height:54px" data-do="open ${n}"><b>${esc(f.name)}</b><small>${esc(f.from)}, ${esc(f.day)}</small></button>${f.read ? `<button class="ibtn" data-do="read ${n}" aria-label="Đọc ${esc(f.name)}">${ic('speak', 22)}</button>` : ''}</div>`).join('')}</div>`}</div>`,

  youtube: () => `<div class="pad" style="gap:18px">${head('Tìm YouTube')}
<form data-form="youtube" style="display:flex;gap:10px"><input class="field" name="q" aria-label="Tìm trên YouTube" placeholder="Nhạc bolero chọn lọc" value="${esc(V.yq)}" autocomplete="off"><button class="ibtn" style="width:52px;height:52px" aria-label="Tìm">${ic('search')}</button></form>
${V.vids ? `${S.tvName ? btn('list', V.busy || 'Hiện danh sách này trên TV', 'gold big', V.busy ? '' : 'tv') : ''}<div class="rows">${V.vids.map((v, n) => `<div style="align-items:flex-start"><img class="thumb" alt="" src="img/yt/${esc(v.id)}"><span class="grow"><b>${esc(v.title)}</b><small>${esc(v.by)}</small><button class="btn" style="min-height:42px;padding:0 14px;margin-top:8px" data-do="video ${n}">${ic('tv', 19)}Phát trên TV</button></span></div>`).join('') || '<p>Không thấy video nào.</p>'}</div>`
    : `<p class="mute">${S.tvName ? `Gõ tên bài rồi bấm tìm, ${esc(S.me)} mở ${S.has_youtube ? 'danh sách ở đây, bấm thêm một nút là hiện lên TV' : 'danh sách bài trên TV'}.` : 'Nối TV trước để mở YouTube trên TV.'} ${S.has_youtube ? '' : 'Muốn chọn video ngay trên điện thoại thì thêm mã YouTube trong Cài đặt.'}</p>`}
${S.samsung ? `<div class="rows"><div><span class="grow"><b>Gõ hộ trên TV</b><small>Bật khi TV mở YouTube mà không ra danh sách bài. Kiwi vào ô tìm của YouTube gõ từng chữ, chừng nửa phút, lúc đó đừng bấm điều khiển</small></span>${sw('flip ytType', S.ytType === '1', 'Gõ hộ trên TV')}</div></div>
<button class="note" data-do="go huongdan samsung"><span class="grow"><b>YouTube hiện trong khung nhỏ?</b><small>Tắt Multi View tự chạy trên TV, bấm xem cách tắt</small></span>${ic('right')}</button>` : ''}
${S.tvName ? '' : btn('go tv', 'Nối TV', 'gold big', 'tv')}</div>`,

  tv: () => S.tvName ? `<div class="pad">${head('Điều khiển TV', esc(S.tvName))}
${S.tvLinked || S.samsung ? '' : `<button class="note" data-do="go huongdan tv"><span class="grow"><b>Chưa có Kiwi trên TV</b><small>Cần cài để hẹn giờ và hiện hình ${esc(S.who)}</small></span>${ic('right')}</button>`}
${seg('ctl', [['dial', 'Nút bấm'], ['swipe', 'Vuốt'], ...(S.samsung ? [['mouse', 'Chuột']] : [])], 'Kiểu điều khiển')}
${V.ctl !== 'dial' ? `<div class="touch" data-touch="${V.ctl}"><p>${V.ctl === 'mouse' ? 'Rê ngón tay để đưa chuột, chạm để bấm' : 'Vuốt để di chuyển, chạm để chọn'}</p></div>
${V.ctl === 'mouse' ? `<button class="btn gold big" data-touch="air">${ic('tv', 21)}Giữ nút này rồi rê điện thoại</button><p class="mute">Samsung chỉ cho chuột hiện ở trình duyệt web và vài ứng dụng trên TV. Trang chủ, YouTube, Netflix không hiện chuột thì dùng Vuốt.</p>` : ''}` : `<div class="pad3">
<div class="rock"><button data-do="key 24" aria-label="Tăng tiếng">${ic('plus')}</button>Tiếng<button data-do="key 25" aria-label="Giảm tiếng">${ic('minus')}</button></div>
<div class="dial"><button style="top:0;left:33%" data-do="key 19" aria-label="Lên">${ic('up', 28)}</button><button style="bottom:0;left:33%" data-do="key 20" aria-label="Xuống">${ic('down', 28)}</button><button style="left:0;top:33%" data-do="key 21" aria-label="Trái">${ic('left', 28)}</button><button style="right:0;top:33%" data-do="key 22" aria-label="Phải">${ic('right', 28)}</button><button class="ok gold" data-do="key 23">OK</button></div>
<div class="rock"><button data-do="key 166" aria-label="Kênh lên">${ic('up')}</button>Kênh<button data-do="key 167" aria-label="Kênh xuống">${ic('down')}</button></div></div>`}
<div class="keys">${[['4', 'back', 'Quay lại'], ['3', 'home', 'Home'], ['164', 'mute', 'Tắt tiếng'], ['26', 'power', 'Nguồn'], ...(V.ctl === 'dial' ? [] : [['25', 'minus', 'Giảm tiếng'], ['24', 'plus', 'Tăng tiếng'], ['167', 'down', 'Kênh xuống'], ['166', 'up', 'Kênh lên']])].map(([k, i, l]) => btn('key ' + k, l, '', i)).join('')}</div>
<div class="two">${btn('go youtube', 'YouTube', '', 'play')}${btn('key 178', 'Nguồn vào', '', 'input')}</div>
${btn('off', V.busy || 'Tắt hẳn TV', '', V.busy ? '' : 'power')}
${btn('go nghe mở nhạc bolero trên TV', 'Nói để điều khiển TV', 'gold big', 'mic')}
<button class="mute" style="min-height:44px" data-do="forget">Ngắt kết nối TV này</button></div>`
    : `<div class="pad">${head('Kết nối TV', 'Điện thoại và TV cùng một Wi-Fi, TV đang bật')}
${V.code ? `<section><h2>Nhập mã đang hiện trên TV</h2><form data-form="code" style="display:flex;flex-direction:column;gap:12px"><input class="field code" name="c" aria-label="Mã 6 ký tự" maxlength="6" autocomplete="off" autocapitalize="characters" spellcheck="false" placeholder="••••••"><button class="btn gold big" ${V.busy ? 'disabled' : ''}>${V.busy || 'Kết nối'}</button></form><button class="mute" style="min-height:44px" data-do="find">Mã không hiện? Tìm lại TV</button></section>`
    : `${btn('find', V.busy || (V.tvs ? 'Tìm lại' : 'Tìm TV'), V.tvs?.length ? 'big' : 'gold big', 'search')}
${V.tvs ? V.tvs.length ? `<div class="rows">${V.tvs.map((t, n) => `<button data-do="pair ${n}" style="width:100%;text-align:left">${ic('tv')}<span class="grow"><b>${esc(t.name)}</b><small>${esc(t.note)}</small></span>${ic('right')}</button>`).join('')}</div>${V.tvs.some((t) => t.samsung) ? '<p class="mute">Bấm tên TV Samsung, rồi dùng điều khiển của TV chọn Cho phép (Allow) trên màn hình TV.</p>' : ''}`
: `<p>Chưa thấy TV nào. Kiwi tìm được TV Samsung đời 2016 trở lên và TV Android. Kiểm tra TV đang bật rồi tìm lại.</p>${S.ip ? `<p class="mute">Điện thoại đang ở địa chỉ ${esc(S.ip)}. Trên TV, vào phần Mạng xem địa chỉ IP: ba số đầu phải giống ${esc(S.ip.split('.').slice(0, 3).join('.'))}. Khác là TV đang ở mạng khác, hoặc điện thoại đang ở Wi-Fi khách.</p>` : '<p class="mute">Điện thoại chưa vào Wi-Fi.</p>'}` : ''}`}</div>`,

  hengio: () => `<div class="pad">${head('Hẹn giờ TV')}
${S.samsung ? '<p class="mute">Tới giờ hẹn, điện thoại phải còn pin, ở nhà và chung Wi-Fi với TV. TV đang tắt thì bỏ qua lần đó.</p>' : S.tvLinked ? '' : S.tvName ? `<button class="note" data-do="go huongdan tv"><span class="grow"><b>Cần cài Kiwi trên TV trước</b><small>Bấm vào đây để xem cách cài</small></span>${ic('right')}</button>` : `<button class="note" data-do="go tv"><span class="grow"><b>Cần kết nối TV trước</b><small>Bấm vào đây để tìm TV</small></span>${ic('right')}</button>`}
<section><div class="screen"><div>${S.photo ? `<img alt="Hình ${esc(S.who)}" src="img/photo?${S.photo}">` : `Hình ${esc(S.who)}`}<p id="line">${esc(V.text || S.remind)}</p></div></div>
<div class="two">${btn('pick photo', S.photo ? 'Đổi hình' : 'Chọn hình', S.photo ? '' : 'gold')}${btn('try', V.busy || 'Chiếu thử', '', V.busy ? '' : 'play')}</div></section>
<section><h2>${esc(S.who)} nói gì?</h2>
<input class="field" data-v="text" aria-label="Lời nhắc" placeholder="${esc(S.remind)}" maxlength="120" value="${esc(V.text)}">
${seg('voice', [['tts', 'Kiwi đọc'], ['rec', 'Giọng thật']], 'Giọng nói')}
${V.voice === 'rec' ? `<div class="two">${btn('rec', V.rec ? 'Dừng ghi' : S.record ? 'Ghi lại' : 'Ghi âm', V.rec || !S.record ? 'gold' : '', 'mic')}<button class="btn" data-do="recPlay" ${S.record && !V.rec ? '' : 'disabled'}>${ic('speak', 21)}Nghe lại</button></div>` : ''}
<p class="mute">Hình, chữ và giọng nói lặp lại cho tới khi TV tắt</p></section>
<section><h2>Khi nào hiện lên?</h2>${seg('mode', [['clock', 'Đúng giờ'], ['wait', 'Sau số phút']], 'Cách hẹn')}
${V.mode === 'clock' ? `<div class="two"><input class="field" type="time" data-v="time" aria-label="Giờ hiện lên" value="${V.time}"><button class="btn" data-do="daily" aria-pressed="${V.daily}">${V.daily ? 'Hằng ngày' : 'Một lần'}</button></div>` : step('min', 'phút nữa', 5)}</section>
<section><h2>Rồi tắt TV sau</h2>${step('secs', 'giây', 5)}<button class="btn gold big" style="margin-top:8px" data-do="add" ${V.busy ? 'disabled' : ''}>${V.busy || 'Đặt hẹn'}</button></section>
<section><h2>Đã hẹn</h2>${S.items.length ? `<div class="rows">${[...S.items].sort((a, b) => a.time.localeCompare(b.time)).map((i) => `<div style="flex-wrap:wrap;row-gap:4px"><span class="time">${esc(i.time)}</span><span class="grow"><b>${esc(i.text)}</b><small>${i.daily ? 'Hằng ngày' : 'Một lần'}, ${+i.secs} giây</small></span>${sw(`on ${i.id} ${i.on ? 0 : 1}`, i.on, i.text)}<button class="ibtn bare" style="margin-right:-12px" data-do="del ${esc(i.id)}" aria-label="Xoá ${esc(i.text)}">${ic('x', 20)}</button>${i.last ? `<p class="mute" style="width:100%;font-size:14px">Lần trước: ${esc(i.last)}</p>` : ''}</div>`).join('')}</div>` : '<p class="mute">Chưa có lời hẹn nào.</p>'}</section></div>`,

  caidat: () => `<div class="pad">${head('Cài đặt')}
<section style="flex-direction:row;align-items:center;gap:18px"><span style="width:92px;height:92px;display:block">${face().replace('class="face"', 'class="face" style="width:92px;height:92px"')}</span><span class="grow" style="display:flex;flex-direction:column;gap:9px;align-items:flex-start"><span>“${esc(S.open)} ${esc(S.me)} nghe, ${esc(S.you)} ơi”</span><span style="display:flex;gap:9px">${btn('pick face', 'Đổi hình Kiwi', 'gold')}${S.face ? btn('faceReset', 'Bỏ') : ''}</span></span></section>
<section><h2>Xưng hô</h2><div class="rows">${[['you', 'Kiwi gọi tôi là'], ['me', 'Kiwi xưng là'], ['open', 'Mở đầu câu bằng'], ['who', 'Người nhắc trên TV'], ['remind', 'Lời nhắc có sẵn'], ['home', 'Địa chỉ nhà']].map(([k, l]) => `<label><span style="width:44%">${l}</span><input class="field" style="flex:1;min-width:0;text-align:right;color:var(--gold);font-weight:500" data-set="${k}" value="${esc(S[k])}" maxlength="${k === 'remind' || k === 'home' ? 120 : 24}" ${k === 'home' ? 'placeholder="Số nhà, đường"' : ''}></label>`).join('')}</div></section>
<section><h2>Thứ tự dùng AI</h2><p class="mute">Hết lượt ở trên thì tự chuyển xuống dưới</p>
${S.order.split(',').map((a, n) => `<div style="display:flex;flex-direction:column;gap:10px;padding:14px 0;border-bottom:1px solid var(--line)"><div style="display:flex;align-items:center;gap:14px"><span style="font-size:26px;font-weight:300;color:var(--gold);width:20px">${n + 1}</span><span class="grow"><b>${{ gemini: 'Gemini', groq: 'Groq' }[a]}</b><small>${S['has_' + a] ? 'Đã có mã, sẵn sàng' : 'Chưa có mã'}</small></span><button class="ibtn" data-do="swap" aria-label="Đổi thứ tự">${ic(n ? 'up' : 'down', 22)}</button></div>${key(a)}</div>`).join('')}</section>
${voices()}
<section><h2>Nghe và nói</h2><div class="rows">
<div><span class="grow"><b>Gọi bằng nút bên hông</b><small>${S.assistant ? 'Đang bật, giữ nút 1 giây' : 'Chưa bật'}</small></span>${btn('assistant', S.assistant ? 'Xem' : 'Bật', S.assistant ? '' : 'gold')}</div>
<div><span class="grow"><b>Dùng khi khoá màn hình</b><small>Hỏi đáp, gọi điện, nhắn SMS, điều khiển TV, chụp ảnh chạy ngay, ai cầm máy cũng dùng được. Zalo và ứng dụng khác thì nhìn vào máy hoặc chạm vân tay</small></span>${sw('flip lock', S.lock === '1', 'Dùng khi khoá màn hình')}</div>
<div><span class="grow"><b>Hỏi lại cho chắc</b><small>Trước khi gọi điện và nhắn tin</small></span>${sw('flip confirm', S.confirm === '1', 'Hỏi lại cho chắc')}</div>
<div><span class="grow"><b>Tự nghe bằng AI</b><small>${S.has_gemini || S.has_groq ? 'Câu nói được gửi lên Gemini hoặc Groq để chép ra chữ. Tắt thì dùng máy nghe của ứng dụng Google' : 'Cần mã Gemini hoặc Groq'}</small></span>${sw('flip hear', S.hear === '1', 'Tự nghe bằng AI')}</div>
<label><span>Tốc độ nói</span><input type="range" min="0.7" max="1.5" step="0.1" value="${esc(S.rate)}" data-set="rate" aria-label="Tốc độ nói"></label></div></section>
<section><h2>Tìm YouTube ngay trên điện thoại</h2><p class="mute">Không bắt buộc. ${S.has_youtube ? 'Đã có mã YouTube.' : 'Cần mã YouTube Data API của Google.'}</p>${key('youtube')}</section>
${btn('go huongdan', 'Hướng dẫn cài điện thoại và TV', 'big')}
<details><summary>Dành cho người rành máy</summary><div class="rows">${[['geminiModel', 'Tên mô hình Gemini'], ['voiceModel', 'Tên mô hình giọng nói'], ['groqModel', 'Tên mô hình Groq']].map(([k, l]) => `<label style="flex-direction:column;align-items:stretch;gap:8px">${l}<input class="field" data-set="${k}" value="${esc(S[k])}" autocapitalize="off"></label>`).join('')}</div></details>
<p class="mute" style="text-align:center">Kiwi ${esc(S.version)}<br>Cập nhật: mở file Kiwi.apk mới rồi bấm Cập nhật. Đừng gỡ bản cũ thì mã và cài đặt vẫn còn nguyên.</p></div>`,

  huongdan: () => {
    const li = (ok, t, p, more = '') => `<li class="${ok ? 'ok' : ''}"><b>${t}</b><p>${p}</p>${ok ? '' : more}</li>`;
    return `<div class="pad" style="gap:22px">${head('Hướng dẫn cài', 'Làm lần lượt, bước xong sẽ có dấu tích vàng')}
${seg('guide', [['phone', 'Điện thoại'], ['samsung', 'TV Samsung'], ['tv', 'TV Android']], 'Chọn máy')}
<ol>${V.guide === 'phone' ? [
      li(S.assistant, 'Gọi Kiwi bằng nút bên hông', 'Bấm nút dưới, chọn Ứng dụng trợ lý thiết bị rồi chọn Kiwi. Nếu giữ nút bên hông vẫn ra Bixby hay menu tắt máy: vào Cài đặt, Tính năng nâng cao, Phím Cạnh, phần Nhấn giữ chọn Trợ lý kỹ thuật số. Từ đó muốn tắt điện thoại thì giữ Phím Cạnh cùng phím Giảm âm lượng.', btn('assistant', 'Mở cài đặt trợ lý', 'gold')),
      li(false, 'Mở ứng dụng khi máy đang khoá', 'Android không cho app nào tự mở khoá thay chủ máy. Để Kiwi mở được liền: vào Cài đặt, Bảo mật và quyền riêng tư, phần khuôn mặt và vân tay, tắt “Ở lại màn hình khóa cho đến khi vuốt”. Khi ra lệnh, chỉ cần nhìn vào máy hoặc chạm vân tay. Muốn khỏi mở khoá khi ở nhà: vào Cài đặt, Màn hình khoá, chọn Extend Unlock rồi thêm địa điểm nhà. Lưu ý lúc đó ai cầm máy ở nhà cũng mở được.'),
      li(S.perms.mic, 'Micro', 'Để Kiwi nghe được giọng nói.', btn('perm mic', 'Cho phép', 'gold')),
      li(S.mouth, 'Giọng đọc tiếng Việt', 'Trong trang mở ra, chọn công cụ của Google rồi tải giọng Tiếng Việt. Xong thì tắt Kiwi mở lại.', btn('voices', 'Mở cài đặt giọng đọc', 'gold')),
      li(S.has_gemini, 'Mã Gemini miễn phí', 'Bấm Lấy mã, đăng nhập Google, tạo mã rồi chép và dán vào đây. Gói miễn phí của Google có thể dùng câu hỏi để cải thiện sản phẩm, nên đừng nói chuyện riêng tư quá.', key('gemini')),
      li(S.has_groq, 'Mã Groq dự phòng', 'Dùng khi Gemini hết lượt trong ngày. Có thể làm sau.', key('groq')),
      li(S.perms.contacts, 'Danh bạ', 'Để gọi và nhắn theo tên.', btn('perm contacts', 'Cho phép', 'gold')),
      li(S.perms.call, 'Gọi điện', 'Để Kiwi bấm gọi luôn. Không cho thì Kiwi chỉ mở sẵn số. Muốn gọi bằng Zalo thì cho Zalo quyền Danh bạ: người nào trong danh bạ máy có dòng “Gọi điện Zalo” là Kiwi gọi thẳng được.', btn('perm call', 'Cho phép', 'gold')),
      li(S.perms.sms, 'Tin nhắn SMS', 'Để Kiwi gửi tin luôn. Không cho thì Kiwi chỉ soạn sẵn. Nếu máy báo cài đặt bị hạn chế: giữ biểu tượng Kiwi, vào Thông tin ứng dụng, bấm dấu ba chấm, chọn Cho phép cài đặt bị hạn chế.', btn('perm sms', 'Cho phép', 'gold')),
      li(S.perms.files, 'Xem file trong máy', 'Để tìm PDF, Word, Excel đã tải từ Zalo.', btn('perm files', 'Cho phép', 'gold')),
    ].join('') : V.guide === 'samsung' ? [
      li(S.samsung, 'Không phải cài gì trên TV', 'TV Samsung không cài được file Kiwi và cũng không cần. Chỉ cần TV đời 2016 trở lên, đang bật, dùng chung Wi-Fi với điện thoại.'),
      li(S.samsung, 'Kết nối TV', 'Bấm nút dưới, bấm Tìm TV rồi bấm tên TV. TV hiện bảng hỏi thì dùng điều khiển của TV chọn Cho phép (Allow).', btn('go tv', 'Kết nối TV', 'gold', 'tv')),
      li(S.samsung, 'TV không hiện bảng hỏi', 'Trên TV vào Cài đặt, tìm Quản lý thiết bị ngoài (External Device Manager), Quản lý kết nối thiết bị (Device Connection Manager), mở phần thông báo truy cập và cho phép Kiwi. Rồi bấm lại tên TV.'),
      li(false, `Hẹn giờ hiện hình ${esc(S.who)}`, `Vào Hẹn giờ, chọn hình rồi bấm Chiếu thử. Lần đầu TV có thể hỏi, dùng điều khiển của TV chọn Cho phép. Hình hiện, giọng nói lặp lại, hết giờ TV tự tắt là xong, sau đó đặt giờ. Điện thoại giữ giờ cho TV, nên tới giờ điện thoại phải còn pin, ở nhà và chung Wi-Fi với TV; máy đang khoá vẫn chạy. Để máy không tự cho Kiwi ngủ: Cài đặt của điện thoại, Ứng dụng, Kiwi, Pin, chọn Không hạn chế (Unrestricted).`, btn('go hengio', 'Mở Hẹn giờ')),
      li(false, 'Bật TV từ điện thoại', 'Trên TV vào Cài đặt, phần Mạng, mục Cài đặt chuyên gia, bật Bật nguồn bằng di động (Power On with Mobile). Không bật mục này thì Kiwi chỉ tắt được TV.'),
      li(false, 'YouTube mở trọn màn hình', 'Nếu YouTube hiện trong khung Multi View: trên TV vào Cài đặt, Tất cả cài đặt, Cài đặt chung và Quyền riêng tư, Tùy chọn màn hình bắt đầu (Start Screen Option), tắt Tự động chạy Truyền Multi View (Autorun Multi View Casting). Có đời TV để mục này trong phần Kết nối.'),
      li(false, 'Tìm bài trên YouTube', 'Nói “mở Lạc Trôi trên TV”, hoặc gõ tên bài trong trang Tìm YouTube, TV hiện danh sách bài để chọn. TV chỉ mở YouTube mà không ra danh sách thì bật Gõ hộ trên TV ở trang đó.', btn('go youtube', 'Mở Tìm YouTube')),
    ].join('') : [
      li(S.tvLinked, 'Gửi Kiwi sang TV', 'Dành cho TV Android như Xiaomi, Sony, TCL. Điện thoại và TV dùng chung Wi-Fi. Bấm nút dưới và để điện thoại ở trang này.', V.share ? `<div class="url">${esc(V.share.replace('http://', ''))}</div>${btn('share 0', 'Tắt chia sẻ')}` : btn('share 1', V.busy || 'Bật chia sẻ file cài', 'gold')),
      li(S.tvLinked, 'Tải trên TV', 'Trên TV mở trình duyệt, ví dụ Cốc Cốc, gõ đúng địa chỉ ở bước 1 rồi bấm Tải Kiwi.'),
      li(S.tvLinked, 'Cài trên TV', 'TV hỏi thì cho phép trình duyệt cài ứng dụng không rõ nguồn gốc, quay lại chọn Cài đặt, rồi bấm Mở.'),
      li(S.tvName, 'Kết nối điều khiển', 'Bấm nút dưới, chọn TV rồi nhập mã 6 ký tự hiện trên TV.', btn('go tv', 'Kết nối TV', 'gold', 'tv')),
      li(S.tvLinked, 'Nối với Kiwi TV', 'Trên TV để màn hình Kiwi đang mở, rồi bấm nút dưới.', btn('kiwi', V.busy || 'Nối Kiwi TV', 'gold')),
      li(false, 'Chiếu thử', `Vào Hẹn giờ, chọn hình ${esc(S.who)}, bấm Chiếu thử. Hình hiện, giọng nói lặp lại, hết 10 giây TV tự tắt là xong.`, btn('go hengio', 'Mở Hẹn giờ')),
    ].join('')}</ol></div>`;
  },
};

const VOICES = [['Leda', 'Trẻ trung'], ['Laomedeia', 'Vui tươi'], ['Zephyr', 'Trong sáng'], ['Aoede', 'Nhẹ nhàng, thoáng'], ['Achernar', 'Mềm mại, nhỏ nhẹ']];
const voices = () => {
  const row = (on, act, name, note) => `<button data-do="${esc(act)}" aria-pressed="${on}"><span class="grow"><b>${esc(name)}</b>${note ? `<small>${esc(note)}</small>` : ''}</span>${ic(on ? 'check' : 'speak')}</button>`;
  const online = [...VOICES, ...(V.more || []).map((v) => [v.id, v.note, v.name])];
  if (S.voice && !online.some(([v]) => v === S.voice)) online.unshift([S.voice, 'Đang dùng']);
  return `<section><h2>Giọng của Kiwi</h2><p class="mute">Bấm giọng nào là chọn và nghe thử giọng đó.</p>
${S.has_gemini ? `<div class="rows voices">${online.map(([v, note, name]) => row(S.voice === v, 'voice ' + v, name || v, note)).join('')}</div>
${V.more ? '' : btn('more', V.busy || 'Tìm thêm giọng nữ Việt')}
<label style="display:flex;flex-direction:column;gap:8px">Kiểu nói<input class="field" data-set="style" value="${esc(S.style)}" maxlength="160"></label>
<p class="mute">Giọng này lấy từ Google qua mã Gemini, nên câu Kiwi nói được gửi lên Google. Muốn giữ kín thì chọn giọng trong máy.</p>` : '<p class="mute">Dán mã Gemini ở trên thì có thêm giọng nữ trẻ.</p>'}
<h2 style="font-size:16px;margin-top:8px">Giọng trong máy</h2><p class="mute">Dùng khi mất mạng</p>
<div class="rows voices">${(S.voices?.length ? S.voices : ['']).map((v, n) => row((!S.voice || !S.has_gemini) && (S.local || S.voices?.[0] || '') === v, 'local ' + v, `Giọng máy ${n + 1}`)).join('')}
<label><span>Độ trẻ của giọng máy</span><input type="range" min="0.8" max="1.6" step="0.1" value="${esc(S.pitch)}" data-set="pitch" aria-label="Độ trẻ của giọng máy"></label></div></section>`;
};

const key = (k) => `<form class="key" data-form="key" data-k="${k}"><input class="field" type="password" name="v" aria-label="Mã ${k}" placeholder="${S['has_' + k] ? 'Dán mã mới để thay' : 'Dán mã vào đây'}" autocomplete="off"><button class="btn">Lưu</button>${k === 'youtube' || S['has_' + k] ? '' : `<button type="button" class="btn gold" style="white-space:nowrap" data-do="get ${k}">Lấy mã</button>`}</form>`;

function draw() {
  const el = $('#app'), top = el.scrollTop, same = el.dataset.page === page;
  el.innerHTML = PAGES[page](); el.dataset.page = page; el.scrollTop = same ? top : 0;
  const tab = (p, i, l) => `<button data-do="go ${p}" ${page === p ? 'aria-current="page"' : ''}>${ic(i)}<span>${l}</span></button>`;
  $('#nav').innerHTML = `${tab('home', 'home', 'Trang chủ')}${tab('tv', 'tv', 'TV')}<button class="mic" data-do="go nghe" aria-label="Nói với Kiwi">${ic('mic', 28)}</button>${tab('hengio', 'clock', 'Hẹn giờ')}${tab('caidat', 'gear', 'Cài đặt')}`;
  $('#nav').style.display = page === 'nghe' && S.locked ? 'none' : '';
}

function go(p, rest = '') {
  if (page === 'nghe' && p !== 'nghe') native('stop');
  page = p; V.hint = rest;
  if (p === 'huongdan' && rest) V.guide = rest;
  if (p === 'nghe') { V.talk = { phase: 'speak' }; native('start'); }
  if (p === 'hengio' && (S.tvLinked || S.samsung)) native('items').then((i) => { S.items = i; if (page === 'hengio') draw(); }).catch(() => {});
  draw();
}

async function set(k, v) { S = await native('set', { k, v }); }
const plan = () => ({ text: V.text, rec: V.voice === 'rec', secs: V.secs });
const findFiles = async () => { V.files = await native('files', { q: V.q, where: V.where }); };

const DO = {
  go, talk: () => go('nghe', V.hint),
  hush: () => native('stop'), enough: () => native('enough'), yes: () => native('confirm', { yes: true }), no: () => native('confirm', { yes: false }),
  perm: (p) => native('perm', { p }), assistant: () => native('assistant'), voices: () => native('voices'),
  get: (k) => native('web', { url: { gemini: 'https://aistudio.google.com/apikey', groq: 'https://console.groq.com/keys' }[k] }),
  key: (code) => native('tvKey', { code: +code }), off: () => busy('Đang tắt…', async () => { toast(await native('tvOff') ? 'TV đã tắt' : 'TV đang tắt sẵn rồi'); }),
  find: () => { V.code = false; return busy('Đang tìm…', async () => { V.tvs = await native('tvFind'); }); },
  pair: (n) => busy(V.tvs[n].samsung ? 'Chọn Cho phép trên TV…' : 'Đang gọi TV…', async () => { const s = await native('tvPair', V.tvs[n]); if (s.samsung) { S = s; V.tvs = null; toast('Đã nối TV Samsung'); } else V.code = true; }),
  forget: async () => { S = await native('tvForget'); V.tvs = null; draw(); },
  kiwi: () => busy('Đang nối…', async () => { S = await native('tvKiwi'); toast(S.power ? 'Đã nối Kiwi TV' : 'Đã nối, nhưng TV chưa cho Kiwi tự tắt. Thử nối lại.'); if (V.share) DO.share('0'); }),
  share: (on) => busy('Đang bật…', async () => { V.share = (await native('share', { on: on === '1' })) || ''; if (V.share === true) V.share = ''; }),
  pick: (which) => native('pick', { which }), faceReset: async () => { S = await native('faceReset'); draw(); },
  step: (k, by) => { V[k] = Math.max(5, Math.min(k === 'min' ? 600 : 120, V[k] + +by)); draw(); },
  daily: () => { V.daily = !V.daily; draw(); },
  rec: async () => { if (V.rec) { V.rec = false; S = await native('recStop'); } else { await native('recStart'); V.rec = true; } draw(); },
  recPlay: () => native('recPlay'),
  try: () => busy(S.samsung ? 'Đang dựng hình…' : 'Đang gửi…', async () => { await native('itemShow', plan()); toast(`TV sẽ tắt sau ${V.secs} giây`); }),
  add: () => busy('Đang gửi…', async () => {
    await native('itemAdd', { ...plan(), ...(V.mode === 'wait' ? { min: V.min } : { time: V.time, daily: V.daily }) });
    V.text = ''; S = await native('state'); toast(`${S.open}, ${S.me} đặt hẹn rồi ạ`);
  }),
  on: async (id, on) => { S.items = await native('itemOn', { id, on: on === '1' }); draw(); },
  del: async (id) => { S.items = await native('itemDel', { id }); draw(); },
  open: (n) => native('fileOpen', { path: V.files[n].path }), read: (n) => native('fileRead', { path: V.files[n].path }),
  drive: () => native('drive', { q: V.q }),
  video: async (n) => { await native('ytTv', { id: V.vids[n].id }); toast('Đang mở trên TV'); },
  list: () => busy('Đang mở…', async () => { await native('ytTv', { q: V.yq }); toast('Đang mở trên TV'); }),
  voice: async (v) => { await set('voice', v); draw(); await native('voiceTry'); },
  local: async (v = '') => { await set('local', v); await DO.voice(''); },
  more: () => busy('Đang tìm…', async () => { V.more = (await native('voiceFind')).filter((v) => !VOICES.some(([k]) => k === v.id)); if (!V.more.length) toast('Google chưa có thêm giọng nữ Việt'); }),
  swap: async () => { await set('order', S.order.split(',').reverse().join(',')); draw(); },
  flip: async (k) => { await set(k, S[k] === '1' ? '0' : '1'); draw(); },
};

const FORM = {
  ask: (f) => { const text = f.t.value.trim(); if (text) native('ask', { text }); },
  files: (f) => { V.q = f.q.value.trim(); if (V.where === 'drive') return DO.drive(); return busy('Đang tìm…', findFiles); },
  youtube: (f) => {
    V.yq = f.q.value.trim();
    if (!V.yq) return;
    if (S.has_youtube) return busy('Đang tìm…', async () => { V.vids = await native('youtube', { q: V.yq }); });
    if (!S.tvName) return go('tv');
    return DO.list();
  },
  code: (f) => { const code = f.c.value.trim(); return busy('Đang kết nối…', async () => { try { S = await native('tvCode', { code }); V.tvs = null; toast(S.tvLinked ? 'Đã nối TV và Kiwi TV' : 'Đã nối TV'); } finally { V.code = false; } }); },
  key: async (f) => { const v = f.v.value.trim(); if (!v) return; await set(f.dataset.k, v); toast('Đã lưu mã'); draw(); },
};

const fail = (e) => toast(e.message);
// Hình dọc thì hiện trọn, giống trên TV.
document.addEventListener('load', (e) => { if (e.target.matches?.('.screen img') && e.target.naturalHeight > e.target.naturalWidth) e.target.style.objectFit = 'contain'; }, true);
document.addEventListener('click', (e) => {
  const p = e.target.closest('[data-pick]');
  if (p) { V[p.dataset.pick] = p.dataset.v; draw(); if (p.dataset.pick === 'where' && V.files && V.where !== 'drive') busy('Đang tìm…', findFiles); return; }
  const el = e.target.closest('[data-do]');
  if (!el) return;
  const [name, a, ...rest] = el.dataset.do.split(' ');
  Promise.resolve().then(() => name === 'go' ? go(a, rest.join(' ')) : DO[name](a, ...rest)).catch(fail);
});

// ---- Bảng rê: Vuốt thành phím mũi tên, Chuột thành đường đi của con trỏ, giữ nút thì điện thoại thành chuột bay.
let drag = null, line = Promise.resolve();
const press = (code) => { line = line.then(() => native('tvKey', { code })).catch(fail); }; // xếp hàng để phím tới TV đúng thứ tự
const mouse = { x: 0, y: 0, busy: false, async flush() {
  if (this.busy) return;
  this.busy = true;
  // Đợi TV nhận xong mới gửi đoạn kế, phần rê thêm trong lúc đợi thì gộp lại.
  try { for (let x, y; (x = Math.trunc(this.x)) | (y = Math.trunc(this.y));) { this.x -= x; this.y -= y; await native('tvMove', { x, y }); } } catch (e) { this.x = this.y = 0; drag = null; fail(e); } finally { this.busy = false; }
} };
document.addEventListener('pointerdown', (e) => {
  const el = e.target.closest('[data-touch]');
  if (!el || drag) return;
  el.setPointerCapture(e.pointerId);
  drag = { id: e.pointerId, how: el.dataset.touch, x: e.clientX, y: e.clientY, far: 0 };
  if (drag.how === 'air') native('air', { on: true }).catch(fail);
});
document.addEventListener('pointermove', (e) => {
  if (e.pointerId !== drag?.id || drag.how === 'air') return;
  const dx = e.clientX - drag.x, dy = e.clientY - drag.y;
  if (drag.how === 'mouse') { drag.far += Math.hypot(dx, dy); mouse.x += dx * 3; mouse.y += dy * 3; if (drag.far > 10) mouse.flush(); } // bảng rê hẹp hơn màn hình TV nên nhân ba
  else if (Math.max(Math.abs(dx), Math.abs(dy)) < 44) { drag.far = Math.max(drag.far, Math.hypot(dx, dy)); return; }
  else { drag.far = 99; press(Math.abs(dx) > Math.abs(dy) ? dx > 0 ? 22 : 21 : dy > 0 ? 20 : 19); }
  drag.x = e.clientX; drag.y = e.clientY;
});
for (const end of ['pointerup', 'pointercancel']) document.addEventListener(end, (e) => {
  if (e.pointerId !== drag?.id) return;
  const { how, far } = drag; drag = null;
  if (how === 'air') native('air', { on: false }).catch(fail);
  else if (end === 'pointerup' && far <= 10) { mouse.x = mouse.y = 0; how === 'mouse' ? native('tvClick').catch(fail) : press(23); }
});
document.addEventListener('submit', (e) => { e.preventDefault(); const f = e.target; document.activeElement?.blur(); Promise.resolve().then(() => FORM[f.dataset.form](f)).catch(fail); });
document.addEventListener('input', (e) => { const k = e.target.dataset.v; if (k) { V[k] = e.target.value; if (k === 'text') $('#line').textContent = V.text || S.remind; } });
document.addEventListener('change', (e) => { const k = e.target.dataset.set; if (k) set(k, e.target.value).catch(fail); });

native('state').then((s) => { S = s; go(PAGES[location.hash.slice(1)] ? location.hash.slice(1) : 'home'); }).catch(fail);
