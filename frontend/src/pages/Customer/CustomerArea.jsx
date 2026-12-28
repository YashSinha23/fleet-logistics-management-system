import React, { useEffect, useState } from 'react'
import { Link, Navigate, NavLink, Route, Routes, useLocation } from 'react-router'
import api from '../../services/apiClient'
import CustomerDashboard from '../CustomerDashboard/CustomerDashboard'
import { BookDelivery, MyOrders } from './DeliveryPages'
import styles from './Customer.module.css'

const destinations = [
  ['/home', 'Home', 'M3 10 12 3l9 7v11h-6v-7H9v7H3Z'],
  ['/book', 'Book Delivery', 'M3 7l9-4 9 4v10l-9 4-9-4ZM3 7l9 4 9-4M12 11v10M7.5 5l9 4'],
  ['/orders', 'My Orders', 'M8 5H5v16h14V5h-3M9 3h6v4H9ZM9 12h6M9 16h4'],
  ['/account', 'Account', 'M16 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21a8 7 0 0 1 16 0'],
]

function initials(profile) {
  const words = profile?.fullName?.trim().split(/\s+/)
  if (!words?.[0]) return Array.from(profile?.email || '•')[0].toUpperCase()
  return (Array.from(words[0])[0] + (words.length > 1 ? Array.from(words.at(-1))[0] : '')).toUpperCase()
}

export default function CustomerArea({ token, logout }) {
  const [profile, setProfile] = useState(null)
  const [error, setError] = useState('')
  const { pathname, search } = useLocation()
  useEffect(() => {
    const controller = new AbortController()
    api('auth/me', token, null, controller.signal)
      .then(setProfile)
      .catch(err => { if (!controller.signal.aborted) setError(err.message) })
    return () => controller.abort()
  }, [token])
  useEffect(() => { window.scrollTo(0, 0) }, [pathname, search])

  return (
    <div className={styles.shell}>
      <header className={styles.header}>
        <Link className={styles.brand} to="/home"><i aria-hidden="true">↗</i> Fleet</Link>
        <nav aria-label="Customer" className={styles.nav}>
          {destinations.map(([to, label, path]) => (
            <NavLink key={to} to={to} aria-label={label}>
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d={path} /></svg>
              {label}
            </NavLink>
          ))}
        </nav>
        <Link className={styles.avatar} to="/account" aria-label="Open account">{initials(profile)}</Link>
      </header>
      <Routes>
        <Route path="/home" element={<Navigate to="/book" replace />} />
        <Route path="/book" element={<BookDelivery token={token} />} />
        <Route path="/orders" element={<MyOrders token={token} />} />
        <Route path="/orders/:orderId" element={<CustomerDashboard token={token} />} />
        <Route path="/account" element={
          <section className={styles.page}>
            <h1>Account</h1>
            <div className={styles.identity}>
              {profile && <div><strong>{profile.fullName || 'Customer'}</strong><br />{profile.email}</div>}
              {error && <span role="alert">{error}</span>}
              <button onClick={logout}>Sign out</button>
            </div>
          </section>
        } />
        <Route path="*" element={<Navigate to="/home" replace />} />
      </Routes>
    </div>
  )
}
