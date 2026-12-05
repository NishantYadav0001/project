export class ApiError extends Error {
  constructor(message, status, payload) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.payload = payload
  }
}

async function request(path, options = {}) {
  const {
    action = 'API',
    strategy = '—',
    idempotencyKey = '',
    onTelemetry,
    body,
    headers = {},
    ...fetchOptions
  } = options
  const startedAt = performance.now()
  let status = 0

  try {
    const response = await fetch(path, {
      ...fetchOptions,
      headers: {
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
    status = response.status
    const text = await response.text()
    let payload = null
    if (text) {
      try {
        payload = JSON.parse(text)
      } catch {
        payload = text
      }
    }

    if (!response.ok) {
      const message =
        (payload && typeof payload === 'object' && payload.message) ||
        `Request failed with HTTP ${response.status}.`
      throw new ApiError(message, response.status, payload)
    }
    return payload
  } catch (error) {
    if (error instanceof ApiError) throw error
    throw new ApiError(
      error instanceof Error ? error.message : 'Unable to reach the booking service.',
      0,
      null,
    )
  } finally {
    onTelemetry?.({
      action,
      strategy,
      status,
      latencyMs: Math.round(performance.now() - startedAt),
      idempotencyKey,
      timestamp: new Date().toISOString(),
    })
  }
}

export function getEvents(onTelemetry) {
  return request('/api/events', { action: 'EVENTS', onTelemetry })
}

export function getSeatsForShow(showId, onTelemetry) {
  return request(`/api/shows/${showId}/seats`, {
    action: 'SEATS',
    onTelemetry,
  })
}

export function getEventSeats(eventId, onTelemetry) {
  return request(`/api/events/${eventId}/seats`, {
    action: 'EVENT_SEATS',
    onTelemetry,
  })
}

export function getAdminStats(onTelemetry) {
  return request('/api/admin/stats', {
    action: 'STATS',
    onTelemetry,
  })
}

export function resetEvent(onTelemetry) {
  return request('/api/admin/reset', {
    method: 'POST',
    action: 'RESET',
    onTelemetry,
  })
}

export function reserveBooking(payload, strategy, idempotencyKey, onTelemetry) {
  return request('/api/bookings/reserve', {
    method: 'POST',
    action: 'RESERVE',
    strategy,
    idempotencyKey,
    onTelemetry,
    headers: {
      'Idempotency-Key': idempotencyKey,
      'X-Lock-Strategy': strategy,
    },
    body: payload,
  })
}

export function confirmBooking(
  bookingId,
  payload,
  strategy,
  idempotencyKey,
  onTelemetry,
) {
  return request(`/api/bookings/${bookingId}/confirm`, {
    method: 'POST',
    action: 'CONFIRM',
    strategy,
    idempotencyKey,
    onTelemetry,
    headers: {
      'Idempotency-Key': idempotencyKey,
      'X-Lock-Strategy': strategy,
    },
    body: payload,
  })
}

export function releaseBooking(bookingId, userId, strategy, onTelemetry) {
  return request(`/api/bookings/${bookingId}/release`, {
    method: 'POST',
    action: 'RELEASE',
    strategy,
    onTelemetry,
    body: { userId },
  })
}

export function acquireLegacyLock(
  eventId,
  seatIds,
  strategy,
  onTelemetry,
) {
  return request(
    `/api/bookings/lock?strategy=${encodeURIComponent(strategy)}`,
    {
      method: 'POST',
      action: 'LEGACY_LOCK',
      strategy,
      onTelemetry,
      body: { eventId, seatIds },
    },
  )
}

export function confirmLegacyBooking(
  bookingId,
  lockToken,
  strategy,
  idempotencyKey,
  onTelemetry,
) {
  return request('/api/bookings/confirm', {
    method: 'POST',
    action: 'LEGACY_CONFIRM',
    strategy,
    idempotencyKey,
    onTelemetry,
    headers: {
      'Idempotency-Key': idempotencyKey,
      'X-Lock-Strategy': strategy,
    },
    body: { bookingId, lockToken },
  })
}
