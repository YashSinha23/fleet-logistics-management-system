import React from 'react'
import { useAuth } from '../features/auth/useAuth'
import Header from '../components/layout/Header/Header'
import Login from '../pages/Login/Login'
import AdminFleetDashboard from '../pages/AdminFleetDashboard/AdminFleetDashboard'
import CustomerDashboard from '../pages/CustomerDashboard/CustomerDashboard'
import styles from './App.module.css'

export default function App() {
  const { session, logout, form } = useAuth()
  const Dashboard = session?.role === 'ADMIN' ? AdminFleetDashboard : CustomerDashboard
  return (
    <main>
      <Header />
      <article className={styles.content}>
        {session ? <Dashboard token={session.token} logout={logout} /> : <Login {...form} />}
      </article>
    </main>
  )
}
