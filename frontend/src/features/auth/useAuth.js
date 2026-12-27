import { useState } from 'react'
import { authenticate } from './authApi.js'

export function useAuth() {
  const [token, setToken] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [signup, setSignup] = useState(false)

  async function submit(credentials) {
    setBusy(true)
    try {
      setToken(await authenticate(credentials, signup))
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
    token,
    logout: () => setToken(null),
    form: { signup, busy, error, submit, toggleSignup },
  }
}
