import useMapSheet from '../../components/map/useMapSheet'
import DriverDetails from '../../features/adminFleet/DriverDetails/DriverDetails'
import { filterDrivers, useSelectedDriver } from '../../features/adminFleet/useSelectedDriver'
import React, { useCallback, useEffect, useMemo, useState } from 'react'
import Sidebar, { SidebarLink } from '../../components/layout/Sidebar/Sidebar'
import FleetMap from '../../components/map/FleetMap/FleetMap'
import { useAdminFleet } from '../../features/adminFleet/useAdminFleet'
import { activityLabels as activity, gpsLabels } from '../../features/adminFleet/vehicle'
import vehicleStyles from '../../components/map/layers/adminVehicle.module.css'

import styles from './AdminFleetDashboard.module.css'

const gps = { FRESH: 'Fresh', STALE: 'Stale', NO_POSITION: 'No position' }

function Counts({ title, labels, counts }) {
  return (
    <section className={styles.group}>
      <h2>{title}</h2>
      <dl>
        {Object.entries(labels).map(([key, label]) => (
          <div key={key}>
            <dt>
              {(labels === activity || key === 'STALE') && (
                <span aria-hidden="true" className={vehicleStyles.dot} data-state={key} />
              )}
              {label}
            </dt>
            <dd>{counts[key] ?? 0}</dd>
          </div>
        ))}
      </dl>
    </section>
  )
}

function FleetOverview({ snapshot, drivers, filters, change, select, fit, delayed }) {
  const { totalDrivers, asOf } = snapshot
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
        <div className={styles.top}>
          <h2>Drivers ({drivers.length})</h2>
          <SidebarLink onClick={fit}>Fit fleet</SidebarLink>
        </div>
        <div className={styles.filters}>
          <input type="search" aria-label="Search drivers" placeholder="Driver name or ID"
            value={filters.query} onChange={e => change('query', e.target.value)} />
          <select aria-label="Filter activity" value={filters.activity} onChange={e => change('activity', e.target.value)}>
            <option value="">All activities</option>
            {Object.entries(activity).map(([key, label]) => <option value={key} key={key}>{label}</option>)}
          </select>
          <select aria-label="Filter GPS" value={filters.gps} onChange={e => change('gps', e.target.value)}>
            <option value="">All GPS</option>
            {Object.entries(gps).map(([key, label]) => <option value={key} key={key}>{label}</option>)}
          </select>
        </div>
        {!drivers.length ? <p>{totalDrivers ? 'No matching drivers.' : 'No drivers in the fleet yet.'}</p> : (
          <ul className={styles.list} aria-label="Fleet drivers" tabIndex={0}>
            {drivers.map((driver) => (
              <li key={driver.driverId}>
                <button className={styles.row} onClick={() => select(driver.driverId)}>
                <span>
                  <strong>{driver.displayName}</strong>
                  <br />{activity[driver.activity]}
                </span>
                <span data-health={driver.gpsHealth}>{gpsLabels[driver.gpsHealth]}</span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
    </>
  )
}

export default function AdminFleetDashboard({ token, logout }) {
  const { view, setView, body, gestures } = useMapSheet()
  const { snapshot, error, denyAccess } = useAdminFleet(token)
  const [filters, setFilters] = useState({ query: '', activity: '', gps: '' })
  const [id, setId] = useState(null)
  const [follow, setFollow] = useState(false)
  const [routeId, setRouteId] = useState(null)
  const [fitRequest, setFitRequest] = useState(0)
  const selected = snapshot?.drivers.find(d => d.driverId === id)
  const selection = useSelectedDriver(token, selected?.driverId, denyAccess)
  const stopFollow = useCallback(() => setFollow(false), [])
  const select = useCallback(next => {
    if (next) setView('split')
    if (body.current) body.current.scrollTop = 0
    setId(next)
    setFollow(false)
    setRouteId(null)
  }, [setView, body])
  const fit = () => {
    setFollow(false)
    setFitRequest(n => n + 1)
  }
  const drivers = useMemo(() => {
    if (!snapshot) return []
    const results = filterDrivers(snapshot.drivers, filters.query, filters.activity, filters.gps)
    return selected && !results.includes(selected) ? [...results, selected] : results
  }, [snapshot, filters, selected])
  const fresh = selected?.gpsHealth === 'FRESH'
  const trip = selection?.trip
  const shownTrip = trip?.routeStatus === 'READY' && trip.assignment.assignmentId === routeId ? trip : null

  useEffect(() => {
    if (error && !snapshot) setView('split')
    if (!fresh) setFollow(false)
    if (id && !selected) select(null)
  }, [id, selected, fresh, select, error, snapshot, setView])

  return (
    <div className={styles.dashboard} data-view={view} {...gestures}>
      <Sidebar>
        <button className={styles.handle} aria-label={view === 'stats' ? 'Restore split view' : 'Expand fleet overview'}
          onClick={() => setView(view === 'stats' ? 'split' : 'stats')} />
        <div className={styles.top}>
          <small>FLEET OVERVIEW</small>
          <SidebarLink onClick={logout}>Sign out</SidebarLink>
        </div>
        <div ref={body} className={styles.body}>
          {error && <p role="alert">{error}</p>}
          {!error && !snapshot && <p role="status">Loading fleet…</p>}
          {selected ? (
            <DriverDetails driver={selected} selection={selection} back={() => { select(null); fit() }}
              following={follow && fresh} toggleFollow={() => { setView('split'); setFollow(value => !value) }}
              showing={Boolean(shownTrip)} toggleRoute={() => {
                setFollow(false)
                setView('split')
                setRouteId(shownTrip ? null : trip.assignment.assignmentId)
              }} />
          ) : snapshot && (
            <FleetOverview snapshot={snapshot} drivers={drivers} delayed={Boolean(error)}
              filters={filters} select={select} fit={() => { setView('split'); fit() }}
              change={(key, value) => { setFilters({ ...filters, [key]: value }); fit() }} />
          )}
        </div>
      </Sidebar>
      <FleetMap overview drivers={drivers} selectedId={selected?.driverId} onSelect={select}
        following={follow && fresh} onDrag={stopFollow} shownTrip={shownTrip} fitRequest={fitRequest} />
    </div>
  )
}
