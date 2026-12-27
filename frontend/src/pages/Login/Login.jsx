import React, { useState } from 'react'
import api from '../../services/apiClient'
import FleetMap from '../../components/map/FleetMap/FleetMap'
import Sidebar, { SidebarLink } from '../../components/layout/Sidebar/Sidebar'
import styles from './Login.module.css'

export default function Login({ onLogin }) {
  const [signup, setSignup] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function submit(event) {
    event.preventDefault()
    const credentials = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    try {
      if (signup) await api('auth/register', null, credentials)
      onLogin((await api('auth/login', null, credentials)).accessToken)
    } catch (err) {
      setError(err.message)
      setBusy(false)
    }
  }
  return (
    <>
      <Sidebar>
        <form className={styles.form} onSubmit={submit}>
          <small>MANHATTAN · NEW YORK</small>
          <h1>Track a delivery</h1>
          <p>Follow your simulated parcel from pickup to your door.</p>
          <label>
            Email
            <input type="email" name="email" autoComplete="email" required />
          </label>
          <label>
            Password
            <input
              type="password"
              name="password"
              autoComplete={signup ? 'new-password' : 'current-password'}
              required
            />
          </label>
          <button disabled={busy}>{signup ? 'Create account' : 'Sign in'}</button>
          <SidebarLink
            disabled={busy}
            onClick={() => {
              setSignup(!signup)
              setError('')
            }}
          >
            {signup ? 'Already registered? Sign in' : 'Create a customer account'}
          </SidebarLink>
          {error && <p role="alert">{error}</p>}
        </form>
      </Sidebar>
      <FleetMap />
    </>
  )
}
