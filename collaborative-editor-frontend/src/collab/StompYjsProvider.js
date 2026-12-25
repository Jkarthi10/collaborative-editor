import { Client } from '@stomp/stompjs';
import * as Y from 'yjs';
import * as awarenessProtocol from 'y-protocols/awareness';
import { fromBase64, toBase64 } from './base64.js';

const FLUSH_DELAY_MS = 50;       // batch keystrokes into one message
const ECHO_TIMEOUT_MS = 1000;
const ECHO_ATTEMPTS = 3;
const CATCH_UP_DELAY_MS = 1000;

/**
 * Connects a Y.Doc to the Spring Boot STOMP server.
 *
 * The server is CRDT-agnostic: it stores and relays Yjs updates as opaque bytes and gives each
 * one a per-document sequence number. Everything that needs to understand the CRDT happens here.
 *
 *  - Live editing: local updates -> /app/documents/{id}/update; everyone's updates (via Redis on
 *    the server) <- /topic/documents/{id}. Yjs merges them, in any order, without conflicts.
 *  - Sync on (re)connect: download the latest snapshot + the updates after it, merge it into the
 *    local doc, then push whatever the server is missing (offline edits) as a single diff computed
 *    from the server's state vector.
 *  - Missed messages: every update carries its seq. A gap in the sequence triggers a catch-up fetch.
 *  - Presence and cursors: y-protocols awareness, relayed through the same topic.
 *  - Snapshots: when the server asks (every N updates), upload the full state for compaction.
 *
 * status: 'connecting' -> 'syncing' -> 'connected'; 'offline' while disconnected (edits still work).
 */
export class StompYjsProvider {
  constructor({ documentId, doc, wsUrl, token, http, onStatusChange = () => {}, onVersionsChanged = () => {} }) {
    this.documentId = documentId;
    this.doc = doc;
    this.http = http; // axios instance with baseURL .../api and the JWT
    this.awareness = new awarenessProtocol.Awareness(doc);
    this.origin = randomId(); // identifies this tab in broadcasts, so it can recognise its own messages
    this.onStatusChange = onStatusChange;
    this.onVersionsChanged = onVersionsChanged;

    this.status = 'connecting';
    this.synced = false;
    this.syncedSeq = 0; // every update with seq <= syncedSeq has been applied to this.doc
    this.aheadSeqs = new Set(); // received seqs > syncedSeq + 1 (there is a gap before them)
    this.pending = [];
    this.flushTimer = null;
    this.catchUpTimer = null;
    this.echoWaiter = null;
    this.connectionId = 0; // bumped on every connect/disconnect to cancel stale async work
    this.destroyed = false;

    this.client = new Client({
      // The JWT is checked by the server during the WebSocket handshake
      brokerURL: `${wsUrl}?token=${encodeURIComponent(token)}`,
      reconnectDelay: 2000,
      connectionTimeout: 5000, // give up on a handshake that hangs, and retry
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      onConnect: () => this._handleConnect(),
      onWebSocketClose: () => this._handleDisconnect(),
      // The server rejected a frame (e.g. no access); it closes the connection right after this
      onStompError: (frame) => console.error('[collab] STOMP error:', frame.headers.message),
      debug: () => {},
    });

    doc.on('update', this._handleDocUpdate);
    this.awareness.on('update', this._handleAwarenessUpdate);
    if (typeof window !== 'undefined') {
      window.addEventListener('beforeunload', this._handleUnload);
    }
  }

  connect() {
    if (!this.destroyed) this.client.activate();
  }

  /** Simulate going offline / coming back (used by the e2e test; the UI relies on real network loss). */
  disconnect() {
    return this.client.deactivate();
  }

  /**
   * Upload the full document state as a snapshot. Correct by construction: the doc contains every
   * update with seq <= syncedSeq, so loading "snapshot + updates after baseSeq" loses nothing.
   * Returns false if the server already has a newer automatic snapshot.
   */
  async createSnapshot(kind = 'MANUAL', label = null) {
    const baseSeq = this.syncedSeq;
    const data = toBase64(Y.encodeStateAsUpdate(this.doc));
    try {
      await this.http.post(`/documents/${this.documentId}/versions`, { baseSeq, data, kind, label });
      return true;
    } catch (err) {
      if (err.response?.status === 409) return false;
      throw err;
    }
  }

