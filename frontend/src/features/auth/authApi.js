import api from '../../services/apiClient.js'

export async function authenticate(credentials, signup = false) {
  if (signup) await api('auth/register', null, credentials)
  const session = await api('auth/login', null, credentials)
  return session.accessToken
}
