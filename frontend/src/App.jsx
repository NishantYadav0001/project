import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import {
  acquireLegacyLock,
  confirmBooking,
  confirmLegacyBooking,
  getAdminStats,
  getEventSeats,
  getEvents,
  getSeatsForShow,
  releaseBooking,
  reserveBooking,
  resetEvent,
} from './api/bookingApi.js'
import CheckoutPanel from './components/CheckoutPanel.jsx'
import SeatMap from './components/SeatMap.jsx'
import TelemetryDrawer from './components/TelemetryDrawer.jsx'
import TopBar from './components/TopBar.jsx'
import { useClock } from './hooks/useClock.js'
import { useSeatStream } from './hooks/useSeatStream.js'

const USER_STORAGE_KEY = 'seatline.session.userId'
const HOLD_STORAGE_PREFIX = 'seatline.session.hold.show.'
const STRATEGIES = ['OPTIMISTIC', 'PESSIMISTIC', 'REDIS']
const EMPTY_STATS = { available: 0, locked: 0, booked: 0, total: 0 }

function createId() {
  return globalThis.crypto?.randomUUID?.() ??
    `demo-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`
}

function getSessionUserId() {
  let value = sessionStorage.getItem(USER_STORAGE_KEY)
  if (!value) {
    value = `user-${createId().replaceAll('-', '').slice(0, 4).toLowerCase()}`
    sessionStorage.setItem(USER_STORAGE_KEY, value)
  }
  return value
}

function loadSavedHold(showId) {
  if (!showId) return null
  const key = `${HOLD_STORAGE_PREFIX}${showId}`
  const raw = sessionStorage.getItem(key)
  if (!raw) return null
  try {
    const saved = JSON.parse(raw)
    if (
      !saved?.bookingId ||
      !saved?.expiresAt ||
      !Array.isArray(saved.seatIds) ||
      !saved.reserveKey ||
      !saved.confirmKey
    ) {
      throw new Error('Stored reservation is incomplete.')
    }
    return saved
  } catch (error) {
    console.warn('Discarding invalid saved reservation.', error)
    sessionStorage.removeItem(key)
    return null
  }
}

function countSeats(seatList) {
  return seatList.reduce((counts, seat) => {
    if (seat.status === 'AVAILABLE') counts.available += 1
    if (seat.status === 'LOCKED') counts.locked += 1
    if (seat.status === 'BOOKED') counts.booked += 1
    counts.total += 1
    return counts
  }, { ...EMPTY_STATS })
}

function sortSeatLabels(seatList) {
  return [...seatList].sort((left, right) =>
    left.seatNumber.localeCompare(right.seatNumber, undefined, { numeric: true }),
  )
}

function getFirstShow(event) {
  return [...(event?.shows ?? [])].sort((left, right) => left.id - right.id)[0]
}

function describeError(error, title) {
  if (error.status === 409 && error.payload?.status === 'REFUND_REQUIRED') {
    return {
      type: 'refund',
      title: 'Late payment · refund required',
      message: error.payload.message || error.message,
      paymentReference: error.payload.paymentReference,
    }
  }
  return {
    type: 'conflict',
    title: title || (error.status === 409 ? 'Booking conflict' : 'Request failed'),
    message: error.message,
  }
}

