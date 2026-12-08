// Reads jszhuyin's database.data (binary trie, format documented in its
// database_builder.js / jszhuyin_data_pack.js) and writes:
//   zhuyin syllables (space-separated)\tphrase\tscore
const fs = require('fs');
const buf = fs.readFileSync(process.argv[2]);
const TONES = { 1: '', 2: 'ˊ', 3: 'ˇ', 4: 'ˋ', 5: '˙' };
function decodeSyl(code) {
  const g1 = (code & 0x7e00) >> 9, g2 = (code & 0x0180) >> 7, g3 = (code & 0x0078) >> 3, t = code & 7;
  let s = '';
  if (g1) s += String.fromCharCode(0x3105 - 1 + g1);
  if (g2) s += String.fromCharCode(0x3127 - 1 + g2);
  if (g3) s += String.fromCharCode(0x311A - 1 + g3);
  return s + (TONES[t] || '');
}
const out = [];
function readPack(off, lenWords) {
  const end = off + lenWords * 2, len = buf.readUInt16LE(off) & 0x0f;
  let p = off + 2;
  const res = [];
  while (p + 4 + len * 2 <= end) {
    const score = buf.readFloatLE(p);
    let str = '';
    for (let i = 0; i < len; i++) { const c = buf.readUInt16LE(p + 4 + i * 2); if (c) str += String.fromCharCode(c); }
    res.push([str, score]);
    p += (len + 2) * 2;
  }
  return res;
}
const stack = [[0, []]];
while (stack.length) {
  const [addr, keys] = stack.pop();
  const nKeys = buf.readUInt16LE(addr), contentLen = buf.readUInt16LE(addr + 2);
  let p = addr + 4;
  if (contentLen) {
    const syl = keys.map(decodeSyl).join(' ');
    for (const [str, sc] of readPack(p, contentLen)) out.push(`${syl}\t${str}\t${sc.toFixed(4)}`);
    p += contentLen * 2;
  }
  const ptr = p + nKeys * 2;
  for (let i = 0; i < nKeys; i++) stack.push([buf.readUInt32LE(ptr + i * 4), keys.concat(buf.readUInt16LE(p + i * 2))]);
}
fs.writeFileSync(process.argv[3], out.join('\n') + '\n');
console.log(out.length);
