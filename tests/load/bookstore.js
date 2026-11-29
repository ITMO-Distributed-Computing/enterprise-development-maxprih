import http from 'k6/http';
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

// Load model for labs 2 and 3.
// Modes: baseline (lab 2), fault (lab 2), perf (lab 3 performance steps), avail (lab 3 availability runs).
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const RATE = Number(__ENV.RATE || 5);
const DURATION = __ENV.DURATION || '2m';
const WARMUP = __ENV.WARMUP || '0s';
const VUS = Number(__ENV.VUS || 20);
const MIX = (__ENV.MIX || '60,15,20,5').split(',').map(Number);
const EVENT_TIMEOUT = Number(__ENV.EVENT_TIMEOUT || 30);
const MODE = __ENV.MODE || 'baseline';
const MAX_VUS = Number(
  __ENV.MAX_VUS ||
    (MODE === 'fault' || MODE === 'avail'
      ? VUS * 4
      : MODE === 'perf'
        ? Math.max(VUS * 2, 60)
        : VUS),
);
const BUYERS = Number(__ENV.BUYERS || (MODE === 'perf' || MODE === 'avail' ? MAX_VUS + 16 : VUS));
const KC_ADMIN_USER = __ENV.KC_ADMIN_USER || 'admin';
const KC_ADMIN_PASSWORD = __ENV.KC_ADMIN_PASSWORD || 'admin';
const SUMMARY = __ENV.SUMMARY || `tests/results/${MODE}.json`;

function parseDurationSec(raw) {
  const value = String(raw || '0s').trim();
  const match = value.match(/^(\d+(?:\.\d+)?)(ms|s|m|h)?$/);
  if (!match) {
    throw new Error(`Unsupported duration: ${raw}`);
  }
  const num = Number(match[1]);
  const unit = match[2] || 's';
  if (unit === 'ms') return num / 1000;
  if (unit === 's') return num;
  if (unit === 'm') return num * 60;
  if (unit === 'h') return num * 3600;
  return num;
}

const WARMUP_SEC = parseDurationSec(WARMUP);
const DURATION_SEC = parseDurationSec(DURATION);

const dataErrors = new Counter('data_errors');
const measureReqs = new Counter('measure_reqs');
const measureReqFailed = new Rate('measure_req_failed');
const measureReqDuration = new Trend('measure_req_duration', true);
const measureIterations = new Counter('measure_iterations');
const probeUp = new Rate('probe_up');
const probeUpSeconds = new Counter('probe_up_seconds');
const probeDownSeconds = new Counter('probe_down_seconds');
const controlPassed = new Rate('control_passed');

const thresholds = {};
if (MODE === 'baseline') {
  thresholds.data_errors = ['count==0'];
  thresholds.dropped_iterations = ['count==0'];
  thresholds.http_req_failed = ['rate==0'];
  thresholds.checks = ['rate==1'];
} else if (MODE === 'fault' || MODE === 'avail') {
  thresholds.data_errors = ['count==0'];
  thresholds.dropped_iterations = ['count==0'];
}

const scenarios = {};
const TOTAL_LOAD_DURATION = `${WARMUP_SEC + DURATION_SEC}s`;
scenarios.load = {
  executor: 'constant-arrival-rate',
  exec: 'default',
  startTime: '0s',
  rate: RATE,
  timeUnit: '1s',
  duration: WARMUP_SEC > 0 ? TOTAL_LOAD_DURATION : DURATION,
  preAllocatedVUs: VUS,
  maxVUs: MAX_VUS,
  gracefulStop: MODE === 'perf' ? '10s' : '30s',
};
if (MODE === 'avail') {
  scenarios.probe = {
    executor: 'constant-arrival-rate',
    exec: 'probeTick',
    startTime: WARMUP_SEC > 0 ? WARMUP : '0s',
    rate: 1,
    timeUnit: '1s',
    duration: DURATION,
    preAllocatedVUs: 4,
    maxVUs: 8,
    gracefulStop: '5s',
  };
}

export const options = {
  scenarios,
  thresholds,
  setupTimeout: '240s',
  teardownTimeout: '240s',
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(50)', 'p(90)', 'p(95)', 'p(99)'],
};

http.setResponseCallback(http.expectedStatuses(200, 201, 204, 400, 404, 409));

const vuState = {};
let probeState = null;
let currentSetupEndMs = 0;
let loggedMeasureStart = false;

