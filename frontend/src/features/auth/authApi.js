import api from '../../services/apiClient.js'

export async function authenticate(credentials, signup = false) {
  const session = await api(signup ? 'auth/register' : 'auth/login', null, credentials)
  return session.accessToken
}
