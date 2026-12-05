import http from 'k6/http';
import { check } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const baseUrl = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const venueSize = Number(__ENV.VENUE_SIZE || 50);
const targetRate = Number(__ENV.USERS || 10);
const holdSeconds = Number(__ENV.HOLD_SECONDS || 60);
const maxRetries = Number(__ENV.MAX_RETRIES || 2);
const payRate = Number(__ENV.PAY_RATE || 1);
const paymentFailureRate = Number(__ENV.PAYMENT_FAILURE_RATE || 0);
const abandonedHoldRate = Number(__ENV.ABANDON_RATE || 0);
const skew = (__ENV.SKEW || 'uniform').toLowerCase();
const zipfExponent = Number(__ENV.ZIPF_EXPONENT || 1.0);
const showId = Number(__ENV.SHOW_ID || 1);
const strategy = (__ENV.STRATEGY || '').trim().toUpperCase();
const loadModel = (__ENV.LOAD_MODEL || 'arrival-rate').toLowerCase();
const requestTimeout = __ENV.REQUEST_TIMEOUT || '10s';
const hotSetShift = String(__ENV.HOT_SET_SHIFT || 'false').toLowerCase() === 'true';
const phaseUsersRaw = __ENV.PHASE_USERS || '10,100,300,100,10';

const http409 = new Counter('http_409');
const http5xx = new Counter('http_5xx');
const requestTimeouts = new Counter('request_timeouts');
const successfulReservations = new Counter('successful_reservations');
const reservationAttempts = new Counter('reservation_attempts');
const successfulPayments = new Counter('successful_payments');
const rejectedReservations = new Counter('rejected_reservations');
const successfulHoldLatency = new Trend('successful_hold_latency', true);
const rejectedHoldLatency = new Trend('rejected_hold_latency', true);
const fcfsOrderSamples = new Counter('fcfs_order_samples');
const fcfsServerArrival = new Trend('fcfs_server_arrival_nanos');

const rate = Number.isFinite(targetRate) && targetRate > 0 ? targetRate : 1;
const hold = Number.isFinite(holdSeconds) && holdSeconds > 0 ? holdSeconds : 60;
const phaseUsers = phaseUsersRaw.split(',').map((v) => Number(v.trim()));
if (loadModel === 'five-phase' && (phaseUsers.length !== 5 || phaseUsers.some((v) => !Number.isFinite(v) || v < 1))) {
  throw new Error('PHASE_USERS must contain five positive arrival rates for five-phase mode.');
}
const peakRate = loadModel === 'five-phase' ? Math.max(...phaseUsers) : rate;
const preAllocatedVUs = Math.max(20, Math.min(peakRate, 500));
const maxVUs = Math.max(preAllocatedVUs, Math.min(peakRate * 5, 20000));
if (!['arrival-rate', 'vus', 'five-phase'].includes(loadModel)) {
  throw new Error('LOAD_MODEL must be arrival-rate, vus, or five-phase.');
}

const phaseDurationSeconds = Math.max(1, Math.floor(hold / 5));
const reservationScenario =
  loadModel === 'vus'
    ? {
        executor: 'ramping-vus',
        startVUs: 1,
        stages: [
          { target: rate, duration: '10s' },
          { target: rate, duration: `${hold}s` },
          { target: 0, duration: '10s' },
        ],
        gracefulRampDown: '10s',
      }
    : loadModel === 'five-phase'
      ? {
          executor: 'ramping-arrival-rate',
          startRate: Math.max(1, phaseUsers[0]),
          timeUnit: '1s',
          preAllocatedVUs,
          maxVUs,
          stages: [
            { target: phaseUsers[0], duration: `${phaseDurationSeconds}s` },
            { target: phaseUsers[1], duration: `${phaseDurationSeconds}s` },
            { target: phaseUsers[2], duration: `${phaseDurationSeconds}s` },
            { target: phaseUsers[3], duration: `${phaseDurationSeconds}s` },
            { target: phaseUsers[4], duration: `${phaseDurationSeconds}s` },
          ],
        }
      : {
          executor: 'ramping-arrival-rate',
          startRate: 1,
          timeUnit: '1s',
          preAllocatedVUs,
          maxVUs,
          stages: [
            { target: rate, duration: '10s' },
            { target: rate, duration: `${hold}s` },
            { target: 1, duration: '10s' },
          ],
        };

