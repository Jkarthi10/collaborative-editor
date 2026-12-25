import * as Y from 'yjs';
import { fromBase64 } from './base64.js';

/** Name of the Y.Text that holds the document body (shared by editor, previews and restore). */
export const TEXT_NAME = 'content';

/** Load a stored version and return its content as a Quill delta. */
export async function loadVersionDelta(http, documentId, versionId) {
  const { data: version } = await http.get(`/documents/${documentId}/versions/${versionId}`);
  const versionDoc = new Y.Doc();
  Y.applyUpdate(versionDoc, fromBase64(version.data));
  const delta = versionDoc.getText(TEXT_NAME).toDelta();
  versionDoc.destroy();
  return { version, delta };
}

/**
 * Restore = a new edit that replaces the current content with the old one.
 * History is never rewritten: the restore is an ordinary update, so it reaches every client
 * (and offline clients merge it like any other edit), and it can itself be undone by restoring
 * the "before restore" version.
 */
export function replaceContent(doc, delta) {
  const text = doc.getText(TEXT_NAME);
  doc.transact(() => {
    text.delete(0, text.length);
    text.applyDelta(delta);
  }, 'restore');
}
