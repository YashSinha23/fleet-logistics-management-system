import React, { useState } from 'react'
import FleetMap from '../../components/map/FleetMap/FleetMap'
import Sidebar, { SidebarLink } from '../../components/layout/Sidebar/Sidebar'
import styles from './Login.module.css'

export default function Login({ signup, busy, error, submit, toggleSignup }) {
  const [visible, setVisible] = useState(false)
  function handleSubmit(event) {
    event.preventDefault()
    if (busy) return
    const form = event.currentTarget
    const data = Object.fromEntries(new FormData(form))
    if (signup) {
      data.fullName = data.fullName.trim()
      const { fullName, password } = form.elements
      if (!data.fullName) fullName.setCustomValidity('Enter your full name.')
      if (new TextEncoder().encode(data.password).length > 72)
        password.setCustomValidity('Use a shorter password (maximum 72 UTF-8 bytes).')
      if (!form.reportValidity()) return
    }
    submit(data)
  }
  return (
    <>
      <Sidebar>
        <form className={styles.form} onSubmit={handleSubmit}>
          <small>MANHATTAN · NEW YORK</small>
          <h1>{signup ? 'Create your account' : 'Track a delivery'}</h1>
          <p>{signup ? 'Sign up to track your deliveries in Manhattan.' : 'Follow your simulated parcel from pickup to your door.'}</p>
          {signup && (
            <label>
              Full name
              <input name="fullName" autoComplete="name" maxLength={150} required
                onInput={(event) => event.target.setCustomValidity('')} />
            </label>
          )}
          <label>
            Email
            <input type="email" name="email" autoComplete="email" required />
          </label>
          <label htmlFor="auth-password">Password</label>
          <div className={styles.password}>
            <input
              id="auth-password"
              type={visible ? 'text' : 'password'}
              minLength={signup ? 12 : undefined}
              aria-describedby={signup ? 'password-help' : undefined}
              onInput={(event) => event.target.setCustomValidity('')}
              key={String(signup)}
              name="password"
              autoComplete={signup ? 'new-password' : 'current-password'}
              required
            />
            <button type="button" aria-label={visible ? 'Hide password' : 'Show password'}
              onClick={() => setVisible(!visible)}>{visible ? 'Hide' : 'Show'}</button>
          </div>
          {signup && <p className={styles.hint} id="password-help">Use at least 12 characters.</p>}
          {error && <p role="alert">{error}</p>}
          <button type="submit" disabled={busy}>
            {signup ? (busy ? 'Creating account…' : 'Create account') : (busy ? 'Signing in…' : 'Sign in')}
          </button>
          <SidebarLink disabled={busy} onClick={() => {
            setVisible(false)
            toggleSignup()
          }}>
            {signup ? 'Already registered? Sign in' : 'Create a customer account'}
          </SidebarLink>
        </form>
      </Sidebar>
      <FleetMap />
    </>
  )
}
