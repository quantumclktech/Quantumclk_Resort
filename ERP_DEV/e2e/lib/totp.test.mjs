// RFC 6238 Appendix B test vectors (SHA-1 secret "12345678901234567890", 8 digits there; the last 6 digits here).
import { test } from "node:test";
import assert from "node:assert/strict";
import { base32ToBytes, msToNextWindow, totp } from "./totp.mjs";

const KEY = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"; // base32 of "12345678901234567890"

test("decodes base32 with spaces, lower case and padding", () => {
  assert.equal(base32ToBytes("gezd gnbv gy3t qojq gezd gnbv gy3t qojq====").toString(), "12345678901234567890");
});

test("matches the RFC 6238 SHA-1 vectors", () => {
  assert.equal(totp(KEY, 59 * 1000, 30, 8), "94287082");
  assert.equal(totp(KEY, 1111111109 * 1000, 30, 8), "07081804");
  assert.equal(totp(KEY, 1234567890 * 1000, 30, 8), "89005924");
  assert.equal(totp(KEY, 2000000000 * 1000, 30, 8), "69279037");
  assert.equal(totp(KEY, 59 * 1000), "287082");
});

test("time to the next window", () => {
  assert.equal(msToNextWindow(30_000), 30_000);
  assert.equal(msToNextWindow(59_000), 1_000);
});

test("a key that is not base32 is refused", () => {
  assert.throws(() => base32ToBytes("not!base32"), /not base32/);
});
