import { useCallback, useEffect, useState } from 'react'

const MAX_RETRIES = 5
const MAX_DELAY_MS = 15_000

export function useSeatStream(eventId, onUpdate, onError) {
  const [status, setStatus] = useState('disconnected')
  const [generation, setGeneration] = useState(0)
  const reconnect = useCallback(() => setGeneration((value) => value + 1), [])

  useEffect(() => {
    if (!eventId) return undefined

    let source
    let timer
    let disposed = false
    let retries = 0

    const scheduleReconnect = () => {
      if (disposed) return
      if (retries >= MAX_RETRIES) {
        setStatus('disconnected')
        return
      }
      const delay = Math.min(1_000 * 2 ** retries, MAX_DELAY_MS)
      retries += 1
      setStatus('reconnecting')
      timer = window.setTimeout(connect, delay)
    }

    const connect = () => {
      if (disposed) return
      setStatus(retries === 0 ? 'connecting' : 'reconnecting')
      source = new EventSource(`/api/events/${eventId}/stream`)
      const markLive = () => {
        retries = 0
        setStatus('live')
      }

      source.onopen = markLive
      source.addEventListener('connected', markLive)
      source.addEventListener('seat-update', (event) => {
        markLive()
        try {
          onUpdate(JSON.parse(event.data))
        } catch (error) {
          onError(error instanceof Error ? error.message : 'Invalid SSE update payload.')
        }
      })
      source.onerror = () => {
        source.close()
        scheduleReconnect()
      }
    }

    connect()
    return () => {
      disposed = true
      window.clearTimeout(timer)
      source?.close()
    }
  }, [eventId, generation, onError, onUpdate])

  return { status: eventId ? status : 'disconnected', reconnect }
}
