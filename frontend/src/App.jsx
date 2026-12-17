import { Navigate, Route, Routes } from 'react-router'
import './App.css'
import AuthProvider from './auth/AuthProvider'
import { useAuth } from './auth/authContext'
import Layout from './components/Layout'
import RequireRole from './components/RequireRole'
import ForbiddenPage from './pages/ForbiddenPage'
import LoginPage from './pages/LoginPage'
import { homeOf, PAGES } from './roles'

/** "/" and unknown paths: the home page of the user's role. */
function Home() {
  const { session } = useAuth()
  return <Navigate to={homeOf(session.role)} replace />
}

// The routes of the web UI (HE-184). The router itself is in main.jsx, so tests can use their own.
export default function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route
          element={
            <RequireRole>
              <Layout />
            </RequireRole>
          }
        >
          {PAGES.map(({ id, path, title, roles, component: Page }) => (
            <Route
              key={id}
              path={path}
              element={
                <RequireRole roles={roles}>
                  <Page title={title} />
                </RequireRole>
              }
            />
          ))}
          <Route path="/forbidden" element={<ForbiddenPage />} />
          <Route path="*" element={<Home />} />
        </Route>
      </Routes>
    </AuthProvider>
  )
}


