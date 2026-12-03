import http from 'k6/http';
import { check } from 'k6';
import { Counter, Rate } from 'k6/metrics';
import { randomIntBetween } from 'k6';

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/+$/, '');
const EVENT_ID = Number(__ENV.EVENT_ID || 1);
const FIRST_SEAT_ID = Number(__ENV.FIRST_SEAT_ID || 1);
const SEAT_COUNT = 50;
const SEATS_PER_ATTEMPT = Number(__ENV.SEATS_PER_ATTEMPT || 1);
const DURATION = __ENV.DURATION || '60s';
const ALL_STRATEGIES = ['OPTIMISTIC', 'PESSIMISTIC', 'REDIS'];
const requestedStrategy = __ENV.STRATEGY
  ? __ENV.STRATEGY.toUpperCase()
  : null;
const strategies = requestedStrategy ? [requestedStrategy] : ALL_STRATEGIES;
const vusPerStrategy = Number(
  __ENV.VUS_PER_STRATEGY || (requestedStrategy ? 300 : 100),
);
const totalVus = vusPerStrategy * strategies.length;

if (strategies.some((strategy) => !ALL_STRATEGIES.includes(strategy))) {
  throw new Error(`STRATEGY must be one of ${ALL_STRATEGIES.join(', ')}.`);
}
if (!Number.isInteger(vusPerStrategy) || totalVus < 300 || totalVus > 500) {
  throw new Error('Total Virtual Users must be between 300 and 500.');
}
if (
  !Number.isInteger(EVENT_ID) ||
  EVENT_ID < 1 ||
  !Number.isInteger(FIRST_SEAT_ID) ||
  FIRST_SEAT_ID < 1 ||
  !Number.isInteger(SEATS_PER_ATTEMPT) ||
  SEATS_PER_ATTEMPT < 1 ||
  SEATS_PER_ATTEMPT > SEAT_COUNT
) {
  throw new Error('Event ID, seat ID, and seats-per-attempt settings are invalid.');
}

const lockAttempts = new Counter('lock_attempts');
const lockConflicts = new Counter('seat_lock_conflicts');
const confirmedBookings = new Counter('confirmed_bookings');
const successfulLockRate = new Rate('successful_lock_rate');
const unexpectedFailureRate = new Rate('unexpected_failure_rate');

const scenarioExec = {
  OPTIMISTIC: 'optimisticScenario',
  PESSIMISTIC: 'pessimisticScenario',
  REDIS: 'redisScenario',
};

const scenarios = {};
for (const strategy of strategies) {
  scenarios[strategy.toLowerCase()] = {
    executor: 'constant-vus',
    vus: vusPerStrategy,
    duration: DURATION,
    exec: scenarioExec[strategy],
    tags: { strategy },
    gracefulStop: '10s',
  };
}

export const options = {
  scenarios,
  thresholds: {
    http_req_duration: ['p(95)<5000'],
    unexpected_failure_rate: ['rate<0.01'],
  },
};

export function setup() {
  const reset = http.post(`${BASE_URL}/api/admin/reset`);
  if (reset.status !== 200) {
    throw new Error(`Benchmark reset failed with HTTP ${reset.status}.`);
  }

  const statsResponse = http.get(`${BASE_URL}/api/admin/stats`);
  if (statsResponse.status !== 200) {
    throw new Error(`Unable to read benchmark stats: HTTP ${statsResponse.status}.`);
  }
  const stats = statsResponse.json();
  if (stats.available < SEAT_COUNT) {
    throw new Error(
      `Expected at least ${SEAT_COUNT} available seats after reset; got ${stats.available}.`,
    );
  }

  return { baseUrl: BASE_URL };
}

export function optimisticScenario(data) {
  runBookingAttempt(data.baseUrl, 'OPTIMISTIC');
}

export function pessimisticScenario(data) {
  runBookingAttempt(data.baseUrl, 'PESSIMISTIC');
}

export function redisScenario(data) {
  runBookingAttempt(data.baseUrl, 'REDIS');
}

export function teardown(data) {
  const response = http.get(`${data.baseUrl}/api/admin/stats`);
  if (response.status !== 200) {
    throw new Error(`Unable to verify final benchmark stats: HTTP ${response.status}.`);
  }

  const stats = response.json();
  const statusCountsMatch =
    stats.available + stats.locked + stats.booked === stats.total;
  const noOverselling = stats.booked <= SEAT_COUNT;
  console.log(
    `Final seats: available=${stats.available}, locked=${stats.locked}, ` +
      `booked=${stats.booked}, total=${stats.total}`,
  );
  if (!statusCountsMatch || !noOverselling) {
    throw new Error('Seat-state counts are inconsistent or booked seats exceed capacity.');
  }
}

function runBookingAttempt(baseUrl, strategy) {
  const seatIds = chooseSeatIds();
  const tags = { strategy, phase: 'lock' };
  lockAttempts.add(1, { strategy });

  const lockResponse = http.post(
    `${baseUrl}/api/bookings/lock?strategy=${strategy}`,
    JSON.stringify({ eventId: EVENT_ID, seatIds }),
    {
      headers: { 'Content-Type': 'application/json' },
      tags,
    },
  );

  if (lockResponse.status === 409) {
    lockConflicts.add(1, { strategy });
    successfulLockRate.add(false, { strategy });
    unexpectedFailureRate.add(false, { strategy, phase: 'lock' });
    return;
  }
  if (lockResponse.status !== 200) {
    successfulLockRate.add(false, { strategy });
    unexpectedFailureRate.add(true, { strategy, phase: 'lock' });
    return;
  }

  successfulLockRate.add(true, { strategy });
  unexpectedFailureRate.add(false, { strategy, phase: 'lock' });
  const lock = lockResponse.json();
  if (
    !check(lock, {
      'lock response has booking ID and token': (body) =>
        Number.isInteger(body.bookingId) && Boolean(body.lockToken),
    })
  ) {
    unexpectedFailureRate.add(true, { strategy, phase: 'lock-response' });
    return;
  }

  const idempotencyKey = `${strategy}-${__VU}-${__ITER}-${Date.now()}`;
  const confirmationResponse = http.post(
    `${baseUrl}/api/bookings/confirm`,
    JSON.stringify({ bookingId: lock.bookingId, lockToken: lock.lockToken }),
    {
      headers: {
        'Content-Type': 'application/json',
        'Idempotency-Key': idempotencyKey,
      },
      tags: { strategy, phase: 'confirm' },
    },
  );

  const confirmed = confirmationResponse.status === 200;
  unexpectedFailureRate.add(!confirmed, { strategy, phase: 'confirm' });
  if (confirmed) {
    confirmedBookings.add(1, { strategy });
  }
  check(confirmationResponse, {
    'confirmation succeeds': (response) => response.status === 200,
  });
}

function chooseSeatIds() {
  const chosenSeatIds = new Set();
  while (chosenSeatIds.size < SEATS_PER_ATTEMPT) {
    chosenSeatIds.add(
      randomIntBetween(FIRST_SEAT_ID, FIRST_SEAT_ID + SEAT_COUNT - 1),
    );
  }
  return [...chosenSeatIds];
}
