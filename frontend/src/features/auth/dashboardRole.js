// Only selects a screen. Gateway and Fleet verify the JWT and authorize every read.
export function dashboardRole(token) {
  try {
    const parts = token.split('.')
    if (parts.length === 3 && parts.every(Boolean)) {
      const payload = parts[1].replaceAll('-', '+').replaceAll('_', '/')
      const { role } = JSON.parse(atob(payload))
      if (role === 'CUSTOMER' || role === 'ADMIN') return role
    }
  } catch {
    // Reject unreadable tokens and unsupported roles without starting dashboard requests.
  }
  throw new Error('No dashboard is available for this account.')
}
