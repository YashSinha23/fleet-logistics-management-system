import React from 'react'
import { SidebarLink } from '../../../components/layout/Sidebar/Sidebar'
import { activityLabels, gpsLabels, hasFix } from '../vehicle'
import styles from './DriverDetails.module.css'

export default function DriverDetails({ driver, selection, back, following, toggleFollow, showing, toggleRoute }) {
  const { details, trip, error } = selection ?? {}
  const fix = hasFix(driver)
  return (
    <section className={styles.detail}>
      <SidebarLink onClick={back}>← Back to fleet</SidebarLink>
      <h1>{driver.displayName}</h1>
      <p>{activityLabels[driver.activity]} · {gpsLabels[driver.gpsHealth]}</p>
      {error && <p role="alert">{error}</p>}
      {!selection && <p role="status">Loading driver…</p>}
      <dl>
        <dt>Vehicle</dt><dd>{driver.vehicleType ?? '—'}</dd>
        <dt>Registration</dt><dd>{details?.registrationCode ?? '—'}</dd>
        <dt>Available</dt><dd>{details ? (details.available ? 'Yes' : 'No') : '—'}</dd>
        {details?.breakUntil && <><dt>Break ends</dt><dd>{new Date(details.breakUntil).toLocaleTimeString()}</dd></>}
        <dt>Last GPS fix</dt><dd>{fix ? new Date(driver.position.recordedAt).toLocaleString() : '—'}</dd>
      </dl>
      <button disabled={!fix || driver.gpsHealth !== 'FRESH'} onClick={toggleFollow}>
        {following ? 'Stop following' : 'Follow driver'}
      </button>
      {details && !details.assignment && <p>No active delivery.</p>}
      {details?.assignment && (
        <div className={styles.trip}>
          <small>ACTIVE DELIVERY</small>
          <p>Order #{details.assignment.orderId.slice(0, 8)}</p>
          {trip?.stops && <>
            <strong>A · Pickup</strong><p>{trip.stops.pickup.address}</p>
            <strong>B · Delivery</strong><p>{trip.stops.delivery.address}</p>
          </>}
          {!trip && !error && <p>Loading trip…</p>}
          {trip?.routeStatus === 'PENDING' && <p>Waiting for route…</p>}
          {trip?.routeStatus === 'UNAVAILABLE' && <p>Route temporarily unavailable.</p>}
          {trip?.routeStatus === 'READY' && trip.route && <>
            <p>{(trip.route.roadMeters / 1000).toFixed(2)} km total</p>
            <SidebarLink onClick={toggleRoute}>{showing ? 'Hide route' : 'Show route'}</SidebarLink>
          </>}
        </div>
      )}
    </section>
  )
}
