import { createContext, useContext } from 'react'

// The logged-in user, shared by every page: { session, logIn, logOut } (see AuthProvider).
export const AuthContext = createContext(null)

export function useAuth() {
  return useContext(AuthContext)
}
