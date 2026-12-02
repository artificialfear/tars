// Minimal MessagePack encoder/decoder: just what Fish Audio's live TTS WebSocket needs
// (maps with string keys, strings, numbers, booleans, null, arrays, binary).

const te = new TextEncoder(), td = new TextDecoder();

export function encode(value) {
  const out = [];
  const u8 = (b) => out.push(b & 0xff);
  const u16 = (n) => { u8(n >> 8); u8(n); };
  const u32 = (n) => { u8(n >>> 24); u8(n >>> 16); u8(n >>> 8); u8(n); };
  const bytes = (b) => { for (const x of b) out.push(x); };
  const enc = (v) => {
    if (v === null || v === undefined) return u8(0xc0);
    if (v === true) return u8(0xc3);
    if (v === false) return u8(0xc2);
    if (typeof v === "number") {
      if (Number.isInteger(v) && v >= 0 && v < 2 ** 32) {
        if (v < 128) return u8(v);
        if (v < 256) { u8(0xcc); return u8(v); }
        if (v < 65536) { u8(0xcd); return u16(v); }
        u8(0xce); return u32(v);
      }
      if (Number.isInteger(v) && v < 0 && v >= -32) return u8(0xe0 | (v + 32));
      if (Number.isInteger(v) && v >= -(2 ** 31) && v < 0) { u8(0xd2); return u32(v >>> 0); }
      const dv = new DataView(new ArrayBuffer(8)); dv.setFloat64(0, v);
      u8(0xcb); return bytes(new Uint8Array(dv.buffer));
    }
    if (typeof v === "string") {
      const b = te.encode(v), n = b.length;
      if (n < 32) u8(0xa0 | n); else if (n < 256) { u8(0xd9); u8(n); } else if (n < 65536) { u8(0xda); u16(n); } else { u8(0xdb); u32(n); }
      return bytes(b);
    }
    if (v instanceof Uint8Array || v instanceof ArrayBuffer) {
      const b = v instanceof Uint8Array ? v : new Uint8Array(v), n = b.length;
      if (n < 256) { u8(0xc4); u8(n); } else if (n < 65536) { u8(0xc5); u16(n); } else { u8(0xc6); u32(n); }
      return bytes(b);
    }
    if (Array.isArray(v)) {
      const n = v.length;
      if (n < 16) u8(0x90 | n); else if (n < 65536) { u8(0xdc); u16(n); } else { u8(0xdd); u32(n); }
      return v.forEach(enc);
    }
    if (typeof v === "object") {
      const keys = Object.keys(v).filter((k) => v[k] !== undefined), n = keys.length;
      if (n < 16) u8(0x80 | n); else if (n < 65536) { u8(0xde); u16(n); } else { u8(0xdf); u32(n); }
      for (const k of keys) { enc(k); enc(v[k]); }
      return;
    }
    throw new Error("msgpack: can't encode " + typeof v);
  };
  enc(value);
  return new Uint8Array(out);
}

export function decode(buf) {
  const b = buf instanceof Uint8Array ? buf : new Uint8Array(buf);
  const dv = new DataView(b.buffer, b.byteOffset, b.byteLength);
  let p = 0;
  const str = (n) => { const s = td.decode(b.subarray(p, p + n)); p += n; return s; };
  const bin = (n) => { const s = b.slice(p, p + n); p += n; return s; };
  const arr = (n) => { const a = []; for (let i = 0; i < n; i++) a.push(dec()); return a; };
  const map = (n) => { const o = {}; for (let i = 0; i < n; i++) { const k = dec(); o[k] = dec(); } return o; };
  const dec = () => {
    const t = b[p++];
    if (t < 0x80) return t;
    if (t >= 0xe0) return t - 256;
    if ((t & 0xf0) === 0x80) return map(t & 0x0f);
    if ((t & 0xf0) === 0x90) return arr(t & 0x0f);
    if ((t & 0xe0) === 0xa0) return str(t & 0x1f);
    let v;
    switch (t) {
      case 0xc0: return null;
      case 0xc2: return false;
      case 0xc3: return true;
      case 0xc4: v = b[p]; p += 1; return bin(v);
      case 0xc5: v = dv.getUint16(p); p += 2; return bin(v);
      case 0xc6: v = dv.getUint32(p); p += 4; return bin(v);
      case 0xca: v = dv.getFloat32(p); p += 4; return v;
      case 0xcb: v = dv.getFloat64(p); p += 8; return v;
      case 0xcc: return b[p++];
      case 0xcd: v = dv.getUint16(p); p += 2; return v;
      case 0xce: v = dv.getUint32(p); p += 4; return v;
      case 0xcf: v = Number(dv.getBigUint64(p)); p += 8; return v;
      case 0xd0: v = dv.getInt8(p); p += 1; return v;
      case 0xd1: v = dv.getInt16(p); p += 2; return v;
      case 0xd2: v = dv.getInt32(p); p += 4; return v;
      case 0xd3: v = Number(dv.getBigInt64(p)); p += 8; return v;
      case 0xd9: v = b[p]; p += 1; return str(v);
      case 0xda: v = dv.getUint16(p); p += 2; return str(v);
      case 0xdb: v = dv.getUint32(p); p += 4; return str(v);
      case 0xdc: v = dv.getUint16(p); p += 2; return arr(v);
      case 0xdd: v = dv.getUint32(p); p += 4; return arr(v);
      case 0xde: v = dv.getUint16(p); p += 2; return map(v);
      case 0xdf: v = dv.getUint32(p); p += 4; return map(v);
      default: throw new Error("msgpack: unsupported type 0x" + t.toString(16));
    }
  };
  return dec();
}
