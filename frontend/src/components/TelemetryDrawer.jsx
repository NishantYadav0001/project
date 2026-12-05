import { Activity, ChevronDown, Database, RotateCcw } from 'lucide-react'

export default function TelemetryDrawer({
  rows,
  eventId,
  showId,
  selectedCount,
  canUseLegacy,
  legacyHold,
  inventorySummary,
  inventoryLoading,
  busy,
  onLoadInventory,
  onLegacyLock,
  onLegacyConfirm,
  onClear,
}) {
  return (
    <details className="group mt-6 overflow-hidden rounded-2xl border border-slate-800 bg-slate-900/55">
      <summary className="flex cursor-pointer list-none items-center gap-3 px-4 py-4 sm:px-5">
        <span className="flex h-8 w-8 items-center justify-center rounded-lg border border-indigo-400/20 bg-indigo-400/10 text-indigo-300">
          <Activity size={15} />
        </span>
        <span className="min-w-0 flex-1">
          <span className="block text-xs font-bold text-white">Developer testbench & telemetry</span>
          <span className="mt-0.5 block text-[10px] text-slate-500">
            Request latency, idempotency keys, SSE updates, and legacy API actions
          </span>
        </span>
        <span className="rounded-full border border-slate-700 bg-slate-950 px-2 py-1 font-mono text-[9px] text-slate-400">
          {rows.length} events
        </span>
        <ChevronDown size={16} className="text-slate-500 transition group-open:rotate-180" />
      </summary>

      <div className="grid gap-5 border-t border-slate-800 p-4 sm:p-5 xl:grid-cols-[minmax(0,1fr)_minmax(18rem,0.65fr)]">
        <section>
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 className="text-xs font-bold text-slate-200">Live request log</h3>
              <p className="mt-1 text-[10px] text-slate-500">Newest first · up to 60 entries</p>
            </div>
            <button
              type="button"
              onClick={onClear}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 px-2.5 py-1.5 text-[10px] text-slate-400 hover:text-white"
            >
              <RotateCcw size={11} /> Clear
            </button>
          </div>
          <div className="max-h-72 overflow-auto rounded-xl border border-slate-800">
            <table className="w-full min-w-[640px] text-left text-[10px]">
              <thead className="sticky top-0 bg-slate-950 text-[9px] uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-3 py-2 font-semibold">Time</th>
                  <th className="px-3 py-2 font-semibold">Action</th>
                  <th className="px-3 py-2 font-semibold">Strategy</th>
                  <th className="px-3 py-2 font-semibold">Status</th>
                  <th className="px-3 py-2 font-semibold">Latency</th>
                  <th className="px-3 py-2 font-semibold">Idempotency key</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {rows.length ? rows.map((row) => (
                  <tr key={row.id} className="text-slate-300">
                    <td className="whitespace-nowrap px-3 py-2 font-mono text-slate-500">
                      {new Date(row.timestamp).toLocaleTimeString()}
                    </td>
                    <td className="whitespace-nowrap px-3 py-2 font-bold text-slate-200">{row.action}</td>
                    <td className="whitespace-nowrap px-3 py-2 font-mono text-indigo-200">{row.strategy}</td>
                    <td className="whitespace-nowrap px-3 py-2 font-mono">{row.status}</td>
                    <td className="whitespace-nowrap px-3 py-2 font-mono">
                      {row.latencyMs == null ? '—' : `${row.latencyMs} ms`}
                    </td>
                    <td className="whitespace-nowrap px-3 py-2 font-mono text-slate-500">
                      {row.idempotencyKey ? `${row.idempotencyKey.slice(0, 8)}…` : '—'}
                    </td>
                  </tr>
                )) : (
                  <tr><td colSpan="6" className="px-3 py-7 text-center text-slate-600">Requests and stream updates will appear here.</td></tr>
                )}
              </tbody>
            </table>
          </div>
        </section>

        <section className="space-y-3">
          <div>
            <h3 className="text-xs font-bold text-slate-200">Compatibility endpoints</h3>
            <p className="mt-1 text-[10px] leading-4 text-slate-500">
              Event inventory reads the first show. Legacy lock also requires that show and uses the selected seat IDs.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={onLoadInventory}
              disabled={inventoryLoading}
              className="inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-[10px] font-semibold text-slate-300 hover:border-slate-500 disabled:opacity-50"
            >
              <Database size={12} />
              {inventoryLoading ? 'Loading…' : `GET event ${eventId} inventory`}
            </button>
            <button
              type="button"
              onClick={onLegacyLock}
              disabled={busy || !canUseLegacy || Boolean(legacyHold)}
              className="rounded-lg border border-indigo-400/20 bg-indigo-400/5 px-3 py-2 text-[10px] font-semibold text-indigo-200 hover:bg-indigo-400/10 disabled:cursor-not-allowed disabled:opacity-40"
              title={!canUseLegacy ? 'Select available seats on the event’s first show.' : ''}
            >
              POST legacy lock ({selectedCount})
            </button>
            <button
              type="button"
              onClick={onLegacyConfirm}
              disabled={busy || !legacyHold}
              className="rounded-lg border border-emerald-400/20 bg-emerald-400/5 px-3 py-2 text-[10px] font-semibold text-emerald-200 hover:bg-emerald-400/10 disabled:cursor-not-allowed disabled:opacity-40"
            >
              POST legacy confirm
            </button>
          </div>
          {inventorySummary && (
            <p role="status" className="rounded-lg border border-slate-800 bg-slate-950/70 px-3 py-2 text-[10px] text-slate-300">
              {inventorySummary}
            </p>
          )}
          {legacyHold && (
            <div className="rounded-lg border border-amber-400/20 bg-amber-400/5 p-3 text-[10px] text-amber-100">
              Legacy booking #{legacyHold.bookingId} · {legacyHold.seatNumbers.join(', ')} · expires {new Date(legacyHold.lockExpiresAt).toLocaleTimeString()}
            </div>
          )}
          <p className="text-[9px] leading-4 text-slate-600">
            The legacy confirm route requires an Idempotency-Key. Use the same key and body to verify a replay.
            Current context: event #{eventId}, show #{showId}.
          </p>
        </section>
      </div>
    </details>
  )
}
