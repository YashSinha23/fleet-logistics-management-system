import React from 'react'
import styles from './Booking.module.css'

function StopDetails({ label, letter, stop, value = {}, onChange }) {
  const instructions = value.instructions ?? ''
  return <fieldset className={styles.stopDetails}>
    <legend><span className={styles.badge} aria-hidden="true">{letter}</span>{label} details</legend>
    <div className={styles.address}>{stop.address}</div>
    <label>Apartment, suite or floor <span>(optional)</span>
      <input aria-label={label + ' unit'} value={value.unit ?? ''} maxLength={100}
        onChange={event => onChange({ ...value, unit: event.target.value })} />
    </label>
    <label className={styles.notes}>Instructions <span>(optional)</span>
      <textarea aria-label={label + ' instructions'} value={instructions} rows={2}
        onChange={event => onChange({ ...value, instructions: Array.from(event.target.value).slice(0, 500).join('') })} />
      <span aria-hidden="true">{Array.from(instructions).length}/500</span>
    </label>
  </fieldset>
}

export default function DeliveryDetails({ sender, locations, details, change, disabled, invalid, nameRef, onFocus }) {
  const other = details.type === 'OTHER'
  return <fieldset className={styles.details} disabled={disabled} onFocus={event => {
    if (event.target.matches('input, textarea')) onFocus()
  }}>
    <div className={styles.sender}>Sender<strong>{sender}</strong></div>
    <fieldset className={styles.recipient}>
      <legend>Who will receive the parcel?</legend>
      <div>
        {['SELF', 'OTHER'].map(type => <label key={type}>
          <input type="radio" name="recipient" checked={type === (details.type ?? 'SELF')}
            onChange={() => change({ ...details, type })} />
          <span>{type === 'SELF' ? 'Myself' : 'Someone else'}</span>
        </label>)}
      </div>
    </fieldset>
    {other && <label>Recipient’s full name
      <input ref={nameRef} required autoComplete="off" maxLength={150} value={details.name ?? ''}
        aria-invalid={invalid} aria-describedby={invalid ? 'recipient-error' : undefined}
        onChange={event => change({ ...details, name: event.target.value })} />
      {invalid && <span id="recipient-error" role="alert">Enter the recipient’s full name.</span>}
    </label>}
    {['pickup', 'delivery'].map((key, i) => <StopDetails key={key} label={i ? 'Delivery' : 'Pickup'}
      letter={i ? 'B' : 'A'} stop={locations[key]} value={details[key]}
      onChange={value => change({ ...details, [key]: { ...value, address: locations[key].address } })} />)}
  </fieldset>
}

