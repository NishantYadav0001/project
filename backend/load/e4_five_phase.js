import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate } from 'k6/metrics';
import { randomIntBetween } from 'k6';

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/+$/, '');
const EVENT_ID = Number(__ENV.EVENT_ID || 1);
const SEAT_COUNT = Number(__ENV.SEAT_COUNT || 50);
const PHASE_SECONDS = Number(__ENV.PHASE_SECONDS || 60);
const BASE_VUS = Number(__ENV.BASE_VUS || 10);
const RAMP_VUS = Number(__ENV.RAMP_VUS || 100);
const PEAK_VUS = Number(__ENV.PEAK_VUS || 300);
const EXPECTED_CONFLICTS = new Counter('seat_lock_conflicts');
const UNEXPECTED_FAILURES = new Rate('unexpected_failure_rate');
const COMPLETED_BOOKINGS = new Counter('completed_reserve_release_cycles');

if (
  !Number.isInteger(EVENT_ID) ||
  !Number.isInteger(SEAT_COUNT) ||
  SEAT_COUNT < 1 ||
  SEAT_COUNT > 10000 ||
  !Number.isInteger(PHASE_SECONDS) ||
  PHASE_SECONDS < 1 ||
  !Number.isInteger(BASE_VUS) ||
  !Number.isInteger(RAMP_VUS) ||
  !Number.isInteger(PEAK_VUS) ||
  BASE_VUS < 1 ||
  RAMP_VUS < BASE_VUS ||
  PEAK_VUS < RAMP_VUS
) {
  throw new Error('Invalid event, seat, phase-duration, or virtual-user configuration.');
}

const phaseDuration = `${PHASE_SECONDS}s`;

export const options = {
  scenarios: {
    e4_five_phase: {
      executor: 'ramping-vus',
      startVUs: BASE_VUS,
      stages: [
        { duration: phaseDuration, target: BASE_VUS },
        { duration: phaseDuration, target: RAMP_VUS },
        { duration: phaseDuration, target: PEAK_VUS },
        { duration: phaseDuration, target: RAMP_VUS },
        { duration: phaseDuration, target: BASE_VUS },
      ],
      gracefulRampDown: '10s',
    },
  },
  thresholds: {
    http_req_duration: ['p(95)<5000'],
    unexpected_failure_rate: ['rate<0.01'],
  },
};

export function setup() {
  const reset = http.post(`${BASE_URL}/api/admin/reset?seats=${SEAT_COUNT}&seed=7`);
  if (reset.status !== 200) {
    throw new Error(`Benchmark reset failed with HTTP ${reset.status}.`);
  }

  const eventsResponse = http.get(`${BASE_URL}/api/events`);
  if (eventsResponse.status !== 200) {
    throw new Error(`Unable to load events: HTTP ${eventsResponse.status}.`);
  }
  const events = eventsResponse.json();
  const event = events.find((item) => item.id === EVENT_ID);
  const show = event && event.shows && event.shows[0];
  if (!show) {
    throw new Error(`No show is available for event ${EVENT_ID}.`);
  }

  const seatsResponse = http.get(`${BASE_URL}/api/shows/${show.id}/seats`);
  if (seatsResponse.status !== 200) {
    throw new Error(`Unable to load show seats: HTTP ${seatsResponse.status}.`);
  }
  const seats = seatsResponse.json().map((seat) => seat.id);
  if (!seats.length) {
    throw new Error('No seats are available for the E4 trace.');
  }
  return { baseUrl: BASE_URL, showId: show.id, seatIds: seats, startedAt: Date.now() };
}

export default function (data) {
  const elapsedSeconds = Math.max(0, (Date.now() - data.startedAt) / 1000);
  const phase = phaseFor(elapsedSeconds);
  const seatId = data.seatIds[randomIntBetween(0, data.seatIds.length - 1)];
  const userId = `e4-${__VU}-${__ITER}`;
  const headers = { 'Content-Type': 'application/json' };
  const reserve = http.post(
    `${data.baseUrl}/api/bookings/reserve`,
    JSON.stringify({ showId: data.showId, seatIds: [seatId], userId }),
    {
      headers: { ...headers, 'Idempotency-Key': `${userId}-reserve` },
      tags: { experiment: 'E4', phase, operation: 'reserve' },
    },
  );

  if (reserve.status === 409) {
    EXPECTED_CONFLICTS.add(1, { phase });
    UNEXPECTED_FAILURES.add(false, { phase, operation: 'reserve' });
    sleep(0.05);
    return;
  }
  if (reserve.status !== 201) {
    UNEXPECTED_FAILURES.add(true, { phase, operation: 'reserve' });
    return;
  }
  UNEXPECTED_FAILURES.add(false, { phase, operation: 'reserve' });

  const booking = reserve.json();
  const release = http.post(
    `${data.baseUrl}/api/bookings/${booking.bookingId}/release`,
    JSON.stringify({ userId }),
    {
      headers,
      tags: { experiment: 'E4', phase, operation: 'release' },
    },
  );
  const released = check(release, {
    'reservation released': (response) => response.status === 200,
  });
  UNEXPECTED_FAILURES.add(!released, { phase, operation: 'release' });
  if (released) {
    COMPLETED_BOOKINGS.add(1, { phase });
  }
}

function phaseFor(elapsedSeconds) {
  if (elapsedSeconds < PHASE_SECONDS) return 'baseline';
  if (elapsedSeconds < 2 * PHASE_SECONDS) return 'ramp_up';
  if (elapsedSeconds < 3 * PHASE_SECONDS) return 'peak';
  if (elapsedSeconds < 4 * PHASE_SECONDS) return 'cool_down';
  return 'recovery';
}
