import React from 'react'
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from 'react-router'
import { useAuth } from '../features/auth/useAuth'
import Header from '../components/layout/Header/Header'
import Login from '../pages/Login/Login'
import AdminFleetDashboard from '../pages/AdminFleetDashboard/AdminFleetDashboard'
import CustomerDashboard from '../pages/CustomerDashboard/CustomerDashboard'
import styles from './App.module.css'

function AppRoutes() {
  const { session, logout, form } = useAuth()
  const navigate = useNavigate()
  const signup = form.signup

  if (!session) {
    const login = (
      <Login {...form} toggleSignup={() => navigate(signup ? '/login' : '/register')} />
    )
    return (
      <Routes>
        <Route path="/login" element={login} />
        <Route path="/register" element={login} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    )
  }

  if (session.role === 'ADMIN') {
    return (
      <Routes>
        <Route path="/admin/fleet" element={<AdminFleetDashboard token={session.token} logout={logout} />} />
        <Route path="*" element={<Navigate to="/admin/fleet" replace />} />
      </Routes>
    )
  }

  // Keep the combined tracker until the navigation and Account pages land.
  const dashboard = <CustomerDashboard token={session.token} logout={logout} />
  return (
    <Routes>
      <Route path="/home" element={<Navigate to="/book" replace />} />
      <Route path="/book" element={dashboard} />
      <Route path="/orders" element={dashboard} />
      <Route path="/orders/:orderId" element={dashboard} />
      <Route path="/account" element={<Navigate to="/book" replace />} />
      <Route path="*" element={<Navigate to="/home" replace />} />
    </Routes>
  )
}

export default function App() {
  return (
    <BrowserRouter>
      <main>
        <Header />
        <article className={styles.content}>
          <AppRoutes />
        </article>
      </main>
    </BrowserRouter>
  )
}
