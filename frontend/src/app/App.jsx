import React from 'react'
import { useAuth } from '../features/auth/useAuth'
import Header from '../components/layout/Header/Header'
import Login from '../pages/Login/Login'
import CustomerDashboard from '../pages/CustomerDashboard/CustomerDashboard'
import styles from './App.module.css'

export default function App() {
  const { token, logout, form } = useAuth()
  return (
    <main>
      <Header />
      <article className={styles.content}>
        {token ? <CustomerDashboard token={token} logout={logout} /> : <Login {...form} />}
      </article>
    </main>
  )
}
