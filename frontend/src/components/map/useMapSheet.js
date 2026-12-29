import { useEffect, useRef, useState } from 'react'

export default function useMapSheet() {
  const [view, setView] = useState('split')
  const start = useRef(null)
  const body = useRef(null)

  useEffect(() => {
    const mobile = matchMedia('(max-width: 750px)')
    const reset = () => setView('split')
    mobile.addEventListener('change', reset)
    return () => mobile.removeEventListener('change', reset)
  }, [])

  function onTouchStartCapture(event) {
    start.current = null
    if (event.touches.length !== 1 || !matchMedia('(max-width: 750px)').matches) return
    // A vertical drag that starts on a booking pin belongs to Leaflet.
    if (event.target.closest('[data-booking-pin], [data-sheet-footer]')) return
    // Content always belongs to the native scroller, even at its boundaries.
    if (body.current.contains(event.target)) return
    const { clientX, clientY } = event.touches[0]
    const card = event.target.closest('aside')
    start.current = {
      x: clientX, y: clientY, time: event.timeStamp, card,
    }
  }

  function onTouchEndCapture(event) {
    const from = start.current
    start.current = null
    if (!from) return
    const { clientX, clientY } = event.changedTouches[0]
    const dy = clientY - from.y
    if (Math.abs(dy) < Math.max(48, Math.abs(clientX - from.x) * 1.6)) return
    if (!from.card) {
      // Leave slow drags and diagonal gestures to Leaflet.
      if (event.timeStamp - from.time < 500) {
        if (dy > 0 && view === 'split') setView('map')
        if (dy < 0 && view === 'map') setView('split')
      }
    } else if (dy < 0 && view === 'split') {
      setView('stats')
    } else if (dy > 0) {
      setView(view === 'stats' ? 'split' : 'map')
    }
  }

  return { view, setView, body, gestures: {
    onTouchStartCapture, onTouchEndCapture, onTouchCancelCapture: () => { start.current = null },
  } }
}

