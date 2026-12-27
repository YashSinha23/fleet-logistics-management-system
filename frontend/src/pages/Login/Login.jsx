import React from 'react'
import FleetMap from '../../components/map/FleetMap/FleetMap'
import Sidebar, { SidebarLink } from '../../components/layout/Sidebar/Sidebar'
import styles from './Login.module.css'

export default function Login({ signup, busy, error, submit, toggleSignup }) {
  function handleSubmit(event) {
    event.preventDefault()
    submit(Object.fromEntries(new FormData(event.currentTarget)))
  }
  return (
    <>
      <Sidebar>
        <form className={styles.form} onSubmit={handleSubmit}>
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
          <SidebarLink disabled={busy} onClick={toggleSignup}>
            {signup ? 'Already registered? Sign in' : 'Create a customer account'}
          </SidebarLink>
          {error && <p role="alert">{error}</p>}
        </form>
      </Sidebar>
      <FleetMap />
    </>
  )
}