export default function App() {
  const [events, setEvents] = useState([])
  const [eventId, setEventId] = useState('')
  const [showId, setShowId] = useState('')
  const [seats, setSeats] = useState([])
  const [stats, setStats] = useState(EMPTY_STATS)
  const [loadingEvents, setLoadingEvents] = useState(true)
  const [loadingSeats, setLoadingSeats] = useState(false)
  const [busy, setBusy] = useState(false)
  const [userId, setUserId] = useState(getSessionUserId)
  const [strategy, setStrategy] = useState('REDIS')
  const [selectedSeatIds, setSelectedSeatIds] = useState(() => new Set())
  const [hold, setHoldState] = useState(null)
  const [ticket, setTicket] = useState(null)
  const [outcome, setOutcome] = useState(null)
  const [paymentDelay, setPaymentDelay] = useState(0)
  const [simulateFailure, setSimulateFailure] = useState(false)
  const now = useClock()
  const [apiError, setApiError] = useState('')
  const [seatHint, setSeatHint] = useState('')
  const [telemetry, setTelemetry] = useState([])
  const [legacyHold, setLegacyHold] = useState(null)
  const [inventorySummary, setInventorySummary] = useState('')
  const [inventoryLoading, setInventoryLoading] = useState(false)
  const expiryHandled = useRef(new Set())
  const refreshSequence = useRef(0)

  const event = events.find((item) => String(item.id) === String(eventId))
  const show = event?.shows?.find((item) => String(item.id) === String(showId))
  const firstShow = getFirstShow(event)
  const canReset = Number(eventId) === 1 && Number(showId) === 1
  const orderedSeats = useMemo(() => sortSeatLabels(seats), [seats])
  const selectedSeats = useMemo(
    () => orderedSeats.filter((seat) => selectedSeatIds.has(seat.id)),
    [orderedSeats, selectedSeatIds],
  )

  const addTelemetry = useCallback((entry) => {
    setTelemetry((current) => [
      { ...entry, id: `${entry.timestamp}-${Math.random()}` },
      ...current,
    ].slice(0, 60))
  }, [])

  const persistHold = useCallback((nextHold) => {
    setHoldState(nextHold)
    if (!showId) return
    const storageKey = `${HOLD_STORAGE_PREFIX}${showId}`
    if (nextHold) {
      sessionStorage.setItem(storageKey, JSON.stringify(nextHold))
    } else {
      sessionStorage.removeItem(storageKey)
    }
  }, [showId])

  const refreshSeats = useCallback(async (requestedEventId, requestedShowId) => {
    if (!requestedShowId) return
    const sequence = ++refreshSequence.current
    setLoadingSeats(true)
    try {
      const currentSeats = await getSeatsForShow(requestedShowId, addTelemetry)
      if (sequence !== refreshSequence.current) return
      if (!Array.isArray(currentSeats)) {
        throw new Error('The seat inventory response was not a list.')
      }
      setSeats(currentSeats)
      const availableIds = new Set(
        currentSeats.filter((seat) => seat.status === 'AVAILABLE').map((seat) => seat.id),
      )
      setSelectedSeatIds((current) => {
        const next = new Set([...current].filter((seatId) => availableIds.has(seatId)))
        return next.size === current.size ? current : next
      })
      const benchmarkShow = Number(requestedEventId) === 1 && Number(requestedShowId) === 1
      if (benchmarkShow) {
        const benchmarkStats = await getAdminStats(addTelemetry)
        if (sequence !== refreshSequence.current) return
        setStats(benchmarkStats)
      } else {
        setStats(countSeats(currentSeats))
      }
      setApiError('')
    } catch (error) {
      if (sequence === refreshSequence.current) {
        setApiError(error.message || 'Unable to refresh seat inventory.')
      }
    } finally {
      if (sequence === refreshSequence.current) setLoadingSeats(false)
    }
  }, [addTelemetry])

  const onStreamUpdate = useCallback((update) => {
    addTelemetry({
      action: 'SSE_UPDATE',
      strategy,
      status: 'push',
      latencyMs: null,
      idempotencyKey: '',
      timestamp: new Date().toISOString(),
    })
    if (Number(update.eventId) === Number(eventId)) {
      void refreshSeats(eventId, showId)
    }
  }, [addTelemetry, eventId, refreshSeats, showId, strategy])

  const onStreamError = useCallback((message) => {
    setApiError(`Live stream payload error: ${message}`)
  }, [])

  const { status: streamStatus, reconnect } = useSeatStream(
    eventId,
    onStreamUpdate,
    onStreamError,
  )

  useEffect(() => {
    let active = true
    async function loadCatalog() {
      setLoadingEvents(true)
      try {
        const catalog = await getEvents(addTelemetry)
        if (!Array.isArray(catalog) || catalog.length === 0) {
          throw new Error('The event catalog is empty.')
        }
        const availableEvent = catalog.find((item) => item.shows?.length) 
        if (!availableEvent) throw new Error('The event catalog has no scheduled shows.')
        if (!active) return
        setEvents(catalog)
        const nextEventId = String(availableEvent.id)
        const nextShowId = String(getFirstShow(availableEvent).id)
        const savedHold = loadSavedHold(nextShowId)
        setEventId(nextEventId)
        setShowId(nextShowId)
        setHoldState(savedHold)
        setPaymentDelay(savedHold?.confirmPayload?.simulateDelayMs ?? 0)
        setSimulateFailure(Boolean(savedHold?.confirmPayload?.simulateFailure))
        setApiError('')
        await refreshSeats(nextEventId, nextShowId)
      } catch (error) {
        if (active) setApiError(`Event catalog failed: ${error.message}`)
      } finally {
        if (active) setLoadingEvents(false)
      }
    }
    void loadCatalog()
    return () => {
      active = false
    }
  }, [addTelemetry, refreshSeats])

  useEffect(() => {
    if (!hold || Date.parse(hold.expiresAt) > now) return
    if (expiryHandled.current.has(hold.bookingId)) return
    expiryHandled.current.add(hold.bookingId)
    persistHold(null)
    setOutcome({
      type: 'conflict',
      title: 'Reservation expired',
      message: 'The seat hold reached its expiry time. The seat map is refreshing.',
    })
    void refreshSeats(eventId, showId)
  }, [eventId, hold, now, persistHold, refreshSeats, showId])

  const handleUserIdChange = (value) => {
    setUserId(value)
    sessionStorage.setItem(USER_STORAGE_KEY, value)
  }

  const handleEventChange = (nextEventId) => {
    const nextEvent = events.find((item) => String(item.id) === String(nextEventId))
    const nextShowId = String(getFirstShow(nextEvent)?.id ?? '')
    const savedHold = loadSavedHold(nextShowId)
    refreshSequence.current += 1
    setEventId(nextEventId)
    setShowId(nextShowId)
    setSeats([])
    setStats(EMPTY_STATS)
    setSelectedSeatIds(new Set())
    setSeatHint('')
    setHoldState(savedHold)
    setPaymentDelay(savedHold?.confirmPayload?.simulateDelayMs ?? 0)
    setSimulateFailure(Boolean(savedHold?.confirmPayload?.simulateFailure))
    setLegacyHold(null)
    if (nextShowId) void refreshSeats(nextEventId, nextShowId)
  }

  const handleShowChange = (nextShowId) => {
    const savedHold = loadSavedHold(nextShowId)
    refreshSequence.current += 1
    setShowId(nextShowId)
    setSeats([])
    setStats(EMPTY_STATS)
    setSelectedSeatIds(new Set())
    setSeatHint('')
    setHoldState(savedHold)
    setPaymentDelay(savedHold?.confirmPayload?.simulateDelayMs ?? 0)
    setSimulateFailure(Boolean(savedHold?.confirmPayload?.simulateFailure))
    setLegacyHold(null)
    void refreshSeats(eventId, nextShowId)
  }

  const handleSeatClick = (seat) => {
    if (seat.status !== 'AVAILABLE') {
      const explanation = seat.status === 'BOOKED'
        ? `${seat.seatNumber} is booked.`
        : hold?.seatIds.includes(seat.id)
          ? `${seat.seatNumber} is held by your booking until ${new Date(hold.expiresAt).toLocaleTimeString()}.`
          : `${seat.seatNumber} is held by another booking. The seat API does not expose its owner or expiry.`
      setSeatHint(explanation)
      return
    }
    if (hold || legacyHold || busy) return
    setSeatHint('')
    setSelectedSeatIds((current) => {
      const next = new Set(current)
      if (next.has(seat.id)) next.delete(seat.id)
      else next.add(seat.id)
      return next
    })
  }

  const buildHoldRecord = (response, payload, reserveKey, selectedStrategy) => {
    const seatNumbers = (response.seatIds ?? payload.seatIds)
      .map((id) => seats.find((seat) => seat.id === id)?.seatNumber ?? `#${id}`)
      .sort((left, right) => left.localeCompare(right, undefined, { numeric: true }))
    return {
      bookingId: response.bookingId,
      status: response.status,
      eventId: Number(eventId),
      showId: Number(showId),
      eventName: event?.name ?? `Event #${eventId}`,
      venue: event?.venue ?? '',
      showName: show?.screenName ?? `Show #${showId}`,
      seatIds: response.seatIds ?? payload.seatIds,
      seatNumbers,
      userId: payload.userId,
      strategy: selectedStrategy,
      expiresAt: response.expiresAt,
      reserveKey,
      reservePayload: payload,
      confirmKey: createId(),
      confirmPayload: {
        userId: payload.userId,
        simulateDelayMs: 0,
        simulateFailure: false,
      },
    }
  }

  const handleReserve = async () => {
    if (busy || !selectedSeats.length || !userId.trim()) return
    const payload = {
      showId: Number(showId),
      seatIds: selectedSeats.map((seat) => seat.id).sort((left, right) => left - right),
      userId: userId.trim(),
    }
    const reserveKey = createId()
    const activeStrategy = strategy
    setBusy(true)
    setOutcome(null)
    setTicket(null)
    setApiError('')
    try {
      const response = await reserveBooking(payload, activeStrategy, reserveKey, addTelemetry)
      const nextHold = buildHoldRecord(response, payload, reserveKey, activeStrategy)
      persistHold(nextHold)
      setPaymentDelay(0)
      setSimulateFailure(false)
      setSelectedSeatIds(new Set())
      await refreshSeats(eventId, showId)
    } catch (error) {
      setOutcome(describeError(error, error.status === 409 ? 'Seat conflict · reservation not created' : 'Could not reserve seats'))
      await refreshSeats(eventId, showId)
    } finally {
      setBusy(false)
    }
  }

  const handleRetryReserve = async () => {
    if (!hold || busy) return
    setBusy(true)
    try {
      const response = await reserveBooking(
        hold.reservePayload,
        hold.strategy,
        hold.reserveKey,
        addTelemetry,
      )
      persistHold(buildHoldRecordWithExistingKeys(response, hold))
      setOutcome({
        type: 'success',
        title: 'Idempotent reserve replay',
        message: 'The same reserve key and request returned the cached booking response.',
      })
      await refreshSeats(eventId, showId)
    } catch (error) {
      setOutcome(describeError(error, 'Reserve replay failed'))
      await refreshSeats(eventId, showId)
    } finally {
      setBusy(false)
    }
  }

  const buildHoldRecordWithExistingKeys = (response, previous) => ({
    ...previous,
    bookingId: response.bookingId,
    expiresAt: response.expiresAt,
    seatIds: response.seatIds,
  })

  const makeTicket = (response, booking, legacy = false) => ({
    bookingId: response.bookingId ?? booking.bookingId,
    status: response.status ?? 'CONFIRMED',
    seatNumbers: booking.seatNumbers,
    eventName: booking.eventName,
    venue: booking.venue,
    showName: booking.showName,
    paymentReference: response.paymentReference,
    confirmedAt: response.updatedAt ?? response.confirmedAt ?? new Date().toISOString(),
    idempotencyKey: booking.confirmKey,
    confirmPayload: booking.confirmPayload,
    strategy: booking.strategy,
    legacy,
  })

  const performConfirmation = async (booking, payload, key) => {
    setBusy(true)
    setOutcome(null)
    try {
      const response = await confirmBooking(
        booking.bookingId,
        payload,
        booking.strategy,
        key,
        addTelemetry,
      )
      setTicket(makeTicket(response, { ...booking, confirmKey: key, confirmPayload: payload }))
      persistHold(null)
      await refreshSeats(eventId, showId)
    } catch (error) {
      if (error.status === 409 && error.payload?.status === 'REFUND_REQUIRED') {
        persistHold(null)
        setOutcome(describeError(error))
      } else {
        setOutcome(describeError(error, error.status === 409 ? 'Confirmation conflict' : 'Confirmation failed'))
        if (error.status === 410) persistHold(null)
      }
      await refreshSeats(eventId, showId)
    } finally {
      setBusy(false)
    }
  }

  const handleConfirm = () => {
    if (!hold || busy) return
    void performConfirmation(hold, hold.confirmPayload, hold.confirmKey)
  }

  const handleRetryConfirm = () => {
    if (!hold || busy) return
    void performConfirmation(hold, hold.confirmPayload, hold.confirmKey)
  }

  const handleRelease = async () => {
    if (!hold || busy) return
    setBusy(true)
    try {
      await releaseBooking(hold.bookingId, hold.userId, hold.strategy, addTelemetry)
      persistHold(null)
      setOutcome({
        type: 'success',
        title: 'Hold released',
        message: 'Your seats are available again.',
      })
      await refreshSeats(eventId, showId)
    } catch (error) {
      setOutcome(describeError(error, 'Release failed'))
      await refreshSeats(eventId, showId)
    } finally {
      setBusy(false)
    }
  }

  const updatePaymentSettings = (updates) => {
    if (Object.hasOwn(updates, 'delayMs')) setPaymentDelay(updates.delayMs)
    if (Object.hasOwn(updates, 'simulateFailure')) setSimulateFailure(updates.simulateFailure)
    setOutcome(null)
    if (!hold) return

    const nextPayload = {
      ...hold.confirmPayload,
      ...(Object.hasOwn(updates, 'delayMs') ? { simulateDelayMs: updates.delayMs } : {}),
      ...(Object.hasOwn(updates, 'simulateFailure') ? { simulateFailure: updates.simulateFailure } : {}),
    }
    if (
      nextPayload.simulateDelayMs === hold.confirmPayload.simulateDelayMs &&
      nextPayload.simulateFailure === hold.confirmPayload.simulateFailure
    ) {
      return
    }
    persistHold({
      ...hold,
      confirmPayload: nextPayload,
      confirmKey: createId(),
    })
  }

  const handleReset = async () => {
    if (!canReset || busy) return
    if (!window.confirm('Reset Event 1? This clears its bookings and releases its held seats.')) return
    setBusy(true)
    try {
      const freshStats = await resetEvent(addTelemetry)
      setStats(freshStats)
      sessionStorage.removeItem(`${HOLD_STORAGE_PREFIX}1`)
      setLegacyHold(null)
      if (Number(showId) === 1) {
        setHoldState(null)
        setSelectedSeatIds(new Set())
      }
      setTicket(null)
      setOutcome(null)
      await refreshSeats(eventId, showId)
    } catch (error) {
      setOutcome(describeError(error, 'Reset failed'))
    } finally {
      setBusy(false)
    }
  }

  const handleLoadEventInventory = async () => {
    if (!eventId || inventoryLoading) return
    setInventoryLoading(true)
    try {
      const inventory = await getEventSeats(eventId, addTelemetry)
      const totals = countSeats(inventory)
      setInventorySummary(
        `Event ${eventId} first show · ${totals.total} seats · ${totals.available} available · ${totals.locked} locked · ${totals.booked} booked.`,
      )
    } catch (error) {
      setInventorySummary(`Inventory request failed: ${error.message}`)
    } finally {
      setInventoryLoading(false)
    }
  }

  const handleLegacyLock = async () => {
    if (!eventId || !canUseLegacy || busy) return
    setBusy(true)
    try {
      const seatIds = selectedSeats.map((seat) => seat.id).sort((left, right) => left - right)
      const response = await acquireLegacyLock(Number(eventId), seatIds, strategy, addTelemetry)
      const seatNumbers = (response.seatIds ?? seatIds)
        .map((id) => seats.find((seat) => seat.id === id)?.seatNumber ?? `#${id}`)
        .sort((left, right) => left.localeCompare(right, undefined, { numeric: true }))
      setLegacyHold({
        ...response,
        eventId: Number(eventId),
        showId: Number(showId),
        strategy,
        seatNumbers,
        eventName: event?.name ?? `Event #${eventId}`,
        venue: event?.venue ?? '',
        showName: show?.screenName ?? `Show #${showId}`,
        confirmKey: createId(),
      })
      setSelectedSeatIds(new Set())
      await refreshSeats(eventId, showId)
    } catch (error) {
      setOutcome(describeError(error, 'Legacy lock failed'))
      await refreshSeats(eventId, showId)
    } finally {
      setBusy(false)
    }
  }

  const handleLegacyConfirm = async () => {
    if (!legacyHold || busy) return
    setBusy(true)
    try {
      const response = await confirmLegacyBooking(
        legacyHold.bookingId,
        legacyHold.lockToken,
        legacyHold.strategy,
        legacyHold.confirmKey,
        addTelemetry,
      )
      const legacyTicket = makeTicket(
        response,
        {
          ...legacyHold,
          confirmPayload: { bookingId: legacyHold.bookingId, lockToken: legacyHold.lockToken },
        },
        true,
      )
      setTicket(legacyTicket)
      setLegacyHold(null)
      setOutcome(null)
      await refreshSeats(eventId, showId)
    } catch (error) {
      setOutcome(describeError(error, 'Legacy confirmation failed'))
      await refreshSeats(eventId, showId)
    } finally {
      setBusy(false)
    }
  }

  const handleTicketReplay = async () => {
    if (!ticket || busy) return
    setBusy(true)
    try {
      const response = ticket.legacy
        ? await confirmLegacyBooking(
          ticket.bookingId,
          ticket.confirmPayload.lockToken,
          ticket.strategy,
          ticket.idempotencyKey,
          addTelemetry,
        )
        : await confirmBooking(
          ticket.bookingId,
          ticket.confirmPayload,
          ticket.strategy,
          ticket.idempotencyKey,
          addTelemetry,
        )
      setTicket((current) => current && {
        ...current,
        confirmedAt: response.updatedAt ?? response.confirmedAt ?? current.confirmedAt,
      })
      setOutcome({
        type: 'success',
        title: 'Idempotent confirmation replay',
        message: 'The same confirmation key and request returned the cached response.',
      })
      await refreshSeats(eventId, showId)
    } catch (error) {
      setOutcome(describeError(error, 'Confirmation replay failed'))
    } finally {
      setBusy(false)
    }
  }

  const canUseLegacy =
    selectedSeats.length > 0 &&
    !hold &&
    !legacyHold &&
    Boolean(firstShow && Number(firstShow.id) === Number(showId))

  return (
    <div className="min-h-screen text-slate-100">
      <TopBar
        events={events}
        eventId={eventId}
        showId={showId}
        strategy={strategy}
        userId={userId}
        streamStatus={streamStatus}
        stats={stats}
        busy={busy || loadingSeats || loadingEvents}
        disableSelection={busy || Boolean(legacyHold)}
        canReset={canReset}
        onEventChange={handleEventChange}
        onShowChange={handleShowChange}
        onStrategyChange={(value) => STRATEGIES.includes(value) && setStrategy(value)}
        onUserIdChange={handleUserIdChange}
        onRefresh={() => refreshSeats(eventId, showId)}
        onReset={handleReset}
        onReconnect={reconnect}
      />

      <main className="mx-auto max-w-[1500px] px-4 py-5 sm:px-6 lg:px-8 lg:py-7">
        {apiError && (
          <div role="alert" className="mb-5 flex items-start justify-between gap-3 rounded-2xl border border-rose-500/25 bg-rose-950/30 px-4 py-3 text-xs text-rose-200">
            <span>{apiError}</span>
            <button type="button" onClick={() => setApiError('')} aria-label="Dismiss error" className="text-rose-300 hover:text-white">×</button>
          </div>
        )}

        <div className="mb-5 flex flex-wrap items-end justify-between gap-3">
          <div>
            <p className="text-[10px] font-bold uppercase tracking-[0.22em] text-indigo-300">Select · reserve · enjoy</p>
            <h1 className="mt-1 text-2xl font-bold tracking-tight text-white sm:text-3xl">
              {event?.name ?? (loadingEvents ? 'Loading events…' : 'Ticket booking')}
            </h1>
            <p className="mt-1 text-xs text-slate-500">
              {event?.venue ?? 'Choose seats and watch inventory update across browser windows.'}
              {show ? ` · ${show.screenName}` : ''}
            </p>
          </div>
          <div className="rounded-xl border border-slate-800 bg-slate-900/60 px-3 py-2 text-[10px] text-slate-400">
            Strategy: <span className="font-mono font-bold text-indigo-200">{strategy}</span>
            <span className="px-2 text-slate-700">·</span>
            SSE <span className={streamStatus === 'live' ? 'font-semibold text-emerald-300' : 'font-semibold text-amber-300'}>{streamStatus}</span>
          </div>
        </div>

        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1.8fr)_minmax(19rem,0.82fr)]">
          <SeatMap
            seats={orderedSeats}
            selectedSeatIds={selectedSeatIds}
            heldSeatIds={hold?.seatIds ?? []}
            loading={loadingSeats}
            seatHint={seatHint}
            onSeatClick={handleSeatClick}
          />
          <CheckoutPanel
            selectedSeats={selectedSeats}
            userId={userId}
            strategy={strategy}
            hold={hold}
            ticket={ticket}
            outcome={outcome}
            delayMs={paymentDelay}
            simulateFailure={simulateFailure}
            now={now}
            busy={busy}
            onReserve={handleReserve}
            onRetryReserve={handleRetryReserve}
            onConfirm={handleConfirm}
            onRetryConfirm={handleRetryConfirm}
            onRelease={handleRelease}
            onPaymentSettingsChange={updatePaymentSettings}
            onDelayPreset={(delayMs) => updatePaymentSettings({ delayMs })}
            onReplayTicket={handleTicketReplay}
          />
        </div>

        <TelemetryDrawer
          rows={telemetry}
          eventId={eventId || '—'}
          showId={showId || '—'}
          selectedCount={selectedSeats.length}
          canUseLegacy={canUseLegacy}
          legacyHold={legacyHold}
          inventorySummary={inventorySummary}
          inventoryLoading={inventoryLoading}
          busy={busy}
          onLoadInventory={handleLoadEventInventory}
          onLegacyLock={handleLegacyLock}
          onLegacyConfirm={handleLegacyConfirm}
          onClear={() => setTelemetry([])}
        />
        <footer className="py-5 text-center text-[9px] text-slate-700">
          Seatline demo · Live inventory is authoritative from the booking service
        </footer>
      </main>
    </div>
  )
}