export const options = {
  summaryTrendStats: ['min', 'med', 'avg', 'max', 'p(95)', 'p(99)'],
  scenarios: {
    reservations: reservationScenario,
  },
};

function seededRandom(seed) {
  let state = seed >>> 0;
  return function random() {
    state ^= state << 13;
    state ^= state >>> 17;
    state ^= state << 5;
    return (state >>> 0) / 4294967296;
  };
}

let zipfWeights = [];
let zipfTotal = 0;
let cachedExponent = NaN;
function sampleZipf(size, random, exponent) {
  if (zipfWeights.length !== size || cachedExponent !== exponent) {
    zipfWeights = new Array(size);
    zipfTotal = 0;
    cachedExponent = exponent;
    for (let rank = 1; rank <= size; rank += 1) {
      zipfTotal += 1 / Math.pow(rank, exponent);
      zipfWeights[rank - 1] = zipfTotal;
    }
  }
  const target = random() * zipfTotal;
  let low = 0;
  let high = zipfWeights.length - 1;
  while (low < high) {
    const middle = Math.floor((low + high) / 2);
    if (target < zipfWeights[middle]) {
      high = middle;
    } else {
      low = middle + 1;
    }
  }
  return low;
}

export function setup() {
  const response = http.get(`${baseUrl}/api/events/${showId}/seats`, {
    timeout: '15s',
    tags: { name: 'list_seats' },
  });
  if (response.status !== 200) {
    throw new Error(`Seat lookup failed with HTTP ${response.status}`);
  }
  const seats = response.json();
  if (!Array.isArray(seats) || seats.length === 0) {
    throw new Error('Seat lookup returned no seats');
  }
  if (seats.length !== venueSize) {
    throw new Error(
      `Expected ${venueSize} seats after reset, received ${seats.length}`
    );
  }
  return { seatIds: seats.map((seat) => seat.id), startedAt: Date.now() };
}

function currentPhaseTag(startedAt) {
  if (loadModel !== 'five-phase') {
    return 'steady';
  }
  const elapsed = Math.max(0, (Date.now() - startedAt) / 1000);
  if (elapsed < phaseDurationSeconds) return 'warm-up';
  if (elapsed < 2 * phaseDurationSeconds) return 'ramp';
  if (elapsed < 3 * phaseDurationSeconds) return 'flash-spike';
  if (elapsed < 4 * phaseDurationSeconds) return 'hot-seat-shift';
  return 'decay';
}

function recordResponse(response, operation) {
  if (response.status === 409) {
    http409.add(1);
  }
  if (response.status >= 500) {
    http5xx.add(1);
  }
  if (response.status === 0 || response.status >= 500) {
    console.error(
      JSON.stringify({
        operation,
        status: response.status,
        url: response.url,
        error: response.error || '',
        body: String(response.body || '').slice(0, 512),
      })
    );
  }
  if (
    response.status === 0 &&
    response.error &&
    /timeout|timed out/i.test(response.error)
  ) {
    requestTimeouts.add(1);
  }
}

function requestOptions(idempotencyKey, name, phaseTag) {
  const headers = {
    'Content-Type': 'application/json',
    'Idempotency-Key': idempotencyKey,
  };
  if (strategy) {
    headers['X-Lock-Strategy'] = strategy;
  }
  return {
    timeout: requestTimeout,
    headers,
    tags: { name, phase: phaseTag },
  };
}

function retryable(response) {
  return response.status === 0 || response.status >= 500;
}

