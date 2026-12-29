import React, { useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import DeliverySheet from '../../pages/Customer/DeliverySheet'
import { ProfilePrompt } from '../profile/Profile'
import { createOrder } from '../orders/orderApi'
import api from '../../services/apiClient'
import DeliveryDetails from './DeliveryDetails'
import { bookingRequest, reconcileDetails } from './bookingDraft'
import AddressField from './AddressField'
import { usePinMove } from './usePinMove'
import { confirmed, usePreview } from './usePreview'
import styles from './Booking.module.css'

export default function BookDelivery({ token, account, draft, setDraft }) {
  const { locations = {}, details = {}, step = 'locations' } = draft
  const editing = step === 'details'
  const nameRef = useRef(null)
  const [invalid, setInvalid] = useState(false)
  const navigate = useNavigate()
  const [prompt, setPrompt] = useState(false)
  const [completed, setCompleted] = useState(false)
  const [busy, setBusy] = useState(false)
  const [shuffling, setShuffling] = useState(false)
  const [error, setError] = useState('')
  const active = useRef(true)
  const shuffleRequest = useRef(null)
  const pickupInput = useRef(null)
  const deliveryInput = useRef(null)
  const autoExpanded = useRef(false)
  const { pickup, delivery, route, loading, message, retry, acceptRoute } = usePreview(token, locations)
  const booking = useMemo(() => ({ pickup, delivery, route }), [pickup, delivery, route])
  const pins = usePinMove(token, locations, update, acceptRoute, busy || shuffling || loading || prompt)
  const locked = busy || shuffling || pins.moving

  useEffect(() => {
    active.current = true
    return () => { active.current = false; shuffleRequest.current?.abort() }
  }, [])

  function changeDetails(next) {
    setInvalid(false)
    setError('')
    setDraft({ ...draft, details: next })
  }

  function goTo(step) {
    autoExpanded.current = false
    setError('')
    setInvalid(false)
    setDraft({ ...draft, step })
  }

  function update(pair, swapped = false) {
    const next = swapped ? { ...details, pickup: details.delivery, delivery: details.pickup }
      : reconcileDetails(details, pair)
    if (!next) return false
    setError('')
    setCompleted(false)
    setDraft({ ...draft, locations: pair, details: next })
    return true
  }

  async function shuffle() {
    autoExpanded.current = false
    setShuffling(true)
    setError('')
    const controller = new AbortController()
    shuffleRequest.current = controller
    try {
      const pair = await api('orders/locations/shuffle', token, null, controller.signal)
      if (active.current) update(pair)
    } catch {
      if (active.current) setError('Couldn’t shuffle locations. Try again.')
    } finally {
      if (active.current) setShuffling(false)
    }
  }

  async function create() {
    if (!route || locked) return
    setCompleted(false)
    setError('')
    if (!account.profile?.profileComplete) {
      setPrompt(true)
      return
    }
    if (!editing) {
      goTo('details')
      return
    }
    if (details.type === 'OTHER' && !details.name?.trim()) {
      setInvalid(true)
      nameRef.current?.focus()
      return
    }
    setBusy(true)
    try {
      const item = await createOrder(token, bookingRequest(locations, details))
      setDraft(previous => previous === draft ? {} : previous)
      if (active.current) navigate('/orders/' + encodeURIComponent(item.id))
    } catch (err) {
      if (!active.current) return
      if (err.reason === 'PROFILE_INCOMPLETE') {
        account.markIncomplete()
        setPrompt(true)
      } else {
        setError(err.code === 400 ? 'Check both delivery locations.' : 'Booking failed. Check My Orders before retrying.')
      }
      setBusy(false)
    }
  }

  const shuffleButton = <button className={styles.shuffle} disabled={locked} onClick={shuffle}>
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M3 6h2c6 0 8 12 14 12h2m-3-3 3 3-3 3M3 18h2c2 0 3-1 5-3m4-6c2-2 3-3 5-3h2m-3-3 3 3-3 3"/>
    </svg>{shuffling ? 'Shuffling…' : 'Shuffle'}
  </button>

  return <>
    <DeliverySheet step={step} pins={pins} booking={booking} onSheetToggle={() => { autoExpanded.current = false }} heading={<>
      <div className={styles.heading}>
        {editing && <button className={styles.back} disabled={locked} aria-label="Back to locations"
          onClick={() => goTo('locations')}>←</button>}
        <h1>{editing ? 'Delivery details' : 'Book a delivery'}</h1>
        {!editing && <div className={styles.mobile}>{shuffleButton}</div>}
      </div>
      <div className={styles.progress}>
        {editing ? <button disabled={locked} onClick={() => goTo('locations')}>✓ Locations</button>
          : <strong aria-current="step">1 · Locations</strong>}
        <i aria-hidden="true" />
        {editing ? <strong aria-current="step">2 · Details</strong> : <span>2 · Details</span>}
      </div>
    </>} footer={<div className={styles.footer} data-sheet-footer>
      {account.loadError ? <button onClick={account.retry}>Retry loading profile</button> :
        <button disabled={locked || !route || !account.profile || account.saving} onClick={create}>
          {pins.moving ? 'Updating stop…' : busy ? 'Booking delivery…' : loading ? 'Calculating route…' : editing ? 'Book delivery' : 'Continue'}
        </button>}
    </div>}>
      {({ view, setView }) => {
        function focus() {
          if (view === 'split' && matchMedia('(max-width: 750px)').matches) {
            autoExpanded.current = true
            setView('stats')
          }
        }
        function change(key, stop) {
          if (!update({ ...locations, [key]: stop })) return
          if (!confirmed(stop)) return
          if (key === 'pickup' && !delivery) deliveryInput.current.focus()
          else if (key === 'delivery' && !pickup) pickupInput.current.focus()
          else if (autoExpanded.current) {
            setView('split')
            autoExpanded.current = false
          }
        }
        return <div className={styles.form}>
          {editing ? <DeliveryDetails sender={account.profile?.fullName} locations={locations} details={details}
            change={changeDetails} disabled={locked} invalid={invalid} nameRef={nameRef} onFocus={focus} /> : <>
            <div className={styles.stops}>
              <AddressField label="Pickup" letter="A" inputRef={pickupInput} token={token} value={locations.pickup}
                disabled={locked} onFocus={focus} onChange={stop => change('pickup', stop)} />
              <button aria-label="Swap locations" className={styles.swap} disabled={locked || !pickup || !delivery}
                onClick={() => update({ pickup: delivery, delivery: pickup }, true)}>⇅</button>
              <AddressField label="Drop-off" letter="B" inputRef={deliveryInput} token={token} value={locations.delivery}
                disabled={locked} onFocus={focus} onChange={stop => change('delivery', stop)} />
            </div>
            <div className={styles.desktop}>{shuffleButton}</div>
            {route && !pins.moving && <div className={styles.summary} role="status">
              <div>Distance<strong>{(route.distanceMeters / 1609.344).toFixed(2)} mi</strong></div>
              <div>Drive time<strong>~{Math.max(1, Math.round(route.durationSeconds / 60))} min</strong></div>
            </div>}
            {!route && !loading && !message && <p>Choose two stops in Manhattan or try Shuffle.</p>}
          </>}
          {message && !pins.moving && <p role="alert">{message} {retry && <button className={styles.retry} disabled={locked} onClick={retry}>Retry</button>}</p>}
          {error && <p role="alert">{error}</p>}
          {completed && <p role="status">Profile saved. Check your details before booking.</p>}
        </div>
      }}
    </DeliverySheet>
    {prompt && <ProfilePrompt account={account} onCancel={() => setPrompt(false)}
      onSaved={() => { setPrompt(false); goTo('details'); setCompleted(true) }} />}
  </>
}
