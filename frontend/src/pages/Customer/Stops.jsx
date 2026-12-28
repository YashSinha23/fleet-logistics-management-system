import React from 'react'
import styles from '../CustomerDashboard/CustomerDashboard.module.css'

export const labels = {
  PENDING: 'Finding a driver',
  ASSIGNED: 'Heading to pickup',
  IN_TRANSIT: 'Out for delivery',
  DELIVERED: 'Delivered',
  CANCELLED: 'Cancelled',
}

export function Stops({ order }) {
  return (
    <div className={styles.stops}>
      {['pickup', 'delivery'].map((key, i) => (
        <div className={styles.stop} key={key}>
          <b className={styles[key]}>{i ? 'B' : 'A'}</b>
          <div>
            <small>{key.toUpperCase()}</small>
            <div>{order[key].address}</div>
          </div>
        </div>
      ))}
    </div>
  )
}