function reserve(seatIds, initialSeatId, userId, key, random, phaseTag) {
  const attemptedSeats = new Set([initialSeatId]);
  let seatId = initialSeatId;
  let idempotencyKey = key;
  let response;
  for (let attempt = 0; attempt <= maxRetries; attempt += 1) {
    const body = JSON.stringify({ showId, seatIds: [seatId], userId });
    reservationAttempts.add(1);
    response = http.post(
      `${baseUrl}/api/bookings/reserve`,
      body,
      requestOptions(idempotencyKey, 'reserve', phaseTag)
    );
    recordResponse(response, 'reserve');

    if (response.status === 201) {
      successfulHoldLatency.add(response.timings.duration);
    } else if (response.status === 409) {
      rejectedReservations.add(1);
      rejectedHoldLatency.add(response.timings.duration);
    }

    const arrivalNanos = Number(response.headers['X-Server-Arrival-Nanos']);
    if (Number.isFinite(arrivalNanos)) {
      fcfsServerArrival.add(arrivalNanos, {
        seat_id: String(seatId),
        outcome: String(response.status),
        instance: String(response.headers['X-Server-Instance'] || ''),
      });
      fcfsOrderSamples.add(1);
    }

    if (response.status === 201 || (!retryable(response) && response.status !== 409)) {
      break;
    }
    if (response.status === 409) {
      if (attempt === maxRetries) break;
      const availableSeats = seatIds.filter((candidate) => !attemptedSeats.has(candidate));
      if (availableSeats.length === 0) break;
      seatId = availableSeats[Math.floor(random() * availableSeats.length)];
      attemptedSeats.add(seatId);
      idempotencyKey = `${key}-seat-${attempt + 1}`;
    } else if (!retryable(response)) {
      break;
    }
  }

  check(response, {
    'reservation succeeded or was rejected': (res) =>
      res.status === 201 || res.status === 409,
  });
  return response;
}

function confirm(bookingId, userId, key, random, phaseTag) {
  const body = JSON.stringify({
    userId,
    simulateFailure: random() < paymentFailureRate,
  });
  let response;
  for (let attempt = 0; attempt <= maxRetries; attempt += 1) {
    response = http.post(
      `${baseUrl}/api/bookings/${bookingId}/confirm`,
      body,
      requestOptions(key, 'confirm', phaseTag)
    );
    recordResponse(response, 'confirm');
    if (!retryable(response)) {
      break;
    }
  }
  if (response.status === 200) {
    successfulPayments.add(1);
  }
  return response;
}

function abandon(bookingId, userId, phaseTag) {
  const body = JSON.stringify({ userId });
  let response;
  for (let attempt = 0; attempt <= maxRetries; attempt += 1) {
    response = http.post(
      `${baseUrl}/api/bookings/${bookingId}/release`,
      body,
      {
        timeout: requestTimeout,
        headers: { 'Content-Type': 'application/json' },
        tags: { name: 'release', phase: phaseTag },
      }
    );
    recordResponse(response, 'release');
    if (!retryable(response)) {
      break;
    }
  }
  return response;
}

export default function (data) {
  const seed = Number(__ENV.SEED || 1) + __VU * 1000003 + __ITER;
  const random = seededRandom(seed);
  const phaseTag = currentPhaseTag(data.startedAt);
  let index =
    skew === 'zipf'
      ? sampleZipf(data.seatIds.length, random, zipfExponent)
      : Math.floor(random() * data.seatIds.length);
  if (hotSetShift && (phaseTag === 'hot-seat-shift' || phaseTag === 'decay')) {
    index = (index + Math.floor(data.seatIds.length / 2)) % data.seatIds.length;
  }
  const seatId = data.seatIds[index];
  const userId = `k6-${__VU}-${__ITER}`;
  const key = `k6-${__ENV.SEED || '1'}-${__VU}-${__ITER}`;
  const response = reserve(data.seatIds, seatId, userId, key, random, phaseTag);

  if (response.status !== 201) {
    return;
  }

  successfulReservations.add(1);
  const reservation = response.json();
  if (random() < abandonedHoldRate) {
    return;
  }
  if (random() < payRate) {
    const payment = confirm(reservation.bookingId, userId, `${key}-pay`, random, phaseTag);
    if (payment.status !== 200) {
      abandon(reservation.bookingId, userId, phaseTag);
    }
  } else {
    abandon(reservation.bookingId, userId, phaseTag);
  }
}