function scenarioName() {
  try {
    return exec.scenario.name;
  } catch (_) {
    return '';
  }
}

function isExpectedStatus(status) {
  return status === 200 || status === 201 || status === 204 || status === 400 || status === 404 || status === 409;
}

function inMeasureWindow() {
  if (scenarioName() !== 'load') {
    return false;
  }
  if (WARMUP_SEC <= 0 && MODE !== 'perf' && MODE !== 'avail') {
    return true;
  }
  if (!currentSetupEndMs) {
    return false;
  }
  const elapsedMs = Date.now() - currentSetupEndMs;
  return elapsedMs >= WARMUP_SEC * 1000 && elapsedMs < (WARMUP_SEC + DURATION_SEC) * 1000;
}

function recordMeasure(res) {
  if (!inMeasureWindow()) {
    return;
  }
  measureReqs.add(1);
  const failed = !isExpectedStatus(res.status);
  measureReqFailed.add(failed);
  if (res.timings && typeof res.timings.duration === 'number') {
    measureReqDuration.add(res.timings.duration);
  }
  if (MODE === 'avail' && failed) {
    console.log(`REQ_FAIL sec=${Math.floor(Date.now() / 1000)} status=${res.status}`);
  }
}

export function setup() {
  if (MIX.reduce((sum, value) => sum + value, 0) !== 100) {
    throw new Error('MIX must sum to 100');
  }
  const runId = Date.now().toString(36);
  const tokensMintedAt = Date.now();
  const adminApi = keycloakAdminToken();
  const users = createBuyersBatch(adminApi, runId, BUYERS);
  const race = createBuyer(keycloakAdminToken(), `load-${runId}-race`);
  const control = createBuyer(keycloakAdminToken(), `load-${runId}-control`);
  const probe = MODE === 'avail' ? createBuyer(keycloakAdminToken(), `load-${runId}-probe`) : null;
  const books = catalog();
  if (books.length < 2) {
    throw new Error('catalog must contain at least 2 books');
  }
  checkParallelAccess(race.token, books[0].id);
  return {
    runId,
    users,
    race,
    control,
    probe,
    books,
    tokensMintedAt,
    setupEndMs: Date.now(),
  };
}

export default function (data) {
  currentSetupEndMs = data.setupEndMs || currentSetupEndMs;
  if (inMeasureWindow()) {
    if (!loggedMeasureStart && exec.vu.idInTest <= 5) {
      loggedMeasureStart = true;
      console.log(`MEASURE_START_EPOCH=${(Date.now() / 1000).toFixed(3)}`);
    }
    measureIterations.add(1);
  }
  const state = stateFor(data);
  const token = freshToken(state);
  if (!token) {
    return;
  }
  const roll = Math.random() * 100;
  if (roll < MIX[0]) {
    browse(data.books);
  } else if (roll < MIX[0] + MIX[1]) {
    search();
  } else if (roll < MIX[0] + MIX[1] + MIX[2]) {
    if (prepareCart(state, token)) {
      cartFlow(token, data.books, state);
    }
  } else if (prepareCart(state, token)) {
    adminFlow(data, state, token);
  }
}

export function probeTick(data) {
  const iter = exec.scenario.iterationInTest;
  if (iter >= DURATION_SEC) {
    return;
  }
  const tickSec = Math.floor(Date.now() / 1000);
  if (iter === 0) {
    console.log(`PROBE_START_EPOCH=${(Date.now() / 1000).toFixed(3)}`);
  }
  const token = freshProbeToken(data);
  const booksRes = http.get(`${BASE_URL}/api/books`, {
    headers: { 'Content-Type': 'application/json' },
    tags: { name: 'PROBE GET /api/books' },
    timeout: '3s',
  });
  const cartRes = http.get(`${BASE_URL}/api/cart`, {
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    tags: { name: 'PROBE GET /api/cart' },
    timeout: '3s',
  });
  const ok = booksRes.status === 200 && cartRes.status === 200;
  probeUp.add(ok);
  if (ok) {
    probeUpSeconds.add(1);
  } else {
    probeDownSeconds.add(1);
  }
  console.log(
    `PROBE_TICK sec=${tickSec} iter=${iter} books=${booksRes.status} cart=${cartRes.status} up=${ok ? 1 : 0}`,
  );
}

