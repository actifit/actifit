import fs from 'fs'
import { qualityCheck } from './quality.mjs'
const [,, stringsPath, repliesPath, outFull, outSmall] = process.argv
const S = JSON.parse(fs.readFileSync(stringsPath, 'utf8'))
const replies = JSON.parse(fs.readFileSync(repliesPath, 'utf8'))
let seed = 42; const rnd = () => (seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648
const pick = (a) => a[Math.floor(rnd() * a.length)]
const fmt = (t, a) => t.replace(/%(\d)\$[ds]/g, (m, i) => String(a[+i - 1]))
const body = (head, detail, join) => head + (detail ? ' ' + detail : '') + ' — ' + join + ': actifit.io/arena #actifit #actifitarena'
const cases = { spec: [], prefill: [], strings: [], replies: [], synth: [] }
cases.spec.push(...[
  'Planks felt much easier today, my core is finally getting stronger after two weeks!', 'Rainy walk today but got my steps in',
  'soooooo good today, really proud of finishing it all', 'Oggi mi sono allenato molto e mi sento davvero bene', 'hi',
  'hello hello gm test hi hey hello gm test hi', 'Nice post, thanks for sharing, keep it up! Great work',
  'lorem ipsum dolor sit amet consectetur adipiscing elit sed do', 'asdf qwer zxcv asdfgh jkl qwerty uiop hjkl fghj',
  'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', 'great great great great great great great great', 'xkcd bcdf ghjkl mnpq rstvw xzbc dfgh brrr',
  'baeiou teaoui miaeou souiea luoeai riaeou', '🔥🔥🔥💪💪💪 #actifit #fitness #hive @friend https://example.com/x',
  'Property values and liberty matter less than a good workout every morning', '오늘 스트레칭이 정말 시원했어요 내일도 꼭 할게요',
  '今天的拉伸感觉很好，明天继续坚持锻炼身体', 'आज की सैर बहुत अच्छी रही और मैंने अपने कदम पूरे किए', '今天很好', '오늘 운동 완료! 기분 좋아요', '운동 완료',
  'йцукен фывапр ячсмит йцукен фыва', 'Сегодня хорошо потренировался, ноги устали но настроение отличное', 'Nice post my friend, very good buddy',
  'Sed ut perspiciatis unde omnis iste natus error sit voluptatem', 'Glad I made it this week', 'Yay! I did it, thank you', 'Wow thanks so much guys',
  'nice good great cool thanks', 'it is me on it', 'go go go go go', 'asdf qwer zxcv hjkl uiop', '今天跑步十公里感觉很', '今天跑步十公里感觉很好',
  'Finished my 5k run this morning before work ✅ legs ok', 'ÉÉÉÉ İstanbul’da koştum bugün harika hissediyorum', 'ſtrong KELVIN test ǅ word', '', '   ',
  'Visit www.example.com/foo and https://x.io/a?b=c for more details about my run today', '[my run](https://x.com) ![img](https://i.imgur.com/a.png) was great fun today folks',
  'a\u0301b\u0301c\u0301 d\u0301e\u0301 cafe\u0301 nai\u0308ve re\u0301sume\u0301 workout went well', '👋🏽 hello 👨‍👩‍👧 family walk in the park was really lovely today',
  'Day 3/14 ✅ Hold Strong routine. My plank went way longer today and I feel so much stronger now — Join me: actifit.io/arena #actifit #actifitarena',
  'Day 3/14 ✅ Hold Strong routine (Hard) — Join me: actifit.io/arena #actifit #actifitarena My plank went way longer today and I feel stronger',
  'Day 3/14 ✅ Комплекс Hold Strong. — Join me: actifit.io/arena #actifit #actifitarena'])
const titles = ['14-Day Mobility Challenge', 'Hold Strong', 'Weekly Global Top-N', 'Daily Focus Goal', 'daily goal', 'Monthly Live-Ops Event', 'Weekend Warrior', 'Season Ladder',
  'Eighty Character Official Arena Title For Testing The Prefill Head Limits Ok Yes', 'Move More! Challenge', 'Stretch. Breathe. Repeat', 'Plank: 30 Days']
const details = ['', 'Plank Ladder · Standard', 'Hip Flow', 'Wall Sit Hold · Hard', 'Core Basics · Easy', 'Hip Flow (Easy)',
  // routine titles (the bot's routine files): stripped whatever their punctuation or length
  'Hold Strong routine (Standard)', 'Hold Strong routine!', 'Hold Strong routine (Hard).', 'Rutina Hold Strong (Fácil)',
  'Hold Strong 루틴!', '14-Day Mobility routine.', 'HOLD STRONG ROUTINE?!', 'Hold Strong routine' + '!'.repeat(80),
  'Hold Strong 练习（困难）。', 'Hold Strong routine (Hard)…',
  // title + level in any order and separator; user text inside the brackets is the user's
  'Hold Strong routine · Hard', 'Hold Strong routine - Easy', 'Hard · Hold Strong routine', '💪 Hold Strong routine (Standard) 💪',
  'Hold Strong routine (my plank felt great today, longest hold yet)', 'Hold Strong routine (Hard) my plank felt great today!']
// the app's own level labels, as Android writes them next to the routine title
const levelDetails = (m) => ['arena_level_easy', 'arena_level_standard', 'arena_level_hard'].filter((k) => m[k])
  .flatMap((k) => ['Hold Strong routine (' + m[k] + ')', 'Hold Strong routine · ' + m[k] + '!'])
const days = [[1, 14], [3, 6], [14, 14], [12, 30]]
for (const loc of Object.keys(S)) {
  const m = S[loc]; if (!m.arena_share_head) continue
  const pool = Object.values(m).filter((t) => t.length > 15 && t.length < 200)
  for (const key of ['arena_share_head', 'arena_share_head_session']) for (const t of titles) for (const d of [...details, ...levelDetails(m)]) {
    const [n, tot] = pick(days); const P = body(fmt(m[key], [n, tot, t]), d, m.arena_share_join)
    cases.prefill.push(P, P + '\n' + P, P + ' ' + pick(pool), pick(pool) + '\n' + P, pick(pool) + ' ' + P, P + '\n' + pick(['hi', 'great', 'done today', 'Nice', '💪💪', '#fitness']))
  }
}
for (const loc of Object.keys(S)) for (const t of Object.values(S[loc])) cases.strings.push(t)
cases.replies.push(...replies)
const words = [].concat(...Object.values(S.values).slice(0, 400).map((t) => t.split(/\s+/))).filter(Boolean)
const junk = ['asdf', 'qwerty', 'zxcvb', 'hjkl', 'aaaa', 'lol', 'gm', '🔥', '💪🏻', '#hive', '@bob', 'https://x.co/y', 'www.a.io', 'йцукен', '今天', '좋아요', 'हाँ', 'xkcd', 'brrrr', 'lorem', 'ipsum']
for (let i = 0; i < 3000; i++) {
  const n = 1 + Math.floor(rnd() * 14); const a = []
  for (let k = 0; k < n; k++) a.push(rnd() < 0.7 ? pick(words) : pick(junk))
  cases.synth.push(a.join(rnd() < 0.8 ? ' ' : ''))
}
const rows = []
for (const [src, list] of Object.entries(cases)) for (const t of list) { const r = qualityCheck(t); rows.push({ s: src, t, r: r.ok ? '' : r.reason }) }
fs.writeFileSync(outFull, rows.map((x) => JSON.stringify(x)).join('\n') + '\n')
const stat = {}; for (const x of rows) { const k = x.s + ':' + (x.r || 'ok'); stat[k] = (stat[k] || 0) + 1 }
console.log(rows.length, stat)
// committed sample: all spec cases, 2.5% of the prefill cases, 6% of the rest (under 400 chars)
seed = 7
const small = rows.filter((x) => x.s === 'spec' || (x.s === 'prefill' && rnd() < 0.025) || (x.s !== 'prefill' && x.t.length < 400 && rnd() < 0.06))
fs.writeFileSync(outSmall, small.map((x) => JSON.stringify({ t: x.t, r: x.r })).join('\n') + '\n')
console.log('small', small.length, fs.statSync(outSmall).size)
