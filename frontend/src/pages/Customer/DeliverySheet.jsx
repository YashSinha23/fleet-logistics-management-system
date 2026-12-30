import React, { useCallback, useLayoutEffect } from 'react'
import Sidebar from '../../components/layout/Sidebar/Sidebar'
import FleetMap from '../../components/map/FleetMap/FleetMap'
import useMapSheet from '../../components/map/useMapSheet'
import styles from './Customer.module.css'

export default function DeliverySheet({ step, heading, children, footer, pins, booking, onSheetToggle, order, trip, candidates }) {
  const { view, setView, body, gestures } = useMapSheet()
  useLayoutEffect(() => {
    if (!step) return
    body.current.scrollTop = 0
    if (matchMedia('(max-width: 750px)').matches) setView(step === 'locations' ? 'split' : 'stats')
  }, [step, body, setView])
  const restore = useCallback(() => setView('split'), [setView])
  const expanded = view === 'stats'

  return (
    <article className={styles.split} data-booking={booking ? true : undefined} data-view={expanded ? 'details' : view} {...gestures}>
      <Sidebar>
        <div className={styles.sheetTop} onTouchStart={onSheetToggle}>
          <button className={styles.handle} aria-expanded={expanded}
            aria-label={expanded ? 'Restore split view' : 'Expand delivery details'}
            onClick={() => { onSheetToggle?.(); setView(expanded ? 'split' : 'stats') }} />
          {heading}
        </div>
        <div className={styles.sheetBody} ref={body}>
          {booking ? children({ view, setView }) : children}
        </div>
        {footer}
      </Sidebar>
      <FleetMap pins={pins} booking={booking} order={order} trip={trip} candidates={candidates} onDeliveryMarker={restore} />
      <button className={styles.mapToggle} onClick={() => setView(view === 'map' ? 'split' : 'map')}>
        {view === 'map' ? 'Show details' : 'Full map'}
      </button>
    </article>
  )
}
