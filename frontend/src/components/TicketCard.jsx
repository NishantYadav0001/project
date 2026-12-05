import { CheckCircle2, Copy, QrCode } from 'lucide-react'
import { useState } from 'react'

function makeModules(seed) {
  const value = String(seed)
  const modules = []
  for (let y = 0; y < 21; y += 1) {
    for (let x = 0; x < 21; x += 1) {
      const inFinder =
        (x < 7 && y < 7) ||
        (x > 13 && y < 7) ||
        (x < 7 && y > 13)
      if (inFinder) continue
      const code = value.charCodeAt((x * 7 + y * 11) % value.length) || 0
      if ((code + x * 3 + y * 5) % 4 < 2) modules.push([x, y])
    }
  }
  return modules
}

function Finder({ x, y }) {
  return (
    <g>
      <rect x={x} y={y} width="7" height="7" rx="0.5" className="qr-finder" />
      <rect x={x + 1.5} y={y + 1.5} width="4" height="4" className="qr-finder-inner" />
      <rect x={x + 2.5} y={y + 2.5} width="2" height="2" className="qr-finder" />
    </g>
  )
}

export default function TicketCard({ ticket, onReplayConfirm, busy }) {
  const [copyState, setCopyState] = useState('idle')
  if (!ticket) return null
  const modules = makeModules(ticket.bookingId)
  const ticketCode = `SEAT-${ticket.bookingId}-${ticket.seatNumbers.join('-')}`

  async function copyTicketCode() {
    try {
      await navigator.clipboard.writeText(ticketCode)
      setCopyState('copied')
      window.setTimeout(() => setCopyState('idle'), 1600)
    } catch {
      setCopyState('failed')
    }
  }

  return (
    <section className="overflow-hidden rounded-2xl border border-emerald-500/25 bg-gradient-to-br from-emerald-950/30 to-slate-950/70" aria-label="E-ticket">
      <div className="flex items-center gap-2 border-b border-emerald-500/15 px-4 py-3">
        <CheckCircle2 size={16} className="text-emerald-300" />
        <h3 className="text-xs font-bold uppercase tracking-[0.16em] text-emerald-200">
          E-ticket confirmed
        </h3>
        <span className="ml-auto rounded-full border border-emerald-400/20 bg-emerald-400/10 px-2 py-0.5 text-[9px] font-bold text-emerald-200">
          {ticket.status}
        </span>
      </div>
      <div className="flex flex-col gap-4 p-4 sm:flex-row sm:items-center">
        <div className="mx-auto shrink-0 rounded-xl bg-slate-100 p-2 sm:mx-0">
          <svg
            viewBox="0 0 21 21"
            role="img"
            aria-label="Decorative QR code placeholder"
            className="h-24 w-24"
          >
            <rect width="21" height="21" fill="white" />
            {modules.map(([x, y]) => (
              <rect key={`${x}-${y}`} x={x} y={y} width="1" height="1" className="qr-module" />
            ))}
            <Finder x={0} y={0} />
            <Finder x={14} y={0} />
            <Finder x={0} y={14} />
          </svg>
          <p className="mt-1 flex items-center justify-center gap-1 text-[8px] font-bold uppercase tracking-widest text-slate-500">
            <QrCode size={10} /> Demo QR
          </p>
        </div>
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-bold text-white">{ticket.eventName}</p>
          <p className="mt-0.5 text-[11px] text-slate-400">
            {ticket.venue} · {ticket.showName}
          </p>
          <p className="mt-3 text-[10px] font-semibold uppercase tracking-wider text-slate-500">Seats</p>
          <p className="font-mono text-sm font-bold text-emerald-100">{ticket.seatNumbers.join(', ')}</p>
          <div className="mt-2 grid grid-cols-2 gap-x-3 gap-y-1 text-[10px]">
            <span className="text-slate-500">Booking</span>
            <span className="font-mono text-slate-300">#{ticket.bookingId}</span>
            <span className="text-slate-500">Payment ref</span>
            <span className="truncate font-mono text-slate-300">{ticket.paymentReference || 'Legacy checkout'}</span>
            <span className="text-slate-500">Confirmed</span>
            <span className="text-slate-300">{new Date(ticket.confirmedAt).toLocaleString()}</span>
          </div>
          <div className="mt-3 flex flex-wrap gap-2">
            <button
              type="button"
              onClick={copyTicketCode}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 px-2.5 py-1.5 text-[10px] font-semibold text-slate-300 hover:bg-slate-800"
            >
              <Copy size={11} />
              {copyState === 'copied' ? 'Copied' : copyState === 'failed' ? 'Copy unavailable' : 'Copy ticket code'}
            </button>
            <button
              type="button"
              onClick={onReplayConfirm}
              disabled={busy}
              className="rounded-lg border border-indigo-400/20 bg-indigo-400/5 px-2.5 py-1.5 text-[10px] font-semibold text-indigo-200 hover:bg-indigo-400/10 disabled:opacity-50"
            >
              Replay same confirmation
            </button>
          </div>
        </div>
      </div>
    </section>
  )
}
