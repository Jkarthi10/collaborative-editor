/**
 * End-to-end test of the collaboration protocol, using the real StompYjsProvider from Node.
 *
 * Two users connect to two DIFFERENT backend instances, so every edit has to travel through
 * Redis Pub/Sub to reach the other side.
 *
 *   1. start Postgres + Redis           docker compose up -d
 *   2. start two backend instances      SERVER_PORT=8081 SNAPSHOT_EVERY_UPDATES=5 java -jar app.jar
 *                                       SERVER_PORT=8082 SNAPSHOT_EVERY_UPDATES=5 java -jar app.jar
 *   3. run                              npm run test:e2e -- http://localhost:8081 http://localhost:8082
 *
 * Requires Node 22+ (built-in WebSocket).
 */
import axios from 'axios';
import { Client } from '@stomp/stompjs';
import * as Y from 'yjs';
import { StompYjsProvider } from '../src/collab/StompYjsProvider.js';
import { TEXT_NAME, loadVersionDelta, replaceContent } from '../src/collab/versions.js';

const [API_1 = 'http://localhost:8081', API_2 = 'http://localhost:8082'] = process.argv.slice(2);
const wsUrlFor = (api) => api.replace(/^http/, 'ws') + '/ws';
const runId = Date.now().toString(36);

let failures = 0;
const clients = [];

function check(label, condition, detail = '') {
  if (condition) {
    console.log(`  ✔ ${label}`);
  } else {
    failures++;
    console.log(`  ✘ ${label}${detail ? `\n      ${detail}` : ''}`);
  }
}

async function waitFor(condition, label, timeoutMs = 8000) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    if (await condition()) return true;
    await sleep(50);
  }
  console.log(`    (timed out after ${timeoutMs}ms waiting for: ${label})`);
  return false;
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function httpFor(api, token) {
  return axios.create({ baseURL: `${api}/api`, headers: { Authorization: `Bearer ${token}` } });
}

async function register(api, name) {
  const email = `${name}-${runId}@e2e.test`;
  const { data } = await axios.post(`${api}/api/auth/register`, { username: name, email, password: 'password123' });
  return { name, email, token: data.token };
}

async function openClient({ api, user, documentId, connect = true }) {
  const doc = new Y.Doc();
  const provider = new StompYjsProvider({
    documentId,
    doc,
    wsUrl: wsUrlFor(api),
    token: user.token,
    http: httpFor(api, user.token),
  });
  provider.awareness.setLocalStateField('user', { name: user.name, color: '#3366ff' });
  const client = { name: user.name, api, doc, text: doc.getText(TEXT_NAME), provider };
  clients.push(client);
  if (connect) {
    provider.connect();
    await waitFor(() => provider.status === 'connected', `${user.name} connected`);
  }
  return client;
}

const peerNames = (client) =>
  Array.from(client.provider.awareness.getStates().values()).map((state) => state.user?.name).filter(Boolean);

/** Opens a raw STOMP connection and resolves with the first ERROR (or null if none in 1.5s). */
function rawStomp(api, token, action) {
  return new Promise((resolve) => {
    let settled = false;
    const finish = (value) => {
      if (settled) return;
      settled = true;
      stomp.deactivate();
      resolve(value);
    };
    const stomp = new Client({
      brokerURL: `${wsUrlFor(api)}?token=${token}`,
      reconnectDelay: 0,
      debug: () => {},
      onConnect: () => {
        action(stomp);
        setTimeout(() => finish(null), 1500);
      },
      onStompError: (frame) => finish(frame.headers.message || 'ERROR'),
      onWebSocketClose: (evt) => finish(`closed (${evt.code})`),
    });
    stomp.activate();
  });
}

function handshakeWith(token) {
  return new Promise((resolve) => {
    const socket = new WebSocket(`${wsUrlFor(API_1)}?token=${token}`, ['v12.stomp']);
    socket.onopen = () => {
      socket.close();
      resolve('opened');
    };
    socket.onerror = () => resolve('rejected');
  });
}