export function teardown(data) {
  let controlOk = false;
  try {
    if (MODE === 'perf') {
      sleep(5);
    }
    const token = buyerToken(data.control.username, data.control.password);
    const result = cartFlow(token, data.books, { dirty: false });
    controlOk = result;
  } catch (error) {
    console.log(`control scenario failed: ${error}`);
  } finally {
    controlPassed.add(controlOk);
    try {
      cleanup(data);
    } catch (error) {
      console.log(`cleanup failed: ${error}`);
    }
  }
  if (!controlOk && MODE !== 'perf') {
    throw new Error('control scenario failed');
  }
}

export function handleSummary(data) {
  const names = [
    'http_reqs',
    'http_req_failed',
    'checks',
    'data_errors',
    'dropped_iterations',
    'http_req_duration',
    'measure_reqs',
    'measure_req_failed',
    'measure_req_duration',
    'measure_iterations',
    'probe_up',
    'probe_up_seconds',
    'probe_down_seconds',
    'control_passed',
  ];
  const lines = [`mode=${MODE} rate=${RATE}/s warmup=${WARMUP} duration=${DURATION} vus=${VUS} maxVUs=${MAX_VUS}`];
  for (const name of names) {
    const metric = data.metrics[name];
    if (metric) {
      lines.push(`${name} ${JSON.stringify(metric.values)}`);
    }
  }
  let outputData = data;
  if (MODE === 'perf' || MODE === 'avail') {
    outputData = Object.assign({}, data);
    delete outputData.setup_data;
    outputData.lab3_meta = {
      mode: MODE,
      rate: RATE,
      warmup: WARMUP,
      warmup_sec: WARMUP_SEC,
      duration: DURATION,
      duration_sec: DURATION_SEC,
      vus: VUS,
      max_vus: MAX_VUS,
      buyers: BUYERS,
      mix: MIX,
    };
  }
  return {
    stdout: `${lines.join('\n')}\n`,
    [SUMMARY]: JSON.stringify(outputData, null, 2),
  };
}

function stateFor(data) {
  const id = exec.vu.idInTest;
  if (!vuState[id]) {
    const user = data.users[(id - 1) % data.users.length];
    vuState[id] = { user, token: user.token, tokenAt: data.tokensMintedAt || Date.now(), dirty: false };
  }
  return vuState[id];
}

function freshToken(state) {
  if (!state.token || Date.now() - state.tokenAt > 4 * 60 * 1000) {
    try {
      state.token = buyerToken(state.user.username, state.user.password);
      state.tokenAt = Date.now();
    } catch (error) {
      console.log(`login failed for ${state.user.username}: ${error}`);
      return state.token;
    }
  }
  return state.token;
}

function freshProbeToken(data) {
  if (!probeState) {
    probeState = { token: data.probe.token, tokenAt: data.tokensMintedAt || Date.now() };
  }
  if (!probeState.token || Date.now() - probeState.tokenAt > 4 * 60 * 1000) {
    try {
      const res = http.post(
        `${BASE_URL}/auth/realms/bookstore/protocol/openid-connect/token`,
        {
          client_id: 'bookstore-app',
          grant_type: 'password',
          username: data.probe.username,
          password: data.probe.password,
        },
        { headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, tags: { name: 'PROBE token' }, timeout: '3s' },
      );
      if (res.status === 200 && json(res, 'access_token')) {
        probeState.token = res.json('access_token');
        probeState.tokenAt = Date.now();
      }
    } catch (_) {
      // keep existing token if keycloak temporarily unavailable
    }
  }
  return probeState.token;
}

function prepareCart(state, token) {
  if (!state.dirty) {
    return true;
  }
  const res = request('DELETE', '/api/cart', null, token, 'DELETE /api/cart');
  if (res.status === 204 || res.status === 400 || res.status === 404) {
    state.dirty = false;
    return true;
  }
  return false;
}

function browse(books) {
  const list = request('GET', '/api/books', null, null, 'GET /api/books');
  const found = bookList(list);
  check(list, {
    'catalog status': (r) => r.status === 200,
    'catalog not empty': () => found.length > 0,
  });
  if (list.status !== 200 || found.length === 0) {
    if (list.status === 200) {
      dataErrors.add(1);
    }
    return;
  }
  const book = found[Math.floor(Math.random() * found.length)];
  const one = request('GET', `/api/books/${book.id}`, null, null, 'GET /api/books/{id}');
  const id = json(one, 'id');
  check(one, {
    'book status': (r) => r.status === 200,
    'book id': () => id === book.id,
  });
  if (one.status === 200 && id !== book.id) {
    dataErrors.add(1);
  }
}

