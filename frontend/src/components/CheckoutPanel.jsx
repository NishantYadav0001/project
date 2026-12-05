import {
  AlertTriangle,
  CheckCircle2,
  Clock3,
  CreditCard,
  LockKeyhole,
  UnlockKeyhole,
} from 'lucide-react'
import TicketCard from './TicketCard.jsx'

function formatCountdown(hold, now) {
  if (!hold) return '00:00'
  const remaining = Math.max(0, Date.parse(hold.expiresAt) - now)
  const seconds = Math.ceil(remaining / 1000)
  return `${String(Math.floor(seconds / 60)).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`
}

function KeyValue({ label, value }) {
  return (
    <div className="flex items-center justify-between gap-3">
      <span className="text-[10px] text-slate-500">{label}</span>
      <span className="max-w-[65%] truncate font-mono text-[10px] text-slate-300" title={value}>
        {value}
      </span>
    </div>
  )
}

export default function CheckoutPanel({
  selectedSeats,
  userId,
  strategy,
  hold,
  ticket,
  outcome,
  delayMs,
  simulateFailure,
  now,
  busy,
  onReserve,
  onRetryReserve,
  onConfirm,
  onRetryConfirm,
  onRelease,
  onPaymentSettingsChange,
  onDelayPreset,
  onReplayTicket,
}) {
  const remaining = hold ? Date.parse(hold.expiresAt) - now : 0
  const countdown = formatCountdown(hold, now)
  const selectedLabel = selectedSeats.map((seat) => seat.seatNumber).join(', ')

  return (
    <aside className="space-y-4 lg:sticky lg:top-5 lg:self-start">
      {outcome && <OutcomeCard outcome={outcome} />}

      <section className="rounded-3xl border border-slate-800/90 bg-slate-900/75 p-5 shadow-2xl shadow-black/20">
        <div className="flex items-center justify-between gap-3">
          <div>
            <p className="text-[10px] font-bold uppercase tracking-[0.2em] text-slate-500">Checkout</p>
            <h2 className="mt-1 text-base font-bold text-white">
              {hold ? 'Your seat hold' : 'Your selection'}
            </h2>
          </div>
          <span className="rounded-lg border border-slate-700 bg-slate-950 px-2 py-1 font-mono text-[10px] text-slate-300">
            {hold?.userId ?? userId}
          </span>
        </div>

        {!hold ? (
          <div className="mt-5">
            <div className="rounded-2xl border border-slate-800 bg-slate-950/70 p-4">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-slate-300">Selected seats</span>
                <span className="rounded-full bg-indigo-400/10 px-2 py-0.5 font-mono text-[10px] text-indigo-200">
                  {selectedSeats.length}
                </span>
              </div>
              <p className={`mt-2 min-h-6 font-mono text-sm font-semibold ${selectedLabel ? 'text-white' : 'text-slate-600'}`}>
                {selectedLabel || 'Choose seats from the map'}
              </p>
            </div>
            <div className="mt-4 flex items-center justify-between text-[11px]">
              <span className="text-slate-500">Concurrency strategy</span>
              <span className="font-mono font-bold text-indigo-200">{strategy}</span>
            </div>
            <button
              type="button"
              onClick={onReserve}
              disabled={busy || selectedSeats.length === 0 || !userId.trim()}
              className="mt-4 flex w-full items-center justify-center gap-2 rounded-xl bg-indigo-500 px-4 py-3 text-sm font-bold text-white shadow-lg shadow-indigo-950/50 transition hover:bg-indigo-400 disabled:cursor-not-allowed disabled:bg-slate-800 disabled:text-slate-500"
            >
              <LockKeyhole size={16} />
              {busy ? 'Reserving…' : 'Reserve seats'}
            </button>
            <p className="mt-3 text-center text-[10px] leading-5 text-slate-500">
              A reservation holds seats temporarily. Payment is simulated at confirmation.
            </p>
          </div>
        ) : (
          <div className="mt-5 space-y-4">
            <div className="rounded-2xl border border-amber-400/20 bg-amber-400/[0.045] p-4">
              <div className="flex items-center justify-between gap-3">
                <span className="inline-flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-[0.15em] text-amber-200">
                  <LockKeyhole size={13} /> Pending hold
                </span>
                <span className="rounded-full border border-amber-400/20 bg-amber-400/10 px-2 py-0.5 font-mono text-[9px] text-amber-100">
                  #{hold.bookingId}
                </span>
              </div>
              <p className="mt-2 font-mono text-sm font-semibold text-white">
                {hold.seatNumbers.join(', ')}
              </p>
              <p className="mt-1 truncate text-[10px] text-slate-400">
                {hold.eventName} · {hold.showName}
              </p>
              <div className="mt-4 flex items-center justify-between rounded-xl border border-slate-800/80 bg-slate-950/70 px-3 py-2.5">
                <span className="inline-flex items-center gap-1.5 text-[10px] text-slate-400">
                  <Clock3 size={13} /> Hold expires in
                </span>
                <span className={`font-mono text-lg font-bold ${remaining <= 30_000 ? 'text-rose-300' : 'text-amber-200'}`}>
                  {countdown}
                </span>
              </div>
              <p className="mt-2 text-right text-[9px] text-slate-600">
                Expires {new Date(hold.expiresAt).toLocaleTimeString()}
              </p>
            </div>

            <div className="space-y-2 rounded-2xl border border-slate-800 bg-slate-950/60 p-3">
              <p className="text-[9px] font-bold uppercase tracking-[0.16em] text-slate-500">
                Idempotency replay
              </p>
              <KeyValue label="Reserve key" value={hold.reserveKey} />
              <KeyValue label="Confirm key" value={hold.confirmKey} />
              <div className="grid grid-cols-2 gap-2 pt-1">
                <button
                  type="button"
                  onClick={onRetryReserve}
                  disabled={busy}
                  className="rounded-lg border border-indigo-400/20 bg-indigo-400/5 px-2 py-2 text-[10px] font-semibold text-indigo-200 hover:bg-indigo-400/10 disabled:opacity-50"
                >
                  Retry same reserve
                </button>
                <button
                  type="button"
                  onClick={onRetryConfirm}
                  disabled={busy}
                  className="rounded-lg border border-indigo-400/20 bg-indigo-400/5 px-2 py-2 text-[10px] font-semibold text-indigo-200 hover:bg-indigo-400/10 disabled:opacity-50"
                >
                  Retry same confirm
                </button>
              </div>
            </div>

            <details className="group rounded-2xl border border-slate-800 bg-slate-950/50">
              <summary className="flex cursor-pointer list-none items-center justify-between px-3 py-3 text-xs font-semibold text-slate-300">
                <span className="inline-flex items-center gap-2"><CreditCard size={14} className="text-slate-400" /> Mock payment simulator</span>
                <span className="text-slate-600 transition group-open:rotate-180">⌄</span>
              </summary>
              <div className="space-y-3 border-t border-slate-800 px-3 py-3">
                <div>
                  <label htmlFor="payment-delay" className="text-[10px] font-semibold text-slate-400">
                    Simulate delay (ms) · max 30,000
                  </label>
                  <input
                    id="payment-delay"
                    type="number"
                    min="0"
                    max="30000"
                    step="100"
                    value={delayMs}
                    disabled={busy}
                    onChange={(event) => onPaymentSettingsChange({
                      delayMs: Math.max(0, Math.min(30_000, Number(event.target.value) || 0)),
                    })}
                    className="mt-1.5 w-full rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 font-mono text-xs text-white"
                  />
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {[0, 2000, 3000].map((preset) => (
                    <button
                      key={preset}
                      type="button"
                      onClick={() => onDelayPreset(preset)}
                      disabled={busy}
                      className="rounded-md border border-slate-700 px-2 py-1 text-[9px] text-slate-400 hover:border-slate-500 hover:text-white"
                    >
                      {preset === 3000 ? 'Expire hold · 3000ms' : `${preset}ms`}
                    </button>
                  ))}
                </div>
                <label className="flex cursor-pointer items-center gap-2 text-[10px] text-slate-300">
                  <input
                    type="checkbox"
                    checked={simulateFailure}
                    disabled={busy}
                    onChange={(event) => onPaymentSettingsChange({ simulateFailure: event.target.checked })}
                    className="h-3.5 w-3.5 accent-rose-500"
                  />
                  Simulate payment failure (402)
                </label>
                <p className="text-[9px] leading-4 text-slate-600">
                  For the 3000ms late-payment demo, start the backend with BOOKING_HOLD_DURATION=PT2S. The backend caps payment delay at 30 seconds.
                </p>
              </div>
            </details>

            <button
              type="button"
              onClick={onConfirm}
              disabled={busy || remaining <= 0}
              className="flex w-full items-center justify-center gap-2 rounded-xl bg-emerald-400 px-4 py-3 text-sm font-bold text-slate-950 shadow-lg shadow-emerald-950/40 transition hover:bg-emerald-300 disabled:cursor-not-allowed disabled:bg-slate-800 disabled:text-slate-500"
            >
              <CreditCard size={16} />
              {busy ? 'Processing payment…' : 'Confirm & pay'}
            </button>
            <button
              type="button"
              onClick={onRelease}
              disabled={busy}
              className="flex w-full items-center justify-center gap-2 rounded-xl border border-slate-700 bg-slate-900 px-4 py-2.5 text-xs font-semibold text-slate-300 transition hover:border-slate-500 hover:text-white disabled:opacity-50"
            >
              <UnlockKeyhole size={14} /> Release hold
            </button>
          </div>
        )}
      </section>

      <TicketCard ticket={ticket} onReplayConfirm={onReplayTicket} busy={busy} />
    </aside>
  )
}

