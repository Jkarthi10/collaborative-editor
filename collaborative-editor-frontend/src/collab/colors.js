const PALETTE = ['#e6194b', '#3cb44b', '#4363d8', '#f58231', '#911eb4', '#0f9fa8', '#d6338a', '#7a5c00', '#008080', '#6a5acd'];

/** Stable color per user, so someone keeps the same cursor color across sessions. */
export function colorFor(key = '') {
  let hash = 0;
  for (let i = 0; i < key.length; i++) {
    hash = (hash * 31 + key.charCodeAt(i)) | 0;
  }
  return PALETTE[Math.abs(hash) % PALETTE.length];
}