function search() {
  const res = request('GET', '/api/books/search?title=' + encodeURIComponent('война'), null, null, 'GET /api/books/search');
  const found = bookList(res);
  check(res, {
    'search status': (r) => r.status === 200,
    'search finds a book': () => found.length > 0,
  });
  if (res.status === 200 && found.length === 0) {
    dataErrors.add(1);
  }
}

function cartFlow(token, books, state) {
  const first = books[0];
  const second = books[1];
  const addFirst = request('POST', '/api/cart/items', { bookId: first.id }, token, 'POST /api/cart/items');
  if (!accepted(addFirst, [201])) {
    return failMutation(addFirst, state);
  }
  const addSecond = request('POST', '/api/cart/items', { bookId: second.id }, token, 'POST /api/cart/items');
  if (!accepted(addSecond, [201])) {
    return failMutation(addSecond, state);
  }
  const cart = request('GET', '/api/cart', null, token, 'GET /api/cart');
  const items = cartItems(cart);
  const total = json(cart, 'totalPrice');
  const expected = Number(first.price) + Number(second.price);
  const compositionOk = cart.status === 200 && items.length === 2 && Math.abs(Number(total) - expected) < 0.01;
  check(cart, {
    'cart status': (r) => r.status === 200,
    'cart has two books': () => compositionOk,
  });
  if (cart.status === 200 && !compositionOk) {
    dataErrors.add(1);
  }
  if (cart.status !== 200) {
    state.dirty = true;
    return false;
  }
  const removed = request('DELETE', `/api/cart/items/${first.id}`, null, token, 'DELETE /api/cart/items/{id}');
  if (!accepted(removed, [204])) {
    return failMutation(removed, state);
  }
  const cleared = request('DELETE', '/api/cart', null, token, 'DELETE /api/cart');
  if (!accepted(cleared, [204])) {
    return failMutation(cleared, state);
  }
  const empty = request('GET', '/api/cart', null, token, 'GET /api/cart');
  const emptyItems = cartItems(empty);
  const emptyOk = empty.status === 200 && emptyItems.length === 0 && Number(json(empty, 'totalPrice')) === 0;
  check(empty, {
    'empty cart status': (r) => r.status === 200,
    'cart is empty': () => emptyOk,
  });
  if (empty.status === 200 && !emptyOk) {
    dataErrors.add(1);
    return false;
  }
  return emptyOk;
}

function failMutation(res, state) {
  state.dirty = true;
  if (res.status !== 0 && res.status < 500) {
    dataErrors.add(1);
  }
  return false;
}

function adminFlow(data, state, buyerTokenValue) {
  let admin;
  try {
    admin = bookstoreAdminToken();
  } catch (error) {
    console.log(`admin login failed: ${error}`);
    return;
  }
  const title = `loadtest-${data.runId}-${exec.vu.idInTest}-${exec.scenario.iterationInInstance}`;
  const created = request('POST', '/api/books', { title, author: 'load', price: 100 }, admin, 'POST /api/books');
  if (!accepted(created, [201])) {
    if (created.status !== 0 && created.status < 500) {
      dataErrors.add(1);
    }
    return;
  }
  const bookId = json(created, 'id');
  if (!bookId) {
    dataErrors.add(1);
    return;
  }
  let added = false;
  let unavailable = false;
  let clientError = false;
  for (let attempt = 0; attempt < 10; attempt++) {
    const res = request('POST', '/api/cart/items', { bookId }, buyerTokenValue, 'POST /api/cart/items');
    if (res.status === 201 || res.status === 409) {
      added = true;
      break;
    }
    if (res.status === 0 || res.status >= 500) {
      unavailable = true;
      state.dirty = true;
      break;
    }
    if (res.status !== 404) {
      clientError = true;
      state.dirty = true;
      break;
    }
    sleep(1);
  }
  if (!added) {
    const visible = request('GET', `/api/books/${bookId}`, null, null, 'GET /api/books/{id}').status === 200;
    if (clientError || (!unavailable && visible)) {
      dataErrors.add(1);
    }
    deleteBook(admin, bookId);
    return;
  }
  state.dirty = true;
  const updated = request('PUT', `/api/books/${bookId}`, { title, author: 'load', price: 250 }, admin, 'PUT /api/books/{id}');
  if (!accepted(updated, [200])) {
    deleteBook(admin, bookId);
    return;
  }
  const priceSeen = pollCart(buyerTokenValue, (items) => {
    const item = items.find((entry) => entry.bookId === bookId);
    return item && Math.abs(Number(item.bookPrice) - 250) < 0.01;
  });
  if (!priceSeen) {
    dataErrors.add(1);
  }
  const deleted = deleteBook(admin, bookId);
  if (!accepted(deleted, [204])) {
    if (deleted.status !== 0 && deleted.status < 500 && deleted.status !== 404) {
      dataErrors.add(1);
    }
    return;
  }
  const removed = pollCart(buyerTokenValue, (items) => !items.some((entry) => entry.bookId === bookId));
  if (!removed) {
    dataErrors.add(1);
  }
  const clear = request('DELETE', '/api/cart', null, buyerTokenValue, 'DELETE /api/cart');
  if (clear.status === 204 || clear.status === 400) {
    state.dirty = false;
  }
}