function OutcomeCard({ outcome }) {
  const isRefund = outcome.type === 'refund'
  return (
    <section
      role="alert"
      className={`rounded-2xl border p-4 ${isRefund ? 'border-rose-500/30 bg-gradient-to-br from-rose-950/70 to-amber-950/40' : 'border-amber-500/25 bg-amber-500/[0.06]'}`}
    >
      <div className="flex items-start gap-2.5">
        {isRefund ? (
          <AlertTriangle size={17} className="mt-0.5 shrink-0 text-rose-300" />
        ) : (
          <CheckCircle2 size={17} className="mt-0.5 shrink-0 text-amber-300" />
        )}
        <div>
          <h3 className={`text-xs font-bold ${isRefund ? 'text-rose-100' : 'text-amber-100'}`}>
            {isRefund ? 'Late payment · refund required' : outcome.title || 'Booking update'}
          </h3>
          <p className="mt-1 text-[11px] leading-5 text-slate-300">{outcome.message}</p>
          {isRefund && (
            <p className="mt-2 text-[10px] font-semibold leading-4 text-rose-200">
              The hold expired before payment completed. The backend prevented a double booking and triggered the refund.
            </p>
          )}
          {outcome.paymentReference && (
            <p className="mt-2 font-mono text-[10px] text-slate-400">
              Payment reference: {outcome.paymentReference}
            </p>
          )}
        </div>
      </div>
    </section>
  )
}
