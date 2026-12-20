// Load test for payment screening (T-6.1, US-27, TC-38, TC-30).
//
//   k6 run -e SCENARIO=steady load/payments.js
//
// SCENARIO picks one run (each is a separate k6 process so its numbers stand alone):
//   steady      100 payments/s for 5 minutes after a 1-minute warm-up. Gate: p95 < 200 ms (NFR-PERF-01).
//   spike       20/s, then 300/s for 1 minute, then back. Gate: no errors; p95 is reported only.
//   es-down     50/s for 2 minutes; Elasticsearch is stopped ES_STOP_AT seconds into the run
//               (default 0: already stopped). Gate: every payment sent from 10 s after the stop on
//               is held as SCREENING_UNAVAILABLE, and no answer is a 5xx (fail closed, TC-30).
//   kafka-down  100/s with Kafka stopped. Gate: same p95 as steady; decisions wait in the outbox.
//   demo        2/s for DURATION (default 10m), one in ten with a listed name (LISTED). No gate.
//
// Environment: BASE_URL (default http://localhost:8080), TOKEN_URL, CLIENT_ID, CLIENT_SECRET
// (the payment channel's client credentials), OUT (folder for the summary, default load/out).

import http from 'k6/http';
import { check } from 'k6';
import { Counter, Rate } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const SCENARIO = __ENV.SCENARIO || 'steady';
const OUT = __ENV.OUT || 'load/out';
// Row name in the summary; the capacity runs add their rate (capacity-50).
const LABEL = SCENARIO === 'capacity' ? `capacity-${__ENV.RATE || 50}` : SCENARIO;

// Share of answers held as SCREENING_UNAVAILABLE (a dependency was too slow or down). Must be 1 in
// es-down; in steady it shows how often the production time limits were missed under load.
const failClosed = new Rate('fail_closed');
const held = new Rate('held');
// Share of screened answers (not held as unavailable) held as SANCTIONS_MATCH. The load names are
// ordinary Tunisian names and companies, so this is the false-alarm rate against the real lists.
const listHit = new Rate('list_hit');
const status5xx = new Counter('status_5xx');

const SCENARIOS = {
  steady: {
    warmup: {
      executor: 'constant-arrival-rate', rate: 50, timeUnit: '1s', duration: '1m',
      preAllocatedVUs: 50, maxVUs: 200, tags: { phase: 'warmup' },
    },
    steady: {
      executor: 'constant-arrival-rate', rate: 100, timeUnit: '1s', duration: '5m', startTime: '1m',
      preAllocatedVUs: 100, maxVUs: 400, tags: { phase: 'measured' },
    },
  },
  spike: {
    spike: {
      executor: 'ramping-arrival-rate', startRate: 20, timeUnit: '1s', preAllocatedVUs: 100, maxVUs: 800,
      stages: [
        { target: 20, duration: '30s' },
        { target: 300, duration: '10s' },
        { target: 300, duration: '1m' },
        { target: 20, duration: '10s' },
        { target: 20, duration: '30s' },
      ],
      tags: { phase: 'measured' },
    },
  },
  'es-down': {
    esdown: {
      executor: 'constant-arrival-rate', rate: 50, timeUnit: '1s', duration: '2m',
      preAllocatedVUs: 50, maxVUs: 200, tags: { phase: 'measured' },
    },
  },
  // Background traffic for the demo video (load/demo.sh): slow, with some listed names.
  demo: {
    demo: {
      executor: 'constant-arrival-rate', rate: 2, timeUnit: '1s', duration: __ENV.DURATION || '10m',
      preAllocatedVUs: 5, maxVUs: 20, tags: { phase: 'measured' },
    },
  },
  // Capacity sweep: one rate per run (RATE), to find the highest rate this machine screens
  // without missing the time limits. Reported, not gated.
  capacity: {
    capacity: {
      executor: 'constant-arrival-rate', rate: Number(__ENV.RATE || 50), timeUnit: '1s', duration: '1m',
      preAllocatedVUs: 50, maxVUs: 300, tags: { phase: 'measured' },
    },
  },
  'kafka-down': {
    kafkadown: {
      executor: 'constant-arrival-rate', rate: 100, timeUnit: '1s', duration: '2m',
      preAllocatedVUs: 100, maxVUs: 400, tags: { phase: 'measured' },
    },
  },
};