function pollCart(token, predicate) {
  const deadline = Date.now() + EVENT_TIMEOUT * 1000;
  while (Date.now() < deadline) {
    const res = request('GET', '/api/cart', null, token, 'GET /api/cart');
    if (res.status === 200 && predicate(cartItems(res))) {
      return true;
    }
    sleep(1);
  }
  return false;
}

function deleteBook(token, bookId) {
  return request('DELETE', `/api/books/${bookId}`, null, token, 'DELETE /api/books/{id}');
}

function checkParallelAccess(token, bookId) {
  const gets = [];
  for (let i = 0; i < 10; i++) {
    gets.push(['GET', `${BASE_URL}/api/cart`, null, params(token, 'GET /api/cart')]);
  }
  const got = http.batch(gets);
  if (got.some((res) => res.status !== 200)) {
    throw new Error(`parallel cart open failed: ${got.map((res) => res.status).join(',')}`);
  }
  const adds = [];
  for (let i = 0; i < 10; i++) {
    adds.push(['POST', `${BASE_URL}/api/cart/items`, JSON.stringify({ bookId }), params(token, 'POST /api/cart/items')]);
  }
  const added = http.batch(adds);
  const created = added.filter((res) => res.status === 201).length;
  const conflicts = added.filter((res) => res.status === 409).length;
  if (created !== 1 || conflicts !== 9) {
    throw new Error(`parallel add expected 1 created and 9 conflicts, got ${created} created and ${conflicts} conflicts (${added.map((res) => res.status).join(',')})`);
  }
  const cleared = request('DELETE', '/api/cart', null, token, 'DELETE /api/cart');
  if (cleared.status !== 204) {
    throw new Error(`cleanup after parallel add returned ${cleared.status}`);
  }
}

function catalog() {
  const res = request('GET', '/api/books', null, null, 'GET /api/books');
  if (res.status !== 200) {
    throw new Error(`catalog returned ${res.status}`);
  }
  return bookList(res).map((book) => ({ id: book.id, title: book.title, price: book.price }));
}

function cleanup(data) {
  let adminApi = keycloakAdminToken();
  const users = http.get(
    `${BASE_URL}/auth/admin/realms/bookstore/users?search=${encodeURIComponent('load-' + data.runId)}&max=1000`,
    { headers: auth(adminApi), tags: { name: 'GET keycloak users' }, timeout: '30s' },
  );
  if (users.status === 200) {
    const list = users.json();
    const chunkSize = 25;
    for (let start = 0; start < list.length; start += chunkSize) {
      if (start > 0 && start % 200 === 0) {
        adminApi = keycloakAdminToken();
      }
      const batch = list.slice(start, start + chunkSize).map((user) => [
        'DELETE',
        `${BASE_URL}/auth/admin/realms/bookstore/users/${user.id}`,
        null,
        { headers: auth(adminApi), tags: { name: 'DELETE keycloak user' }, timeout: '30s' },
      ]);
      http.batch(batch);
    }
  }
  const admin = bookstoreAdminToken();
  const books = catalog();
  for (const book of books) {
    if (String(book.title).indexOf('loadtest-') === 0) {
      deleteBook(admin, book.id);
    }
  }
}

