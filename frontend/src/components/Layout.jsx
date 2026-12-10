import { NavLink, Outlet } from 'react-router'
import { useAuth } from '../auth/authContext'
import { menuOf } from '../roles'

/** The frame of every page after logging in: the menu of the user's role and "Log out". */
export default function Layout() {
  const { session, logOut } = useAuth()

  return (
    <>
      <header className="app-header">
        <span className="brand">HiperEats</span>
        <nav aria-label="Main">
          <ul>
            {menuOf(session.role).map((page) => (
              <li key={page.id}>
                <NavLink to={page.path} data-testid={`menu-${page.id}`}>
                  {page.title}
                </NavLink>
              </li>
            ))}
          </ul>
        </nav>
        <span className="current-user" data-testid="current-user">
          Logged in as {session.email}
        </span>
        <button type="button" onClick={logOut} data-testid="logout">
          Log out
        </button>
      </header>
      <main>
        <Outlet />
      </main>
    </>
  )
}