  destroy() {
    if (this.destroyed) return;
    this._flush(); // don't lose the last few keystrokes
    awarenessProtocol.removeAwarenessStates(this.awareness, [this.doc.clientID], 'destroy');
    this.destroyed = true;
    clearTimeout(this.flushTimer);
    clearTimeout(this.catchUpTimer);
    this.doc.off('update', this._handleDocUpdate);
    this.awareness.off('update', this._handleAwarenessUpdate);
    if (typeof window !== 'undefined') {
      window.removeEventListener('beforeunload', this._handleUnload);
    }
    this.awareness.destroy();
    this.client.deactivate();
  }

  // ------------------------------------------------------------------ connection lifecycle

  async _handleConnect() {
    const connectionId = ++this.connectionId;
    this._setStatus('syncing');

    this.client.subscribe(`/topic/documents/${this.documentId}`, (frame) => this._handleMessage(JSON.parse(frame.body)));
    this.client.subscribe('/user/queue/errors', (frame) => console.warn('[collab] server error:', frame.body));

    try {
      // Announce ourselves and ask the others for their presence. Receiving our own message
      // back proves the subscription is live, so nothing broadcast after the state download
      // below can be missed. (Retried, in case the server handled it before the SUBSCRIBE.)
      let echoed = false;
      for (let attempt = 0; attempt < ECHO_ATTEMPTS && !echoed; attempt++) {
        const echo = this._waitForEcho();
        this._sendAwareness([this.doc.clientID], true);
        echoed = await echo;
        if (connectionId !== this.connectionId) return;
      }

      await this._syncWithServer(connectionId);
    } catch (err) {
      console.error('[collab] sync failed, reconnecting', err);
      if (connectionId === this.connectionId) this.client.forceDisconnect();
    }
  }

  async _syncWithServer(connectionId) {
    const { data: state } = await this.http.get(`/documents/${this.documentId}/state`);
    if (connectionId !== this.connectionId) return;

    const serverUpdates = [];
    if (state.snapshot) serverUpdates.push(fromBase64(state.snapshot));
    state.updates.forEach((u) => serverUpdates.push(fromBase64(u.data)));

    const serverDoc = new Y.Doc();
    if (serverUpdates.length > 0) {
      const serverState = Y.mergeUpdates(serverUpdates);
      Y.applyUpdate(serverDoc, serverState);
      Y.applyUpdate(this.doc, serverState, this);
    }

    // Offline edits: everything we have that the server doesn't, as one diff.
    if (!Y.equalSnapshots(Y.snapshot(serverDoc), Y.snapshot(this.doc))) {
      const diff = Y.encodeStateAsUpdate(this.doc, Y.encodeStateVector(serverDoc));
      this._publishUpdate(diff);
    }
    serverDoc.destroy();

    // From here on, local edits are sent as they happen
    this.synced = true;
    this._advanceTo(state.latestSeq);
    this._setStatus('connected');
  }

  _handleDisconnect() {
    this.connectionId++;
    this.synced = false;
    // Unsent updates can be dropped: the next sync re-computes everything the server lacks.
    this.pending = [];
    clearTimeout(this.flushTimer);
    this.flushTimer = null;
    clearTimeout(this.catchUpTimer);
    this.catchUpTimer = null;
    if (this.echoWaiter) this.echoWaiter();

    const others = Array.from(this.awareness.getStates().keys()).filter((id) => id !== this.doc.clientID);
    awarenessProtocol.removeAwarenessStates(this.awareness, others, this);

    if (!this.destroyed) this._setStatus('offline');
  }

  // ------------------------------------------------------------------ incoming messages

  _handleMessage(message) {
    switch (message.type) {
      case 'update':
        if (message.origin !== this.origin) {
          Y.applyUpdate(this.doc, fromBase64(message.data), this);
        }
        this._trackSeq(message.seq);
        if (message.snapshotRequested && message.origin === this.origin) {
          this.createSnapshot('AUTO').catch((err) => console.warn('[collab] snapshot failed', err));
        }
        break;

      case 'awareness':
        if (message.origin === this.origin) {
          if (this.echoWaiter) this.echoWaiter();
          break;
        }
        awarenessProtocol.applyAwarenessUpdate(this.awareness, fromBase64(message.data), this);
        if (message.query) this._sendAwareness([this.doc.clientID], false);
        break;

      case 'snapshot':
        this.onVersionsChanged();
        break;

      default:
        break;
    }
  }

