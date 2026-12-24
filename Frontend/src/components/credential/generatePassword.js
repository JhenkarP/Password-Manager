export const MIN_PASSWORD_LENGTH = 8;
export const MAX_PASSWORD_LENGTH = 64;

const CHARACTER_SETS = {
  uppercase: "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
  lowercase: "abcdefghijklmnopqrstuvwxyz",
  numbers: "0123456789",
  symbols: "!@#$%^&*()_+-=[]{}|;:,.<>?",
};

/** Creates a random password with Web Crypto, containing at least one character of every enabled type. */
export function generatePassword(length, options) {
  if (!Number.isInteger(length) || length < MIN_PASSWORD_LENGTH || length > MAX_PASSWORD_LENGTH) {
    throw new RangeError("Password length must be between 8 and 64.");
  }

  const groups = Object.entries(CHARACTER_SETS)
    .filter(([name]) => options[name])
    .map(([, characters]) => characters);
  if (!groups.length) {
    throw new RangeError("Select at least one character type.");
  }

  const alphabet = groups.join("");
  const limit = 256 - (256 % alphabet.length);
  const byte = new Uint8Array(1);
  let password;
  // Reject biased byte values and whole candidates missing any selected group.
  do {
    password = "";
    while (password.length < length) {
      globalThis.crypto.getRandomValues(byte);
      if (byte[0] < limit) password += alphabet[byte[0] % alphabet.length];
    }
  } while (!groups.every((group) => [...password].some((char) => group.includes(char))));

  return password;
}
