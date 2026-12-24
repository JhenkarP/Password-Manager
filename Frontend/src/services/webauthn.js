// src/services/webauthn.js
// Converts between the JSON the server sends and the binary types the browser's passkey API needs.

/** Decodes base64url text into raw bytes. */
const toBuffer = (base64Url) => {
  const padded = base64Url + "=".repeat((4 - (base64Url.length % 4)) % 4);
  const binary = atob(padded.replace(/-/g, "+").replace(/_/g, "/"));
  return Uint8Array.from(binary, (c) => c.charCodeAt(0)).buffer;
};

/** Encodes raw bytes as base64url text. */
const toBase64Url = (buffer) => {
  let binary = "";
  new Uint8Array(buffer).forEach((b) => {
    binary += String.fromCharCode(b);
  });
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};

/** Turns the credential ids in a list of passkey descriptors from text into bytes. */
const withBinaryIds = (descriptors = []) =>
  descriptors.map((d) => ({ ...d, id: toBuffer(d.id) }));

/** Tells whether this browser can create and use passkeys. */
export const passkeysSupported = () =>
  typeof window !== "undefined" &&
  !!window.PublicKeyCredential &&
  !!navigator.credentials;

/** Asks the browser to create a passkey; returns the JSON the server verifies. */
export async function createPasskey(options) {
  const publicKey = options.publicKey ?? options;
  const credential = await navigator.credentials.create({
    publicKey: {
      ...publicKey,
      challenge: toBuffer(publicKey.challenge),
      user: { ...publicKey.user, id: toBuffer(publicKey.user.id) },
      excludeCredentials: withBinaryIds(publicKey.excludeCredentials),
    },
  });
  if (!credential) throw new Error("No passkey was created.");

  const { response } = credential;
  return {
    id: credential.id,
    rawId: toBase64Url(credential.rawId),
    type: credential.type,
    authenticatorAttachment: credential.authenticatorAttachment ?? undefined,
    clientExtensionResults: credential.getClientExtensionResults(),
    response: {
      clientDataJSON: toBase64Url(response.clientDataJSON),
      attestationObject: toBase64Url(response.attestationObject),
      transports: response.getTransports ? response.getTransports() : [],
    },
  };
}

/** Asks the browser to prove possession of a passkey; returns the JSON the server verifies. */
export async function getPasskey(options) {
  const publicKey = options.publicKey ?? options;
  const credential = await navigator.credentials.get({
    publicKey: {
      ...publicKey,
      challenge: toBuffer(publicKey.challenge),
      allowCredentials: withBinaryIds(publicKey.allowCredentials),
    },
  });
  if (!credential) throw new Error("No passkey was provided.");

  const { response } = credential;
  return {
    id: credential.id,
    rawId: toBase64Url(credential.rawId),
    type: credential.type,
    authenticatorAttachment: credential.authenticatorAttachment ?? undefined,
    clientExtensionResults: credential.getClientExtensionResults(),
    response: {
      clientDataJSON: toBase64Url(response.clientDataJSON),
      authenticatorData: toBase64Url(response.authenticatorData),
      signature: toBase64Url(response.signature),
      userHandle: response.userHandle ? toBase64Url(response.userHandle) : null,
    },
  };
}

/** Turns browser and server errors into a sentence a person can act on. */
export function passkeyErrorMessage(err, fallback = "Something went wrong with your passkey.") {
  if (err?.name === "NotAllowedError") return "The passkey request was cancelled or timed out.";
  if (err?.name === "InvalidStateError") return "This device already has a passkey for your account.";
  if (err?.name === "SecurityError") return "Passkeys need a secure address (HTTPS or localhost).";
  const data = err?.response?.data;
  if (typeof data === "string" && data) return data;
  return fallback;
}
