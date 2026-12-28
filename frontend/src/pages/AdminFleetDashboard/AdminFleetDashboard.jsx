import React from 'react'
import Sidebar, { SidebarLink } from '../../components/layout/Sidebar/Sidebar'
import FleetMap from '../../components/map/FleetMap/FleetMap'
import { useAdminFleet } from '../../features/adminFleet/useAdminFleet'
import styles from './AdminFleetDashboard.module.css'

const activity = {
  ROAMING: 'Roaming', WAITING: 'Waiting', REPOSITIONING: 'Repositioning',
  ASSIGNED: 'Assigned', DELIVERING: 'Delivering', ON_BREAK: 'On break',
  UNAVAILABLE: 'Unavailable', UNKNOWN: 'Unknown',
}
const gps = { FRESH: 'Fresh', STALE: 'Stale', NO_POSITION: 'No position' }

function Counts({ title, labels, counts }) {
  return (
    <section className={styles.group}>
      <h2>{title}</h2>
      <dl>
        {Object.entries(labels).map(([key, label]) => (
          <div key={key}>
            <dt>{label}</dt>
            <dd>{counts[key] ?? 0}</dd>
          </div>
        ))}
      </dl>
    </section>
  )
}

function FleetOverview({ snapshot, delayed }) {
  const { drivers, totalDrivers, asOf } = snapshot
  return (
    <>
      <h1>{totalDrivers} {totalDrivers === 1 ? 'driver' : 'drivers'}</h1>
      <div className={styles.updated}>
        {delayed ? 'Last successful update' : 'Updated'}{' '}
        <time dateTime={asOf}>{new Date(asOf).toLocaleTimeString()}</time>
      </div>
      <Counts title="Activity" labels={activity} counts={snapshot.byActivity} />
      <Counts title="GPS health" labels={gps} counts={snapshot.byGpsHealth} />
      <section className={styles.group}>
        <h2>Drivers</h2>
        {!drivers.length ? <p>No drivers in the fleet yet.</p> : (
          <ul className={styles.list} aria-label="Fleet drivers" tabIndex={0}>
            {drivers.map((driver) => (
              <li key={driver.driverId}>
                <div>
                  <strong>{driver.displayName}</strong>
                  <div>{activity[driver.activity]}</div>
                </div>
                <span data-health={driver.gpsHealth}>{driver.gpsHealth === 'NO_POSITION' ? 'No position' : gps[driver.gpsHealth] + ' GPS'}</span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </>
  )
}

export default function AdminFleetDashboard({ token, logout }) {
  const { snapshot, error } = useAdminFleet(token)
  return (
    <>
      <Sidebar>
        <div className={styles.top}>
          <small>FLEET OVERVIEW</small>
          <SidebarLink onClick={logout}>Sign out</SidebarLink>
        </div>
        {error && <p role="alert">{error}</p>}
        {!error && !snapshot && <p role="status">Loading fleet…</p>}
        {snapshot && <FleetOverview snapshot={snapshot} delayed={Boolean(error)} />}
      </Sidebar>
      <FleetMap overview />
    </>
  )
}
