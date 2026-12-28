// Only selects a screen. Gateway and Fleet verify the JWT and authorize every read.
export function dashboardSession(token) {
  try {
    const parts = token.split('.')
    if (parts.length === 3 && parts.every(Boolean)) {
      const payload = parts[1].replaceAll('-', '+').replaceAll('_', '/')
      const { role, exp } = JSON.parse(atob(payload))
      if (role === 'CUSTOMER' || role === 'ADMIN') return { token, role, exp }
    }
  } catch {
    // Reject unreadable tokens and unsupported roles without starting dashboard requests.
  }
  throw new Error('No dashboard is available for this account.')
}

export function dashboardRole(token) {
  return dashboardSession(token).role
}
