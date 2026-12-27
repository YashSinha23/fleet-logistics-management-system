import React, { useState } from 'react'
import Header from '../components/layout/Header/Header'
import Login from '../pages/Login/Login'
import CustomerDashboard from '../pages/CustomerDashboard/CustomerDashboard'
import styles from './App.module.css'

export default function App() {
  const [token, setToken] = useState(null)
  return (
    <main>
      <Header />
      <article className={styles.content}>
        {token ? (
          <CustomerDashboard token={token} logout={() => setToken(null)} />
        ) : (
          <Login onLogin={setToken} />
        )}
      </article>
    </main>
  )
}
