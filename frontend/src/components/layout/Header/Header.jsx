import React from 'react'
import styles from './Header.module.css'

export default function Header() {
  return (
    <header className={styles.header}>
      <strong>
        <i>↗</i> Fleet
      </strong>
      <span>
        MANHATTAN <em>Simulation</em>
      </span>
    </header>
  )
}
