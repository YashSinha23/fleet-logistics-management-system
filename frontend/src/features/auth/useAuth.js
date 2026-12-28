import { useState } from 'react'
import { dashboardRole } from './dashboardRole.js'
import { authenticate } from './authApi.js'

export function useAuth() {
  const [session, setSession] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [signup, setSignup] = useState(false)

  async function submit(credentials) {
    setError('')
    setBusy(true)
    try {
      const token = await authenticate(credentials, signup)
      setSession({ token, role: dashboardRole(token) })
      setSignup(false)
      setError('')
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  function toggleSignup() {
    setSignup((current) => !current)
    setError('')
  }

  return {
    session,
    logout: () => setSession(null),
    form: { signup, busy, error, submit, toggleSignup },
  }
}