const THRESHOLDS = {
  // fail_closed < 1 %: a run where most payments were held because a dependency timed out
  // would show a fast p95 that means nothing (same limit as the RasedFailClosedSpike alert).
  steady: {
    'http_req_duration{phase:measured}': ['p(95)<200'],
    'http_req_failed{phase:measured}': ['rate<0.01'],
    status_5xx: ['count==0'],
    fail_closed: ['rate<0.01'],
    // list_hit is reported, not gated (see load/README.md, "List hits").
  },
  spike: {
    'http_req_failed{phase:measured}': ['rate<0.01'],
    status_5xx: ['count==0'],
  },
  'es-down': {
    fail_closed: ['rate==1'],
    status_5xx: ['count==0'],
  },
  demo: {},
  capacity: {},
  'kafka-down': {
    'http_req_duration{phase:measured}': ['p(95)<200'],
    'http_req_failed{phase:measured}': ['rate<0.01'],
    status_5xx: ['count==0'],
    fail_closed: ['rate<0.01'],
  },
};

if (!SCENARIOS[SCENARIO]) {
  throw new Error(`SCENARIO must be one of ${Object.keys(SCENARIOS).join(', ')}, not ${SCENARIO}`);
}

// k6 only reports a tagged sub-metric that has a threshold, so every run gets these always-true
// ones next to its real gates; the summary then always has measured-phase latency and errors.
const ALWAYS_REPORTED = {
  'http_req_duration{phase:measured}': ['max>=0'],
  'http_req_failed{phase:measured}': ['rate>=0'],
  list_hit: ['rate>=0'],
};

function thresholds(name) {
  const merged = { ...THRESHOLDS[name] };
  for (const [metric, rules] of Object.entries(ALWAYS_REPORTED)) {
    merged[metric] = [...(merged[metric] || []), ...rules];
  }
  return merged;
}

export const options = {
  scenarios: SCENARIOS[SCENARIO],
  thresholds: thresholds(SCENARIO),
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  discardResponseBodies: false,
};

// Ordinary names (the large majority of real traffic) and a few that look like listed names.
const FIRST = ['Mohamed', 'Ahmed', 'Sami', 'Leila', 'Nour', 'Youssef', 'Amine', 'Rania', 'Hela', 'Sofiane',
  'Karim', 'Ines', 'Mariem', 'Walid', 'Sana', 'Omar', 'Yasmine', 'Hatem', 'Asma', 'Bilel'];
const LAST = ['Ben Ali', 'Trabelsi', 'Gharbi', 'Jlassi', 'Bouzid', 'Riahi', 'Mansour', 'Saidi', 'Haddad',
  'Ben Salah', 'Chaabane', 'Khelifi', 'Mejri', 'Ayari', 'Hammami', 'Ferchichi', 'Dridi', 'Zouari'];
const COMPANIES = ['Atlas Export SARL', 'Medina Textiles', 'Carthage Logistics', 'Sfax Olive Oil Co',
  'Djerba Tours', 'Sahel Pharma', 'Bizerte Marine', 'Tunis Software House'];

function pick(list) {
  return list[Math.floor(Math.random() * list.length)];
}

function digits(n) {
  let s = '';
  for (let i = 0; i < n; i++) s += Math.floor(Math.random() * 10);
  return s;
}

// One party in four gets a made-up name never seen before, so the screening cache (which remembers
// names it has searched) can't answer everything: real traffic mixes regular counterparties with
// new ones.
const SYLLABLES = ['ba', 'ka', 'la', 'mi', 'nou', 'ra', 'sa', 'ta', 'za', 'di', 'fe', 'ho', 'ji', 'lu', 'mo', 'ne'];

function newName() {
  const word = () => Array.from({ length: 2 + Math.floor(Math.random() * 2) }, () => pick(SYLLABLES)).join('');
  return `${word()} ${word()} ${digits(3).replace(/./g, (d) => SYLLABLES[d])}`;
}

function party(company) {
  let name = company ? pick(COMPANIES) : `${pick(FIRST)} ${pick(LAST)}`;
  // es-down: only new names, so every payment needs Elasticsearch (names searched before in this
  // list version are answered from memory and still checked correctly).
  if (SCENARIO === 'es-down' || Math.random() < 0.25) name = newName();
  return {
    name,
    account: `TN59${digits(20)}`,
    country: 'TN',
  };
}

// demo: names from the current lists (load/demo.sh), used for about one payment in ten.
const LISTED = (__ENV.LISTED || '').split('|').filter((n) => n.trim() !== '');

function payment() {
  const debtor = party(false);
  // Thousands of customers, so the velocity rules see a realistic spread and not one customer
  // sending 100 payments a second.
  debtor.customerId = `C-${Math.floor(Math.random() * 20000)}`;
  return {
    endToEndId: `LOAD-${Date.now()}-${digits(6)}`,
    debtor,
    creditor: LISTED.length > 0 && Math.random() < 0.1
      ? { ...party(false), name: pick(LISTED) }
      : party(Math.random() < 0.4),
    instructedAmount: { amount: (10 + Math.random() * 2990).toFixed(3), currency: 'TND' },
    remittanceInformation: `Invoice ${digits(5)}`,
    channel: pick(['TRANSFER', 'WALLET', 'CARD']),
    requestedExecutionDate: new Date().toISOString().slice(0, 10),
  };
}

