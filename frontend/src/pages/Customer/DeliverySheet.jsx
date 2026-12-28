import React, { useCallback } from 'react'
import Sidebar from '../../components/layout/Sidebar/Sidebar'
import FleetMap from '../../components/map/FleetMap/FleetMap'
import useMapSheet from '../../components/map/useMapSheet'
import styles from './Customer.module.css'

export default function DeliverySheet({ heading, children, order, trip, candidates }) {
  const { view, setView, body, gestures } = useMapSheet()
  const restore = useCallback(() => setView('split'), [setView])
  const expanded = view === 'stats'

  return (
    <article className={styles.split} data-view={expanded ? 'details' : view} {...gestures}>
      <Sidebar>
        <div className={styles.sheetTop}>
          <button className={styles.handle} aria-expanded={expanded}
            aria-label={expanded ? 'Restore split view' : 'Expand delivery details'}
            onClick={() => setView(expanded ? 'split' : 'stats')} />
          {heading}
        </div>
        <div className={styles.sheetBody} ref={body}>{children}</div>
      </Sidebar>
      <FleetMap order={order} trip={trip} candidates={candidates} onDeliveryMarker={restore} />
      <button className={styles.mapToggle} onClick={() => setView(view === 'map' ? 'split' : 'map')}>
        {view === 'map' ? 'Show details' : 'Full map'}
      </button>
    </article>
  )
}
