import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { createOrder } from '../orders/orderApi'

// The draft and its in-flight POST survive navigation between customer pages.
export function useSubmission(token, draft, setDraft, pathname) {
  const navigate = useNavigate()
  const inFlight = useRef(false)
  const [result, setResult] = useState(null)

  useEffect(() => {
    if (!result?.id) return
    if (result.draft === draft) {
      setDraft({})
      if (pathname === '/book') navigate('/orders/' + encodeURIComponent(result.id))
    }
    setResult(null)
  }, [result, draft, pathname, navigate, setDraft])

  async function submit(request) {
    if (inFlight.current || result?.id) return
    inFlight.current = true
    setResult({ draft, pending: true })
    try {
      const item = await createOrder(token, request)
      if (typeof item?.id !== 'string' || !item.id.trim()) throw new Error('Missing order ID')
      setResult({ draft, id: item.id })
    } catch (error) {
      setResult({ draft, error })
    } finally {
      inFlight.current = false
    }
  }

  return {
    submit,
    busy: !!(result?.pending || result?.id),
    error: result?.draft === draft ? result.error : null,
  }
}