export function setup() {
  const res = http.post(__ENV.TOKEN_URL, {
    grant_type: 'client_credentials',
    client_id: __ENV.CLIENT_ID || 'rased-channel',
    client_secret: __ENV.CLIENT_SECRET,
  });
  if (res.status !== 200) {
    throw new Error(`token request failed: ${res.status} ${res.body}`);
  }
  // A channel token lives 5 minutes in the demo realm; the longest run is 6, so the token is
  // fetched again by a VU when it gets a 401 (see below).
  return { token: res.json('access_token'), startedAt: Date.now() };
}

let token = null;

function freshToken() {
  const res = http.post(__ENV.TOKEN_URL, {
    grant_type: 'client_credentials',
    client_id: __ENV.CLIENT_ID || 'rased-channel',
    client_secret: __ENV.CLIENT_SECRET,
  }, { tags: { name: 'token' } });
  return res.json('access_token');
}

// es-down: Elasticsearch is stopped this many seconds after the start; answers from the 10 s after
// the stop are not judged (a search already running may still finish).
const ES_STOP_AT = Number(__ENV.ES_STOP_AT || 0);

function judgedForFailClosed(data) {
  if (SCENARIO !== 'es-down') return true;
  return (Date.now() - data.startedAt) / 1000 >= ES_STOP_AT + 10;
}

export default function (data) {
  token = token || data.token;
  const send = () => http.post(`${BASE_URL}/api/v1/payments`, JSON.stringify(payment()), {
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`,
      'Idempotency-Key': `load-${__VU}-${__ITER}-${digits(8)}`,
    },
    tags: { name: 'POST /api/v1/payments' },
  });
  let res = send();
  if (res.status === 401) {
    token = freshToken();
    res = send();
  }
  if (res.status >= 500) {
    status5xx.add(1);
  }
  const ok = check(res, {
    'status 200': (r) => r.status === 200,
    'has an outcome': (r) => r.status === 200 && ['PASS', 'HOLD'].includes(r.json('outcome')),
  });
  if (ok) {
    const outcome = res.json('outcome');
    const reasons = res.json('holdReasons') || [];
    held.add(outcome === 'HOLD');
    if (!reasons.includes('SCREENING_UNAVAILABLE')) {
      listHit.add(reasons.includes('SANCTIONS_MATCH'));
    }
    if (judgedForFailClosed(data)) {
      failClosed.add(outcome === 'HOLD' && reasons.includes('SCREENING_UNAVAILABLE'));
    }
  } else if (judgedForFailClosed(data)) {
    failClosed.add(false);
  }
}

function metric(data, name, stat) {
  const m = data.metrics[name];
  return m && m.values[stat] !== undefined ? m.values[stat] : null;
}

export function handleSummary(data) {
  const measured = 'http_req_duration{phase:measured}';
  const result = {
    scenario: LABEL,
    requests: metric(data, 'http_reqs', 'count'),
    ratePerSecond: metric(data, 'http_reqs', 'rate'),
    p50: metric(data, measured, 'med'),
    p95: metric(data, measured, 'p(95)'),
    p99: metric(data, measured, 'p(99)'),
    max: metric(data, measured, 'max'),
    failed: metric(data, 'http_req_failed{phase:measured}', 'rate'),
    status5xx: metric(data, 'status_5xx', 'count') || 0,
    held: metric(data, 'held', 'rate'),
    failClosed: metric(data, 'fail_closed', 'rate'),
    listHit: metric(data, 'list_hit', 'rate'),
    thresholdsPassed: Object.values(data.metrics).every((m) => !m.thresholds
      || Object.values(m.thresholds).every((t) => t.ok)),
  };
  const ms = (v) => (v === null ? '–' : `${v.toFixed(1)} ms`);
  const pct = (v) => (v === null ? '–' : `${(v * 100).toFixed(2)} %`);
  const md = `| ${LABEL} | ${result.requests} | ${result.ratePerSecond ? result.ratePerSecond.toFixed(1) : '–'} `
    + `| ${ms(result.p50)} | ${ms(result.p95)} | ${ms(result.p99)} | ${pct(result.failed)} | ${result.status5xx} `
    + `| ${pct(result.held)} | ${pct(result.failClosed)} | ${pct(result.listHit)} | ${result.thresholdsPassed ? 'pass' : '**fail**'} |\n`;
  return {
    stdout: `${JSON.stringify(result, null, 2)}\n`,
    [`${OUT}/${LABEL}.json`]: JSON.stringify(result, null, 2),
    [`${OUT}/${LABEL}.md`]: md,
  };
}
