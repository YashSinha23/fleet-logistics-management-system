import { useEffect, useState } from 'react'
import api from '../../services/apiClient'
import { bookingRequest } from './bookingDraft'
import { validQuote } from './quote'

export async function requestQuote(token, draft, signal) {
  const request = bookingRequest(draft.locations, draft.details)
  const quote = await api('orders/quote', token, request, signal)
  if (!validQuote(quote, request)) throw new Error('Invalid quote response')
  return { quote, request }
}

export function useQuote(token, draft, enabled) {
  const [result, setResult] = useState(null)
  const [attempt, setAttempt] = useState(0)
  const current = result?.draft === draft && result.attempt === attempt && result.token === token

  useEffect(() => {
    if (!enabled || current) return
    const controller = new AbortController()
    const { signal } = controller
    requestQuote(token, draft, signal).then(data => {
      if (!signal.aborted) setResult({ token, draft, attempt, ...data })
    }).catch(error => {
      if (!signal.aborted) setResult({ token, draft, attempt, error })
    })
    return () => controller.abort()
  }, [token, draft, enabled, attempt, current])

  // A pin move can recover a review whose original route preview failed.
  const acceptQuote = (next, data) => setResult({ token, draft: next, attempt, ...data })
  if (!enabled) return { acceptQuote }
  if (!current) return { pending: true, acceptQuote }
  return { ...result, acceptQuote, retry: () => setAttempt(n => n + 1) }
}
