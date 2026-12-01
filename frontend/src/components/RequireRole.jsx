import { Navigate } from 'react-router'
import { useAuth } from '../auth/authContext'
import ForbiddenPage from '../pages/ForbiddenPage'

/**
 * Shows the page only to a logged-in user with one of these roles: nobody logged in goes to the
 * log-in page, another role sees the forbidden page (HE-184).
 */
export default function RequireRole({ roles, children }) {
  const { session } = useAuth()
  if (!session) {
    return <Navigate to="/login" replace />
  }
  if (roles && !roles.includes(session.role)) {
    return <ForbiddenPage />
  }
  return children
}
