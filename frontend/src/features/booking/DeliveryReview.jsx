import React from 'react'
import { money, miles, etaRange } from './quote'
import styles from './Review.module.css'

function Stop({ stop, letter, label }) {
  return <div className={styles.stop}>
    <span aria-hidden="true">{letter}</span>
    <div>
      <div className={styles.label}>{label}</div>
      <strong>{stop.address}</strong>
      {stop.unit && <div>{stop.unit}</div>}
      {stop.instructions && <div className={styles.note}>{stop.instructions}</div>}
    </div>
  </div>
}

export default function DeliveryReview({ quote, goTo, locked }) {
  const { pickup, delivery, senderFullName, recipient, pricing, eta, distanceMeters } = quote
  const distance = miles(distanceMeters)
  return <div className={styles.review}>
    <div className={styles.estimate} role="status">
      <div>Estimated delivery<strong>{etaRange(eta)}</strong></div>
      <span>{distance} mi</span>
    </div>
    <div className={styles.card}>
      <div className={styles.row}>
        <h2>Delivery route</h2>
        <button disabled={locked} aria-label="Edit locations" onClick={() => goTo('locations')}>Edit</button>
      </div>
      <Stop stop={pickup} letter="A" label="Pickup" />
      <Stop stop={delivery} letter="B" label="Drop-off" />
    </div>
    <div className={styles.people}>
      <div className={styles.row}>
        <h2>Delivery details</h2>
        <button disabled={locked} aria-label="Edit delivery details" onClick={() => goTo('details')}>Edit</button>
      </div>
      <dl>
        <div><dt>Sender</dt><dd>{senderFullName}</dd></div>
        <div><dt>Recipient{recipient.type === 'SELF' && ' · Myself'}</dt><dd>{recipient.fullName}</dd></div>
      </dl>
    </div>
    <div className={styles.card}>
      <h2>Price breakdown</h2>
      <dl>
        <div><dt>Base fee</dt><dd>{money(pricing.baseFeeCents)}</dd></div>
        <div><dt>Distance fee<span>{distance} mi at {money(pricing.rateCentsPerMile)}/mi</span></dt>
          <dd>{money(pricing.distanceFeeCents)}</dd></div>
        <div className={styles.total}><dt>Total</dt><dd>{money(pricing.totalCents)}</dd></div>
      </dl>
    </div>
  </div>
}
