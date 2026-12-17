import { NavLink, Outlet } from 'react-router'
import {
  Activity,
  ChartLine,
  History,
  Store,
  SlidersHorizontal,
  LockOpen,
  FileText,
  BarChart3,
  CalendarClock,
  ClipboardList,
  LayoutDashboard,
  LogOut,
  PlusCircle,
  ReceiptText,
  Route,
  Scooter,
  Search,
  Users,
  Wrench,
  CircleUserRound,
} from 'lucide-react'
import { useAuth } from '../auth/authContext'
import { menuOf } from '../roles'
import { Brand } from './UI'

const icons = {
  accounts: Users,
  'platform-health': Activity,
  'register-store': Store,
  'my-trips': History,
  'unlock-commands': LockOpen,
  'rules-of-use': SlidersHorizontal,
  'technology-metrics': ChartLine,
  scooters: Scooter,
  'register-scooter': PlusCircle,
  'available-scooters': Search,
  fleet: LayoutDashboard,
  'maintenance-tickets': ClipboardList,
  'my-use': Route,
  'my-shift': CalendarClock,
  tickets: Wrench,
  reports: BarChart3,
  charges: ReceiptText,
}

export default function Layout() {
  const { session, logOut } = useAuth()
  return (
    <div className="workspace">
      <header className="app-header">
        <Brand />
        <nav aria-label="Main">
          <ul>
            {menuOf(session.role).map((page) => {
              const Icon = icons[page.id] ?? FileText
              return (
                <li key={page.id}>
                  <NavLink end to={page.path} data-testid={`menu-${page.id}`}>
                    <Icon aria-hidden="true" />
                    {page.title}
                  </NavLink>
                </li>
              )
            })}
          </ul>
        </nav>
        <div className="current-user" data-testid="current-user">
          <CircleUserRound aria-hidden="true" />
          <div>
            <strong>{session.role.toLowerCase().replaceAll('_', ' ')}</strong>
            <span className="current-email" title={session.email}>
              <span className="visually-hidden">Logged in as </span>
              {session.email}
            </span>
          </div>
        </div>
        <button type="button" onClick={logOut} data-testid="logout">
          <LogOut aria-hidden="true" />
          Log out
        </button>
      </header>
      <main>
        <Outlet />
      </main>
    </div>
  )
}
