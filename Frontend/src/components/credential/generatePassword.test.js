import assert from "node:assert/strict";
import { test } from "node:test";
import { generatePassword } from "./generatePassword.js";

test("includes all selected groups at the shortest supported length", () => {
  const password = generatePassword(8, {
    uppercase: true,
    lowercase: true,
    numbers: true,
    symbols: true,
  });

  assert.equal(password.length, 8);
  assert.match(password, /[A-Z]/);
  assert.match(password, /[a-z]/);
  assert.match(password, /[0-9]/);
  assert.match(password, /[^A-Za-z0-9]/);
});

test("uses only enabled characters at the longest supported length", () => {
  const password = generatePassword(64, { numbers: true });

  assert.match(password, /^[0-9]{64}$/);
});

test("rejects biased random bytes and candidates missing a selected group", (t) => {
  const draws = [255, ...Array(15).fill(0), 26];
  t.mock.method(globalThis.crypto, "getRandomValues", (bytes) => {
    assert.ok(draws.length > 0);
    bytes[0] = draws.shift();
    return bytes;
  });

  // First candidate is all uppercase. The next has one digit and seven letters.
  assert.equal(
    generatePassword(8, { uppercase: true, numbers: true }),
    "AAAAAAA0",
  );
});

test("rejects empty options and invalid lengths", () => {
  assert.throws(() => generatePassword(16, {}), /select at least one/i);
  for (const length of [7, 8.5, 65]) {
    assert.throws(() => generatePassword(length, { numbers: true }), RangeError);
  }
});
