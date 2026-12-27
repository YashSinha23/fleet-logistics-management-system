import React, { useState } from 'react'
import { SidebarLink } from '../../../../components/layout/Sidebar/Sidebar'
import styles from './CancelOrder.module.css'

export default function CancelOrder({ onCancel, cancellation, disabled }) {
  const [confirming, setConfirming] = useState(false)
  if (cancellation?.state === 'sending') return <p role="status">Cancelling order…</p>

  return (
    <>
      {cancellation?.message && <p role="alert">{cancellation.message}</p>}
      {confirming ? (
        <div className={styles.actions} role="group" aria-label="Cancel this order?">
          <SidebarLink disabled={disabled} onClick={() => setConfirming(false)}>
            Keep searching
          </SidebarLink>
          <SidebarLink
            disabled={disabled}
            onClick={() => {
              setConfirming(false)
              onCancel()
            }}
          >
            Confirm cancellation
          </SidebarLink>
        </div>
      ) : (
        <SidebarLink disabled={disabled} onClick={() => setConfirming(true)}>
          Cancel order
        </SidebarLink>
      )}
    </>
  )
}
