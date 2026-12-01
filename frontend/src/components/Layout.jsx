import { NavLink, Outlet } from 'react-router'
import { useAuth } from '../auth/authContext'
import { pagesOf } from '../roles'

/** The frame of every page after logging in: the menu of the user's role and "Log out". */
export default function Layout() {
  const { session, logOut } = useAuth()

  return (
    <>
      <header className="app-header">
        <span className="brand">HiperEats</span>
        <nav aria-label="Main">
          <ul>
            {pagesOf(session.role).map((page) => (
              <li key={page.path}>
                <NavLink to={page.path} data-testid={`menu-${page.path.slice(1)}`}>{page.title}</NavLink>
              </li>
            ))}
          </ul>
        </nav>
        <span className="current-user" data-testid="current-user">{session.email}</span>
        <button type="button" onClick={logOut} data-testid="logout">Log out</button>
      </header>
      <main>
        <Outlet />
      </main>
    </>
  )
}
