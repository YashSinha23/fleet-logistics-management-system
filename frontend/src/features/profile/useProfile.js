import { useEffect, useState } from 'react'
import api from '../../services/apiClient.js'

export function initials(profile) {
  const words = profile?.fullName?.trim().split(/\s+/)
  if (!words?.[0]) return Array.from(profile?.email || '•')[0].toUpperCase()
  return (Array.from(words[0])[0] + (words.length > 1 ? Array.from(words.at(-1))[0] : '')).toUpperCase()
}

export function useProfile(token) {
  const [profile, setProfile] = useState(null)
  const [loadError, setLoadError] = useState(false)
  const [saving, setSaving] = useState(false)
  const [revision, setRevision] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    api('auth/me', token, null, controller.signal)
      .then(data => {
        if (!controller.signal.aborted) setProfile(data)
      })
      .catch(() => { if (!controller.signal.aborted) setLoadError(true) })
    return () => controller.abort()
  }, [token, revision])

  function retry() {
    setLoadError(false)
    setRevision(n => n + 1)
  }

  async function save(fullName) {
    setSaving(true)
    try {
      const updated = await api('auth/me', token, { fullName }, undefined, 'PATCH')
      if (!updated?.profileComplete) throw new Error('Profile update was not confirmed.')
      setProfile(updated)
    } finally {
      setSaving(false)
    }
  }

  // Order may have a more recent view of the profile than the current tab.
  function markIncomplete() {
    setProfile(current => ({ ...current, fullName: null, profileComplete: false }))
  }

  return { profile, loadError, retry, save, saving, markIncomplete }
}
