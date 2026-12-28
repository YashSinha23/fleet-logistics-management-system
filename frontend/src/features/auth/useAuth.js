import { useEffect, useState } from 'react'
import { useMatch, useNavigate } from 'react-router'
import { onUnauthorized } from '../../services/apiClient.js'
import { dashboardSession } from './dashboardRole.js'
import { authenticate } from './authApi.js'

export function useAuth() {
  const [session, setSession] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const signup = Boolean(useMatch('/register'))
  const navigate = useNavigate()

  useEffect(() => {
    setError('')
  }, [signup])

  useEffect(() => {
    if (!session) return
    function expire() {
      setSession(null)
      setError('Session expired. Sign in again.')
      navigate('/login', { replace: true })
    }
    const unsubscribe = onUnauthorized(token => {
      if (session.token === token) expire()
    })
    const timer = Number.isFinite(session.exp)
      ? setTimeout(expire, Math.max(0, session.exp * 1000 - Date.now()))
      : undefined
    return () => {
      clearTimeout(timer)
      unsubscribe()
    }
  }, [session, navigate])

  async function submit(credentials) {
    setError('')
    setBusy(true)
    try {
      const token = await authenticate(credentials, signup)
      setSession(dashboardSession(token))
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  function logout() {
    setSession(null)
    setError('')
    navigate('/login', { replace: true })
  }

  return { session, logout, form: { signup, busy, error, submit } }
}
