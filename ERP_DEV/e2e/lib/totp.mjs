// Authenticator-app codes (RFC 6238: SHA-1, 30 s, 6 digits) from the base32 setup key Auth0 shows at enrolment.
// Our own few lines on Node crypto instead of a library (D-403).
import { createHmac } from "node:crypto";

export function base32ToBytes(key) {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  const clean = key.toUpperCase().replace(/[\s=-]/g, "");
  let bits = "";
  for (const ch of clean) {
    const v = alphabet.indexOf(ch);
    if (v < 0) throw new Error("The setup key is not base32");
    bits += v.toString(2).padStart(5, "0");
  }
  const bytes = [];
  for (let i = 0; i + 8 <= bits.length; i += 8) bytes.push(parseInt(bits.slice(i, i + 8), 2));
  return Buffer.from(bytes);
}

export function totp(key, timeMs = Date.now(), step = 30, digits = 6) {
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(Math.floor(timeMs / 1000 / step)));
  const h = createHmac("sha1", base32ToBytes(key)).update(counter).digest();
  const o = h[h.length - 1] & 0xf;
  const n = ((h[o] & 0x7f) << 24) | (h[o + 1] << 16) | (h[o + 2] << 8) | h[o + 3];
  return String(n % 10 ** digits).padStart(digits, "0");
}

/** Milliseconds until the next 30-second window: Auth0 refuses a code used twice, so a second sign-in waits. */
export function msToNextWindow(timeMs = Date.now(), step = 30) {
  return step * 1000 - (timeMs % (step * 1000));
}
