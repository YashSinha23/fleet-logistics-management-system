// Notes follow their address through edits, swaps and pin moves.
export function reconcileDetails(details, locations, confirmChange = message => window.confirm(message)) {
  const changed = ['pickup', 'delivery'].filter(key => {
    const note = details[key]
    return locations[key]?.latitude != null && note?.address &&
      note.address.trim().toLowerCase() !== locations[key].address.trim().toLowerCase()
  })
  if (!changed.length) return details
  const populated = changed.filter(key => details[key].unit?.trim() || details[key].instructions?.trim())
  if (populated.length && !confirmChange('Changing the ' + populated.join(' and ') +
      ' address will clear its unit and instructions. Continue?')) return null
  const next = { ...details }
  for (const key of changed) delete next[key]
  return next
}

export function bookingRequest(locations, details) {
  function stop(key) {
    const result = { ...locations[key] }
    for (const field of ['unit', 'instructions']) {
      const value = details[key]?.[field]?.trim()
      if (value) result[field] = value
    }
    return result
  }
  return {
    pickup: stop('pickup'), delivery: stop('delivery'),
    recipient: details.type === 'OTHER' ? { type: 'OTHER', fullName: details.name.trim() } : { type: 'SELF' },
  }
}
