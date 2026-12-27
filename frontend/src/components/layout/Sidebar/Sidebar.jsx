import React from 'react'
import styles from './Sidebar.module.css'

export default function Sidebar({ children }) {
  return <aside className={styles.sidebar}>{children}</aside>
}

export function SidebarLink(props) {
  return <button type="button" className={styles.link} {...props} />
}
