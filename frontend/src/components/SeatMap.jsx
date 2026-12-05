import { Armchair, Check, LockKeyhole } from 'lucide-react'

function groupSeats(seats) {
  const rows = new Map()
  for (const seat of seats) {
    const match = /^([a-z]+)(\d+)$/i.exec(seat.seatNumber)
    const rowName = match ? match[1].toUpperCase() : 'Other'
    const seatNumber = match ? Number(match[2]) : Number.MAX_SAFE_INTEGER
    const row = rows.get(rowName) ?? []
    row.push({ ...seat, sortNumber: seatNumber })
    rows.set(rowName, row)
  }
  return [...rows.entries()]
    .sort(([left], [right]) => left.localeCompare(right, undefined, { numeric: true }))
    .map(([name, rowSeats]) => ({
      name,
      seats: rowSeats.sort(
        (left, right) =>
          left.sortNumber - right.sortNumber ||
          left.seatNumber.localeCompare(right.seatNumber, undefined, { numeric: true }),
      ),
    }))
}

function seatAppearance(seat, selected, owned) {
  if (seat.status === 'BOOKED') {
    return 'border-rose-900/70 bg-rose-950/70 text-rose-300 hover:bg-rose-950'
  }
  if (seat.status === 'LOCKED' && owned) {
    return 'seat-pulse border-amber-400/70 bg-amber-400/15 text-amber-100'
  }
  if (seat.status === 'LOCKED') {
    return 'border-orange-900/70 bg-orange-950/50 text-orange-300 hover:bg-orange-950/80'
  }
  if (selected) {
    return 'border-indigo-300 bg-indigo-500 text-white shadow-lg shadow-indigo-950/40'
  }
  return 'border-emerald-800/80 bg-emerald-950/25 text-emerald-200 hover:border-emerald-400 hover:bg-emerald-900/50'
}

export default function SeatMap({
  seats,
  selectedSeatIds,
  heldSeatIds,
  loading,
  seatHint,
  onSeatClick,
}) {
  const rows = groupSeats(seats)

  return (
    <section className="rounded-3xl border border-slate-800/90 bg-slate-900/65 p-4 shadow-2xl shadow-black/20 sm:p-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <Armchair size={17} className="text-slate-400" />
            <h2 className="text-sm font-bold text-white">Choose your seats</h2>
          </div>
          <p className="mt-1 text-xs text-slate-500">
            Live inventory · select multiple available seats before reserving
          </p>
        </div>
        <div className="flex flex-wrap gap-x-3 gap-y-2 text-[10px] text-slate-400">
          <Legend color="bg-emerald-400" label="Available" />
          <Legend color="bg-indigo-400" label="Selected" />
          <Legend color="bg-amber-400" label="Your hold" />
          <Legend color="bg-orange-400" label="Held" />
          <Legend color="bg-rose-500" label="Booked" />
        </div>
      </div>

      <div className="mb-8 mt-8 px-3">
        <div className="mx-auto h-5 max-w-2xl rounded-[50%] border-t-2 border-indigo-300/50 bg-gradient-to-b from-indigo-400/10 to-transparent" />
        <p className="-mt-1 text-center text-[9px] font-bold uppercase tracking-[0.42em] text-indigo-200/70">
          Stage · Screen
        </p>
      </div>

      {seatHint && (
        <div role="status" className="mb-4 rounded-xl border border-amber-500/20 bg-amber-500/5 px-3 py-2 text-xs text-amber-200">
          {seatHint}
        </div>
      )}

      {loading && seats.length === 0 ? (
        <div className="grid min-h-44 place-items-center text-sm text-slate-500">
          Loading seat inventory…
        </div>
      ) : seats.length === 0 ? (
        <div className="grid min-h-44 place-items-center rounded-2xl border border-dashed border-slate-800 text-sm text-slate-500">
          No seats are available for this show.
        </div>
      ) : (
        <div className="space-y-4" aria-label="Seat map">
          {rows.map((row) => (
            <div key={row.name} className="grid grid-cols-[2rem_minmax(0,1fr)] items-center gap-2 sm:grid-cols-[3rem_minmax(0,1fr)] sm:gap-4">
              <span className="font-mono text-xs font-bold text-slate-500">{row.name}</span>
              <div className="flex flex-wrap justify-center gap-1.5 sm:gap-2">
                {row.seats.map((seat) => {
                  const selected = selectedSeatIds.has(seat.id)
                  const owned = heldSeatIds.includes(seat.id)
                  const unavailable = seat.status !== 'AVAILABLE'
                  const title =
                    seat.status === 'BOOKED'
                      ? `${seat.seatNumber} · Booked`
                      : owned
                        ? `${seat.seatNumber} · Held by you`
                        : seat.status === 'LOCKED'
                          ? `${seat.seatNumber} · Held by another booking; holder and expiry aren't exposed by this API`
                          : `${seat.seatNumber} · Available`

                  return (
                    <button
                      key={seat.id}
                      type="button"
                      aria-label={`Seat ${seat.seatNumber}, ${seat.status.toLowerCase()}${selected ? ', selected' : ''}`}
                      aria-pressed={selected || owned}
                      aria-disabled={unavailable}
                      title={title}
                      onClick={() => onSeatClick(seat)}
                      className={`relative flex h-10 w-10 items-center justify-center rounded-xl border text-[10px] font-bold transition duration-150 sm:h-11 sm:w-11 sm:text-[11px] ${seatAppearance(seat, selected, owned)} ${unavailable ? 'cursor-not-allowed' : 'cursor-pointer'}`}
                    >
                      {seat.status === 'BOOKED' ? (
                        <Check size={14} />
                      ) : seat.status === 'LOCKED' ? (
                        <LockKeyhole size={13} />
                      ) : (
                        seat.seatNumber
                      )}
                    </button>
                  )
                })}
              </div>
            </div>
          ))}
        </div>
      )}

      <p className="mt-6 border-t border-slate-800/80 pt-4 text-[10px] leading-5 text-slate-500">
        Seat status is authoritative from the backend. The seat endpoint does not include lock owner or expiry; your current reservation identifies your own held seats.
      </p>
    </section>
  )
}

function Legend({ color, label }) {
  return (
    <span className="inline-flex items-center gap-1.5">
      <span className={`h-2 w-2 rounded-full ${color}`} />
      {label}
    </span>
  )
}
