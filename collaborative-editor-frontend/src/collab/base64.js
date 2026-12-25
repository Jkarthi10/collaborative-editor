// Yjs updates are binary (Uint8Array); STOMP/JSON carries them as base64 strings.

export function toBase64(bytes) {
  let binary = '';
  const chunkSize = 0x8000; // avoid "too many arguments" on large updates
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunkSize));
  }
  return btoa(binary);
}

export function fromBase64(base64) {
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}
