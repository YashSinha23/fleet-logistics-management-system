import React, { useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import DeliverySheet from '../../pages/Customer/DeliverySheet'
import { ProfilePrompt } from '../profile/Profile'
import { createOrder } from '../orders/orderApi'
import api from '../../services/apiClient'
import AddressField from './AddressField'
import { usePinMove } from './usePinMove'
import { confirmed, usePreview } from './usePreview'
import styles from './Booking.module.css'

export default function BookDelivery({ token, account, draft, setDraft }) {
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
  const { pickup, delivery, route, loading, message, retry, acceptRoute } = usePreview(token, draft)
  const booking = useMemo(() => ({ pickup, delivery, route }), [pickup, delivery, route])
  const pins = usePinMove(token, draft, update, acceptRoute, busy || shuffling || loading || prompt)
  const locked = busy || shuffling || pins.moving

  useEffect(() => {
    active.current = true
    return () => { active.current = false; shuffleRequest.current?.abort() }
  }, [])

  function update(pair) {
    setError('')
    setCompleted(false)
    setDraft(pair)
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
    setBusy(true)
    try {
      const item = await createOrder(token, { pickup, delivery })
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
    <DeliverySheet pins={pins} booking={booking} onSheetToggle={() => { autoExpanded.current = false }} heading={<div className={styles.heading}>
      <h1>Book a delivery</h1><div className={styles.mobile}>{shuffleButton}</div>
    </div>} footer={<div className={styles.footer}>
      {account.loadError ? <button onClick={account.retry}>Retry loading profile</button> :
        <button disabled={locked || !route || !account.profile || account.saving} onClick={create}>
          {pins.moving ? 'Updating stop…' : busy ? 'Booking delivery…' : loading ? 'Calculating route…' : 'Book delivery'}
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
          update({ ...draft, [key]: stop })
          if (!confirmed(stop)) return
          if (key === 'pickup' && !delivery) deliveryInput.current.focus()
          else if (key === 'delivery' && !pickup) pickupInput.current.focus()
          else if (autoExpanded.current) {
            setView('split')
            autoExpanded.current = false
          }
        }
        return <div className={styles.form}>
          <div className={styles.stops}>
            <AddressField label="Pickup" letter="A" inputRef={pickupInput} token={token} value={draft.pickup}
              disabled={locked} onFocus={focus} onChange={stop => change('pickup', stop)} />
            <button aria-label="Swap locations" className={styles.swap} disabled={locked || !pickup || !delivery}
              onClick={() => update({ pickup: delivery, delivery: pickup })}>⇅</button>
            <AddressField label="Drop-off" letter="B" inputRef={deliveryInput} token={token} value={draft.delivery}
              disabled={locked} onFocus={focus} onChange={stop => change('delivery', stop)} />
          </div>
          <div className={styles.desktop}>{shuffleButton}</div>
          {route && !pins.moving && <div className={styles.summary} role="status">
            <div>Distance<strong>{(route.distanceMeters / 1000).toFixed(2)} km</strong></div>
            <div>Drive time<strong>~{Math.max(1, Math.round(route.durationSeconds / 60))} min</strong></div>
          </div>}
          {!route && !loading && !message && <p>Choose two stops in Manhattan or try Shuffle.</p>}
          {message && !pins.moving && <p role="alert">{message} {retry && <button className={styles.retry} disabled={locked} onClick={retry}>Retry</button>}</p>}
          {error && <p role="alert">{error}</p>}
          {completed && <p role="status">Profile saved. Review your stops before booking.</p>}
        </div>
      }}
    </DeliverySheet>
    {prompt && <ProfilePrompt account={account} onCancel={() => setPrompt(false)}
      onSaved={() => { setPrompt(false); setCompleted(true) }} />}
  </>
}
