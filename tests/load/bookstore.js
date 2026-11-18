import http from 'k6/http';
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

// Working load for lab 2. Fault runs use a longer event wait so an outage can recover.
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const RATE = Number(__ENV.RATE || 5);
const DURATION = __ENV.DURATION || '2m';
const VUS = Number(__ENV.VUS || 20);
const MIX = (__ENV.MIX || '60,15,20,5').split(',').map(Number);
const EVENT_TIMEOUT = Number(__ENV.EVENT_TIMEOUT || 30);
const MODE = __ENV.MODE || 'baseline';
const BUYERS = Number(__ENV.BUYERS || VUS);
const KC_ADMIN_USER = __ENV.KC_ADMIN_USER || 'admin';
const KC_ADMIN_PASSWORD = __ENV.KC_ADMIN_PASSWORD || 'admin';
const SUMMARY = __ENV.SUMMARY || `tests/results/${MODE}.json`;

const dataErrors = new Counter('data_errors');

const thresholds = {
  data_errors: ['count==0'],
  dropped_iterations: ['count==0'],
};
if (MODE === 'baseline') {
  thresholds.http_req_failed = ['rate==0'];
  thresholds.checks = ['rate==1'];
}

export const options = {
  scenarios: {
    load: {
      executor: 'constant-arrival-rate',
      rate: RATE,
      timeUnit: '1s',
      duration: DURATION,
      preAllocatedVUs: VUS,
      maxVUs: MODE === 'fault' ? VUS * 4 : VUS,
    },
  },
  thresholds,
};

http.setResponseCallback(http.expectedStatuses(200, 201, 204, 400, 404, 409));

const vuState = {};

export function setup() {
  if (MIX.reduce((sum, value) => sum + value, 0) !== 100) {
    throw new Error('MIX must sum to 100');
  }
  const runId = Date.now().toString(36);
  const adminApi = keycloakAdminToken();
  const users = [];
  for (let i = 0; i < BUYERS; i++) {
    users.push(createBuyer(adminApi, `load-${runId}-${i}`));
  }
  const race = createBuyer(adminApi, `load-${runId}-race`);
  const control = createBuyer(adminApi, `load-${runId}-control`);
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
    books,
    adminApi,
  };
}

export default function (data) {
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

export function teardown(data) {
  let controlOk = false;
  try {
    const token = buyerToken(data.control.username, data.control.password);
    const result = cartFlow(token, data.books, { dirty: false });
    controlOk = result;
  } catch (error) {
    console.log(`control scenario failed: ${error}`);
  } finally {
    try {
      cleanup(data);
    } catch (error) {
      console.log(`cleanup failed: ${error}`);
    }
  }
  if (!controlOk) {
    throw new Error('control scenario failed');
  }
}

export function handleSummary(data) {
  const names = ['http_reqs', 'http_req_failed', 'checks', 'data_errors', 'dropped_iterations', 'http_req_duration'];
  const lines = [`mode=${MODE} rate=${RATE}/s duration=${DURATION} vus=${VUS}`];
  for (const name of names) {
    const metric = data.metrics[name];
    if (metric) {
      lines.push(`${name} ${JSON.stringify(metric.values)}`);
    }
  }
  return {
    stdout: `${lines.join('\n')}\n`,
    [SUMMARY]: JSON.stringify(data),
  };
}

function stateFor(data) {
  const id = exec.vu.idInTest;
  if (!vuState[id]) {
    const user = data.users[(id - 1) % data.users.length];
    vuState[id] = { user, token: user.token, tokenAt: Date.now(), dirty: false };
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
  deleteBook(admin, bookId);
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
  const adminApi = keycloakAdminToken();
  const users = http.get(
    `${BASE_URL}/auth/admin/realms/bookstore/users?search=${encodeURIComponent('load-' + data.runId)}&max=200`,
    { headers: auth(adminApi), tags: { name: 'GET keycloak users' } },
  );
  if (users.status === 200) {
    for (const user of users.json()) {
      http.del(
        `${BASE_URL}/auth/admin/realms/bookstore/users/${user.id}`,
        null,
        { headers: auth(adminApi), tags: { name: 'DELETE keycloak user' } },
      );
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
    { headers: Object.assign({ 'Content-Type': 'application/json' }, auth(adminApi)), tags: { name: 'POST keycloak user' } },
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
    { headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, tags: { name: 'POST token' } },
  );
  if (res.status !== 200 || !json(res, 'access_token')) {
    throw new Error(`token request failed for ${username}: ${res.status} ${res.body}`);
  }
  return res.json('access_token');
}

function request(method, path, body, token, name) {
  const payload = body == null ? null : JSON.stringify(body);
  return http.request(method, `${BASE_URL}${path}`, payload, params(token, name));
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
