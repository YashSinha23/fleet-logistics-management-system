export function searchMessage(search) {
  if (search.state === 'closed') return 'Checking the latest order status…'
  if (search.state === 'error' || search.state === 'denied') return search.message
  if (search.state === 'loading') return 'Looking for nearby drivers…'

  const count = search.candidates.length
  if (!count) return 'No available drivers nearby. We’ll keep searching.'
  return count === 1 ? '1 nearby driver' : count + ' nearby drivers'
}