async function main() {
  console.log(`Instances: ${API_1}  ${API_2}\n`);

  console.log('Setup');
  const alice = await register(API_1, 'alice');
  const bob = await register(API_2, 'bob');
  const eve = await register(API_1, 'eve');
  const { data: created } = await httpFor(API_1, alice.token).post('/documents', { title: `E2E ${runId}` });
  const documentId = created.id;
  await httpFor(API_2, bob.token).get(`/documents/${documentId}`); // bob opens the shared link
  const { data: bobsDocs } = await httpFor(API_2, bob.token).get('/documents');
  check('opening the link adds the document to the dashboard', bobsDocs.some((d) => d.id === documentId && d.role === 'EDITOR'));

  const a = await openClient({ api: API_1, user: alice, documentId });
  const b = await openClient({ api: API_2, user: bob, documentId });
  check('alice connected to instance 1, bob to instance 2', a.provider.status === 'connected' && b.provider.status === 'connected');

  console.log('\nPresence (awareness)');
  await waitFor(() => peerNames(a).includes('bob') && peerNames(b).includes('alice'), 'presence');
  check('alice sees bob and bob sees alice', peerNames(a).includes('bob') && peerNames(b).includes('alice'),
    `alice sees ${peerNames(a)}, bob sees ${peerNames(b)}`);
  a.provider.awareness.setLocalStateField('cursor', { anchor: 'x', head: 'y' });
  await waitFor(() => b.provider.awareness.getStates().get(a.doc.clientID)?.cursor, 'cursor');
  check("bob receives alice's cursor", !!b.provider.awareness.getStates().get(a.doc.clientID)?.cursor);

  console.log('\nReal-time sync across instances (Redis Pub/Sub)');
  a.text.insert(0, 'Hello from Alice. ');
  await waitFor(() => b.text.toString().includes('Hello from Alice.'), 'bob gets alice edit');
  check('edit on instance 1 reaches a client on instance 2', b.text.toString().includes('Hello from Alice.'));

  console.log('\nConcurrent edits (CRDT merge)');
  for (let i = 0; i < 20; i++) {
    a.text.insert(0, `a${i};`);
    b.text.insert(0, `b${i};`);
    if (i % 5 === 0) await sleep(20);
  }
  await waitFor(() => a.text.toString() === b.text.toString(), 'convergence');
  const merged = a.text.toString();
  const allPresent = Array.from({ length: 20 }, (_, i) => merged.includes(`a${i};`) && merged.includes(`b${i};`)).every(Boolean);
  check('both replicas converge to the same text', a.text.toString() === b.text.toString());
  check('no edit is lost (40 concurrent inserts at the same position)', allPresent);

  console.log('\nOffline edits sync on reconnect');
  await b.provider.disconnect();
  await waitFor(() => b.provider.status === 'offline', 'bob offline');
  b.text.insert(b.text.length, ' [bob offline edit]');
  a.text.insert(0, '[alice while bob offline] ');
  await sleep(500);
  check('bob is really offline (has not received alice\'s edit)', !b.text.toString().includes('[alice while bob offline]'));
  b.provider.connect();
  await waitFor(() => b.provider.status === 'connected', 'bob reconnected');
  await waitFor(() => a.text.toString() === b.text.toString(), 'convergence after reconnect');
  check("alice receives bob's offline edit", a.text.toString().includes('[bob offline edit]'));
  check("bob receives the edit made while he was offline", b.text.toString().includes('[alice while bob offline]'));
  check('replicas identical after reconnect', a.text.toString() === b.text.toString());

  console.log('\nMissed broadcast is detected by seq gap and fetched');
  const realHandler = b.provider._handleMessage.bind(b.provider);
  let dropped = false;
  b.provider._handleMessage = (message) => {
    if (!dropped && message.type === 'update' && message.origin === a.provider.origin) {
      dropped = true; // simulate a lost message
      return;
    }
    realHandler(message);
  };
  a.text.insert(a.text.length, ' [lost-message]');
  await waitFor(() => dropped, 'message dropped');
  await sleep(200);
  a.text.insert(a.text.length, ' [next-message]');
  await waitFor(() => b.text.toString().includes('[lost-message]'), 'catch-up', 5000);
  check('client recovers the dropped update via catch-up', b.text.toString().includes('[lost-message]'));
  b.provider._handleMessage = realHandler;

  console.log('\nLarge update (pasted page)');
  const big = 'x'.repeat(200_000);
  a.text.insert(a.text.length, big);
  await waitFor(() => b.text.length === a.text.length, 'large update');
  check('200 KB paste is delivered', b.text.length === a.text.length);
  a.text.delete(a.text.length - big.length, big.length);
  await waitFor(() => a.text.toString() === b.text.toString(), 'large delete');

  console.log('\nPersistence: snapshot + incremental updates');
  await sleep(1000); // let auto-snapshots land
  const { data: versions } = await httpFor(API_1, alice.token).get(`/documents/${documentId}/versions`);
  const autoCount = versions.filter((v) => v.kind === 'AUTO').length;
  check('server requested and stored automatic snapshots', autoCount > 0, `found ${autoCount}`);
  const { data: state } = await httpFor(API_2, bob.token).get(`/documents/${documentId}/state`);
  check('new clients load from a snapshot + a short tail of updates',
    state.snapshot !== null && state.updates.length < state.latestSeq,
    `snapshotSeq=${state.snapshotSeq} tail=${state.updates.length} latestSeq=${state.latestSeq}`);
  const fresh = await openClient({ api: API_2, user: alice, documentId });
  await waitFor(() => fresh.text.toString() === a.text.toString(), 'fresh load');
  check('a brand-new client rebuilds exactly the same document', fresh.text.toString() === a.text.toString());

  console.log('\nVersion history and restore');
  const v1Text = a.text.toString();
  await a.provider.createSnapshot('MANUAL', 'Version 1');
  const { data: afterSave } = await httpFor(API_1, alice.token).get(`/documents/${documentId}/versions`);
  const v1 = afterSave.find((v) => v.label === 'Version 1');
  check('named version is listed', !!v1);
  a.text.insert(a.text.length, ' CHANGED AFTER VERSION 1');
  await waitFor(() => b.text.toString().includes('CHANGED AFTER VERSION 1'), 'change visible');
  const { delta } = await loadVersionDelta(httpFor(API_1, alice.token), documentId, v1.id);
  replaceContent(a.doc, delta);
  await waitFor(() => b.text.toString() === v1Text, 'restore propagated');
  check('restore replaces the content for everyone', a.text.toString() === v1Text && b.text.toString() === v1Text);

  console.log('\nSecurity');
  check('WebSocket handshake without a valid JWT is rejected', (await handshakeWith('not-a-token')) === 'rejected');
  check('WebSocket handshake with a valid JWT is accepted', (await handshakeWith(alice.token)) === 'opened');
  const eveSubscribe = await rawStomp(API_1, eve.token, (s) => s.subscribe(`/topic/documents/${documentId}`, () => {}));
  check('non-member cannot subscribe to the document', eveSubscribe !== null, `got: ${eveSubscribe}`);
  const directBroker = await rawStomp(API_1, alice.token, (s) => s.publish({ destination: `/topic/documents/${documentId}`, body: '{}' }));
  check('clients cannot publish straight to the broker topic', directBroker !== null, `got: ${directBroker}`);
  const eveState = await httpFor(API_1, eve.token).get(`/documents/${documentId}/state`).catch((e) => e.response);
  check('non-member gets 403 from the REST API', eveState.status === 403);
  const noToken = await axios.get(`${API_1}/api/documents`).catch((e) => e.response);
  check('REST call without a token gets 401', noToken.status === 401);
}

main()
  .catch((err) => {
    failures++;
    console.error('\nUnexpected error:', err.response?.data || err);
  })
  .finally(async () => {
    clients.forEach((c) => c.provider.destroy());
    await sleep(300);
    console.log(failures === 0 ? '\nAll checks passed.' : `\n${failures} check(s) failed.`);
    process.exit(failures === 0 ? 0 : 1);
  });
