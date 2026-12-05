import {
  Activity,
  CalendarDays,
  RefreshCw,
  RotateCcw,
  Ticket,
  Wifi,
} from 'lucide-react'

const strategies = ['OPTIMISTIC', 'PESSIMISTIC', 'REDIS']

const statusDetails = {
  live: { label: 'Live', color: 'bg-emerald-400', text: 'text-emerald-300' },
  connecting: { label: 'Connecting', color: 'bg-sky-400', text: 'text-sky-300' },
  reconnecting: { label: 'Reconnecting', color: 'bg-amber-400', text: 'text-amber-300' },
  disconnected: { label: 'Disconnected', color: 'bg-rose-400', text: 'text-rose-300' },
}

export default function TopBar({
  events,
  eventId,
  showId,
  strategy,
  userId,
  streamStatus,
  stats,
  busy,
  disableSelection,
  canReset,
  onEventChange,
  onShowChange,
  onStrategyChange,
  onUserIdChange,
  onRefresh,
  onReset,
  onReconnect,
}) {
  const event = events.find((item) => String(item.id) === String(eventId))
  const shows = event?.shows ?? []
  const connection = statusDetails[streamStatus] ?? statusDetails.disconnected

  return (
    <header className="border-b border-slate-800/80 bg-slate-950/75 backdrop-blur-xl">
      <div className="mx-auto flex max-w-[1500px] flex-col gap-5 px-4 py-4 sm:px-6 lg:px-8">
        <div className="flex flex-col justify-between gap-4 xl:flex-row xl:items-center">
          <div className="flex items-center gap-3">
            <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl border border-indigo-400/25 bg-indigo-400/10 text-indigo-300">
              <Ticket size={21} strokeWidth={1.8} />
            </div>
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2.5">
                <h1 className="text-lg font-bold tracking-tight text-white sm:text-xl">
                  Seatline
                </h1>
                <button
                  type="button"
                  onClick={onReconnect}
                  className={`inline-flex items-center gap-1.5 rounded-full border border-slate-700 bg-slate-900 px-2.5 py-1 text-[11px] font-semibold ${connection.text}`}
                  title="Reconnect to the live event stream"
                >
                  <span
                    className={`h-1.5 w-1.5 rounded-full ${connection.color} ${streamStatus === 'live' ? 'animate-pulse' : ''}`}
                  />
                  <Wifi size={12} />
                  {connection.label}
                </button>
              </div>
              <p className="mt-0.5 truncate text-xs text-slate-400">
                Live ticket booking <span className="px-1 text-slate-700">/</span>
                <span className="text-slate-300">{event?.name ?? 'Loading events'}</span>
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <label className="flex min-w-48 flex-1 items-center gap-2 rounded-xl border border-slate-800 bg-slate-900/80 px-3 py-2 sm:flex-none">
              <CalendarDays size={15} className="shrink-0 text-slate-500" />
              <span className="sr-only">Event</span>
              <select
                aria-label="Select event"
                value={eventId}
                onChange={(eventChange) => onEventChange(eventChange.target.value)}
                className="w-full cursor-pointer bg-transparent text-xs font-medium text-slate-200 outline-none"
                disabled={!events.length || disableSelection}
              >
                {events.map((item) => (
                  <option key={item.id} value={item.id} className="bg-slate-900">
                    {item.name}
                  </option>
                ))}
              </select>
            </label>

            <label className="min-w-44 flex-1 rounded-xl border border-slate-800 bg-slate-900/80 px-3 py-2 sm:flex-none">
              <span className="sr-only">Showtime</span>
              <select
                aria-label="Select showtime"
                value={showId}
                onChange={(showChange) => onShowChange(showChange.target.value)}
                className="w-full cursor-pointer bg-transparent text-xs font-medium text-slate-200 outline-none"
                disabled={!shows.length || disableSelection}
              >
                {shows.map((show) => (
                  <option key={show.id} value={show.id} className="bg-slate-900">
                    {new Date(show.startTime).toLocaleString([], {
                      dateStyle: 'medium',
                      timeStyle: 'short',
                    })}{' '}
                    · {show.screenName}
                  </option>
                ))}
              </select>
            </label>

            <label className="flex min-w-48 flex-1 items-center gap-2 rounded-xl border border-slate-800 bg-slate-900/80 px-3 py-2 sm:flex-none">
              <span className="shrink-0 text-[10px] font-bold uppercase tracking-wider text-slate-500">
                Buyer
              </span>
              <input
                aria-label="Simulated buyer ID"
                value={userId}
                maxLength={128}
                onChange={(eventChange) => onUserIdChange(eventChange.target.value)}
                className="min-w-0 flex-1 bg-transparent font-mono text-xs font-semibold text-slate-100 outline-none"
              />
            </label>
          </div>
        </div>

        <div className="flex flex-col justify-between gap-3 border-t border-slate-800/70 pt-3 sm:flex-row sm:items-center">
          <div className="flex flex-wrap items-center gap-2">
            <span className="mr-1 inline-flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-[0.14em] text-slate-500">
              <Activity size={13} />
              Lock strategy
            </span>
            <div className="inline-flex rounded-xl border border-slate-800 bg-slate-950 p-1">
              {strategies.map((item) => (
                <button
                  key={item}
                  type="button"
                  onClick={() => onStrategyChange(item)}
                  aria-pressed={strategy === item}
                  className={`rounded-lg px-2.5 py-1.5 font-mono text-[10px] font-bold transition sm:px-3 ${
                    strategy === item
                      ? 'bg-indigo-500/20 text-indigo-200 shadow-inner shadow-indigo-300/10'
                      : 'text-slate-500 hover:text-slate-200'
                  }`}
                >
                  {item}
                </button>
              ))}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <div className="flex items-center gap-3 rounded-xl border border-slate-800 bg-slate-900/70 px-3 py-2 text-[11px]">
              <span className="text-emerald-300">Available <b className="ml-1 font-mono">{stats.available}</b></span>
              <span className="text-amber-300">Locked <b className="ml-1 font-mono">{stats.locked}</b></span>
              <span className="text-rose-300">Booked <b className="ml-1 font-mono">{stats.booked}</b></span>
            </div>
            <button
              type="button"
              onClick={onRefresh}
              disabled={busy}
              className="inline-flex items-center gap-2 rounded-xl border border-slate-700 bg-slate-900 px-3 py-2 text-xs font-semibold text-slate-200 transition hover:border-slate-500 disabled:opacity-50"
            >
              <RefreshCw size={13} className={busy ? 'animate-spin' : ''} />
              Refresh
            </button>
            {canReset && (
              <button
                type="button"
                onClick={onReset}
                disabled={busy}
                className="inline-flex items-center gap-2 rounded-xl border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs font-semibold text-rose-200 transition hover:bg-rose-500/20 disabled:opacity-50"
              >
                <RotateCcw size={13} />
                Reset Event 1
              </button>
            )}
          </div>
        </div>
      </div>
    </header>
  )
}
