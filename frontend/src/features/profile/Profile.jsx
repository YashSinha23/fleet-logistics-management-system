import React, { useEffect, useRef, useState } from 'react'
import { initials } from './useProfile'
import styles from './Profile.module.css'

function NameForm({ account, onCancel, onSaved, booking = false }) {
  const { profile, saving, save } = account
  const [name, setName] = useState(profile.fullName || '')
  const [error, setError] = useState('')
  const trimmed = name.trim()
  const invalid = name.length > 0 && !trimmed

  async function submit(event) {
    event.preventDefault()
    if (saving || !trimmed || trimmed === profile.fullName) return
    setError('')
    try {
      await save(trimmed)
      onSaved()
    } catch (err) {
      setError(err.code === 400 ? 'Enter a valid name of up to 150 characters.' :
        'We couldn’t confirm the update. Check your connection and try again.')
    }
  }

  return (
    <form onSubmit={submit} className={styles.form}>
      <label htmlFor="profile-name">Full name</label>
      <input id="profile-name" name="fullName" autoComplete="name" required maxLength={150}
        autoFocus value={name} readOnly={saving} aria-invalid={invalid}
        aria-describedby={invalid || error ? 'name-error' : undefined}
        onChange={event => { setName(event.target.value); setError('') }} />
      {(invalid || error) && <p id="name-error" role="alert">{invalid ? 'Enter your full name.' : error}</p>}
      <div className={styles.field}><span>Email</span>{profile.email}</div>
      <div className={styles.actions}>
        <button type="button" disabled={saving} onClick={onCancel}>{booking ? 'Not now' : 'Cancel'}</button>
        <button type="submit" disabled={saving || !trimmed || trimmed === profile.fullName}>
          {saving ? 'Saving…' : booking ? 'Save and continue' : 'Save changes'}
        </button>
      </div>
    </form>
  )
}

export function ProfilePrompt({ account, onCancel, onSaved }) {
  const dialog = useRef(null)
  useEffect(() => {
    const element = dialog.current
    element.showModal()
    return () => element.close()
  }, [])
  return (
    <dialog ref={dialog} className={styles.dialog} aria-labelledby="complete-title"
      aria-describedby="complete-help" onCancel={event => {
        event.preventDefault()
        if (!account.saving) onCancel()
      }}>
      <h2 id="complete-title">Complete your profile</h2>
      <p id="complete-help">Add your full name to use as the sender. You’ll review your delivery before placing the order.</p>
      <NameForm account={account} booking onCancel={onCancel} onSaved={onSaved} />
    </dialog>
  )
}

export function Account({ account, logout }) {
  const { profile, saving, loadError, retry } = account
  const [editing, setEditing] = useState(false)
  const [saved, setSaved] = useState(false)
  const edit = () => { setSaved(false); setEditing(true) }
  return (
    <section className={styles.account}>
      <h1>Account</h1>
      <p>Manage your personal information.</p>
      {loadError ? (
        <div role="alert">Couldn’t load your profile. <button onClick={retry}>Try again</button></div>
      ) : !profile ? <p role="status">Loading profile…</p> : (
        <div className={styles.panel}>
          <div className={styles.identity}>
            <span aria-hidden="true">{initials(profile)}</span>
            <div><strong>{profile.fullName || 'Customer'}</strong>{profile.email}</div>
          </div>
          <div className={styles.info}>
            <div className={styles.title}>
              <h2>Personal information</h2>
              {!editing && profile.profileComplete && <button onClick={edit} disabled={saving}>Edit</button>}
            </div>
            {editing ? (
              <NameForm account={account} onCancel={() => setEditing(false)}
                onSaved={() => { setEditing(false); setSaved(true) }} />
            ) : (
              <>
                {!profile.profileComplete && (
                  <div className={styles.notice}>
                    Complete your profile to book deliveries.
                    <button onClick={edit} disabled={saving}>Add your full name →</button>
                  </div>
                )}
                <div className={styles.field}><span>Full name</span>{profile.fullName || 'Not provided'}</div>
                <div className={styles.field}><span>Email</span>{profile.email}</div>
                {saved && <p role="status">Your profile has been updated.</p>}
              </>
            )}
          </div>
        </div>
      )}
      <button className={styles.logout} onClick={logout} disabled={saving}>
        Sign out
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
          <path d="M10 4H4v16h6M9 12h12m-5-5 5 5-5 5" />
        </svg>
      </button>
    </section>
  )
}
