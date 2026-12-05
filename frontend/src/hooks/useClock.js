import { useSyncExternalStore } from 'react'

let clockValue = Date.now()
let timer
const subscribers = new Set()

function tick() {
  clockValue = Date.now()
  subscribers.forEach((subscriber) => subscriber())
}

function subscribe(subscriber) {
  subscribers.add(subscriber)
  if (!timer) timer = window.setInterval(tick, 1000)
  return () => {
    subscribers.delete(subscriber)
    if (subscribers.size === 0) {
      window.clearInterval(timer)
      timer = undefined
    }
  }
}

function getSnapshot() {
  return clockValue
}

export function useClock() {
  return useSyncExternalStore(subscribe, getSnapshot, getSnapshot)
}
