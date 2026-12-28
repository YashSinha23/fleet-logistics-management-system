import React from 'react'
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from 'react-router'
import { useAuth } from '../features/auth/useAuth'
import Header from '../components/layout/Header/Header'
import Login from '../pages/Login/Login'
import AdminFleetDashboard from '../pages/AdminFleetDashboard/AdminFleetDashboard'
import CustomerArea from '../pages/Customer/CustomerArea'
import styles from './App.module.css'

function AppRoutes({ session, logout, form }) {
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

  return null
}

function Layout() {
  const auth = useAuth()
  if (auth.session?.role === 'CUSTOMER') {
    return <CustomerArea token={auth.session.token} logout={auth.logout} />
  }
  return (
    <>
      <Header />
      <article className={styles.content}>
        <AppRoutes {...auth} />
      </article>
    </>
  )
}

export default function App() {
  return (
    <BrowserRouter>
      <main><Layout /></main>
    </BrowserRouter>
  )
}