function createBuyersBatch(initialAdminApi, runId, count) {
  let adminApi = initialAdminApi;
  const users = [];
  const chunkSize = 20;
  for (let start = 0; start < count; start += chunkSize) {
    if (start > 0 && start % 100 === 0) {
      adminApi = keycloakAdminToken();
    }
    const end = Math.min(start + chunkSize, count);
    const createReqs = [];
    const names = [];
    for (let i = start; i < end; i++) {
      const username = `load-${runId}-${i}`;
      names.push(username);
      createReqs.push([
        'POST',
        `${BASE_URL}/auth/admin/realms/bookstore/users`,
        JSON.stringify({
          username,
          enabled: true,
          emailVerified: true,
          email: `${username}@bookstore.local`,
          firstName: 'Load',
          lastName: 'Test',
          requiredActions: [],
          credentials: [{ type: 'password', value: 'loadtest', temporary: false }],
        }),
        {
          headers: Object.assign({ 'Content-Type': 'application/json' }, auth(adminApi)),
          tags: { name: 'POST keycloak user' },
          timeout: '30s',
        },
      ]);
    }
    const created = http.batch(createReqs);
    for (let idx = 0; idx < created.length; idx++) {
      const res = created[idx];
      if (res.status !== 201 && res.status !== 409) {
        throw new Error(`cannot create ${names[idx]}: ${res.status} ${res.body}`);
      }
    }
    const tokenReqs = names.map((username) => [
      'POST',
      `${BASE_URL}/auth/realms/bookstore/protocol/openid-connect/token`,
      { client_id: 'bookstore-app', grant_type: 'password', username, password: 'loadtest' },
      {
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        tags: { name: 'POST token' },
        timeout: '30s',
      },
    ]);
    const tokens = http.batch(tokenReqs);
    for (let idx = 0; idx < tokens.length; idx++) {
      const res = tokens[idx];
      const tok = json(res, 'access_token');
      if (res.status !== 200 || !tok) {
        throw new Error(`token request failed for ${names[idx]}: ${res.status} ${res.body}`);
      }
      users.push({ username: names[idx], password: 'loadtest', token: tok });
    }
  }
  return users;
}

function createBuyer(adminApi, username) {
  const res = http.post(
    `${BASE_URL}/auth/admin/realms/bookstore/users`,
    JSON.stringify({
      username,
      enabled: true,
      emailVerified: true,
      email: `${username}@bookstore.local`,
      firstName: 'Load',
      lastName: 'Test',
      requiredActions: [],
      credentials: [{ type: 'password', value: 'loadtest', temporary: false }],
    }),
    { headers: Object.assign({ 'Content-Type': 'application/json' }, auth(adminApi)), tags: { name: 'POST keycloak user' }, timeout: '30s' },
  );
  if (res.status !== 201 && res.status !== 409) {
    throw new Error(`cannot create ${username}: ${res.status} ${res.body}`);
  }
  return { username, password: 'loadtest', token: buyerToken(username, 'loadtest') };
}

function keycloakAdminToken() {
  return passwordGrant('/auth/realms/master/protocol/openid-connect/token', 'admin-cli', KC_ADMIN_USER, KC_ADMIN_PASSWORD);
}

function bookstoreAdminToken() {
  return buyerToken('admin', 'admin');
}

function buyerToken(username, password) {
  return passwordGrant('/auth/realms/bookstore/protocol/openid-connect/token', 'bookstore-app', username, password);
}

function passwordGrant(path, clientId, username, password) {
  const res = http.post(
    `${BASE_URL}${path}`,
    { client_id: clientId, grant_type: 'password', username, password },
    { headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, tags: { name: 'POST token' }, timeout: '15s' },
  );
  recordMeasure(res);
  if (res.status !== 200 || !json(res, 'access_token')) {
    throw new Error(`token request failed for ${username}: ${res.status} ${res.body}`);
  }
  return res.json('access_token');
}

function request(method, path, body, token, name) {
  const payload = body == null ? null : JSON.stringify(body);
  const res = http.request(method, `${BASE_URL}${path}`, payload, params(token, name));
  recordMeasure(res);
  return res;
}

function params(token, name) {
  const headers = { 'Content-Type': 'application/json' };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  return { headers, tags: { name }, timeout: '10s' };
}

function auth(token) {
  return { Authorization: `Bearer ${token}` };
}

function accepted(res, statuses) {
  return statuses.indexOf(res.status) !== -1;
}

function bookList(res) {
  const body = json(res);
  if (!body || !body._embedded || !body._embedded.bookResponseList) {
    return [];
  }
  return body._embedded.bookResponseList;
}

function cartItems(res) {
  const items = json(res, 'items');
  return Array.isArray(items) ? items : [];
}

function json(res, path) {
  try {
    return path ? res.json(path) : res.json();
  } catch (error) {
    return null;
  }
}