  // ------------------------------------------------------------------ sequence tracking

  _trackSeq(seq) {
    if (seq <= this.syncedSeq) return;
    this.aheadSeqs.add(seq);
    this._drainAhead();
  }

  _advanceTo(seq) {
    if (seq > this.syncedSeq) this.syncedSeq = seq;
    this._drainAhead();
  }

  _drainAhead() {
    for (const seq of this.aheadSeqs) {
      if (seq <= this.syncedSeq) this.aheadSeqs.delete(seq);
    }
    while (this.aheadSeqs.delete(this.syncedSeq + 1)) {
      this.syncedSeq++;
    }
    // A seq after a hole means we missed a broadcast (e.g. Redis hiccup): fetch the hole.
    if (this.aheadSeqs.size > 0 && this.synced) this._scheduleCatchUp();
  }

  _scheduleCatchUp() {
    if (this.catchUpTimer) return;
    this.catchUpTimer = setTimeout(async () => {
      this.catchUpTimer = null;
      if (!this.synced || this.aheadSeqs.size === 0) return;
      const connectionId = this.connectionId;
      try {
        const { data } = await this.http.get(`/documents/${this.documentId}/state`, {
          params: { afterSeq: this.syncedSeq },
        });
        if (connectionId !== this.connectionId) return;
        if (data.updates.length > 0) {
          Y.applyUpdate(this.doc, Y.mergeUpdates(data.updates.map((u) => fromBase64(u.data))), this);
        }
        this._advanceTo(data.latestSeq);
      } catch (err) {
        console.warn('[collab] catch-up failed', err);
      }
    }, CATCH_UP_DELAY_MS);
  }

  // ------------------------------------------------------------------ outgoing messages

  _handleDocUpdate = (update, origin) => {
    // Ignore what we applied from the server, and anything before the first sync
    // (the sync diff already contains all local changes).
    if (origin === this || !this.synced) return;
    this.pending.push(update);
    if (!this.flushTimer) this.flushTimer = setTimeout(this._flush, FLUSH_DELAY_MS);
  };

  _flush = () => {
    clearTimeout(this.flushTimer);
    this.flushTimer = null;
    if (this.pending.length === 0) return;
    const update = this.pending.length === 1 ? this.pending[0] : Y.mergeUpdates(this.pending);
    this.pending = [];
    if (this.synced && this.client.connected) this._publishUpdate(update);
  };

  _publishUpdate(update) {
    this.client.publish({
      destination: `/app/documents/${this.documentId}/update`,
      body: JSON.stringify({ origin: this.origin, data: toBase64(update) }),
    });
  }

  _handleAwarenessUpdate = ({ added, updated, removed }, origin) => {
    if (origin === this) return; // came from the server
    const changed = added.concat(updated, removed).filter((id) => id === this.doc.clientID);
    if (changed.length > 0) this._sendAwareness(changed, false);
  };

  _sendAwareness(clients, query) {
    if (!this.client.connected) return;
    this.client.publish({
      destination: `/app/documents/${this.documentId}/awareness`,
      body: JSON.stringify({
        origin: this.origin,
        data: toBase64(awarenessProtocol.encodeAwarenessUpdate(this.awareness, clients)),
        query,
      }),
    });
  }

  _waitForEcho() {
    return new Promise((resolve) => {
      const timer = setTimeout(() => {
        this.echoWaiter = null;
        resolve(false);
      }, ECHO_TIMEOUT_MS);
      this.echoWaiter = () => {
        clearTimeout(timer);
        this.echoWaiter = null;
        resolve(true);
      };
    });
  }

  _handleUnload = () => {
    // Tell the others right away instead of letting our cursor linger for 30s
    awarenessProtocol.removeAwarenessStates(this.awareness, [this.doc.clientID], 'window unload');
  };

  _setStatus(status) {
    if (this.status === status) return;
    this.status = status;
    this.onStatusChange(status);
  }
}

function randomId() {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) return crypto.randomUUID();
  return Math.random().toString(36).slice(2) + Date.now().toString(36);
}
