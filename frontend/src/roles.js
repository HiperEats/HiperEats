import AccountsPage from './pages/AccountsPage'
import AvailableScootersPage from './pages/AvailableScootersPage'
import ChargesPage from './pages/ChargesPage'
import FleetStatePage from './pages/FleetStatePage'
import MaintenanceTicketsPage from './pages/MaintenanceTicketsPage'
import MyShiftPage from './pages/MyShiftPage'
import MyTripsPage from './pages/MyTripsPage'
import MyUsePage from './pages/MyUsePage'
import PlatformHealthPage from './pages/PlatformHealthPage'
import RegisterScooterPage from './pages/RegisterScooterPage'
import RegisterStorePage from './pages/RegisterStorePage'
import ReportsPage from './pages/ReportsPage'
import RulesOfUsePage from './pages/RulesOfUsePage'
import ScootersPage from './pages/ScootersPage'
import TechnologyMetricsPage from './pages/TechnologyMetricsPage'
import TicketsPage from './pages/TicketsPage'
import UnlockCommandsPage from './pages/UnlockCommandsPage'

// The pages of each role (HE-184). The menu shows only the pages of the user's role; HOME is where
// each role lands after logging in. The backend still checks the role on every endpoint: this only
// decides what the UI shows. Each frontend task (HE-179 to HE-183) replaces the component of its
// page, or adds a page here with its roles; a page with inMenu: false (for example the details of
// one scooter) is reachable but not listed in the menu.

export const PAGES = [
  { id: 'accounts', path: '/accounts', title: 'Accounts', roles: ['ADMIN'], component: AccountsPage },
  {
    id: 'platform-health',
    path: '/platform-health',
    title: 'Platform health',
    roles: ['ADMIN'],
    component: PlatformHealthPage,
  },
  { id: 'scooters', path: '/scooters', title: 'Scooters', roles: ['OPERATOR'], component: ScootersPage },
  {
    id: 'register-scooter',
    path: '/scooters/new',
    title: 'Register scooter',
    roles: ['OPERATOR'],
    component: RegisterScooterPage,
  },
  {
    id: 'register-store',
    path: '/stores/new',
    title: 'Register store',
    roles: ['OPERATOR'],
    component: RegisterStorePage,
  },
  {
    id: 'available-scooters',
    path: '/available-scooters',
    title: 'Available scooters',
    roles: ['COURIER'],
    component: AvailableScootersPage,
  },
  {
    id: 'fleet',
    path: '/fleet',
    title: 'Fleet state',
    roles: ['OPERATOR', 'TECHNICIAN'],
    component: FleetStatePage,
  },
  {
    id: 'maintenance-tickets',
    path: '/maintenance-tickets',
    title: 'Maintenance tickets',
    roles: ['OPERATOR'],
    component: MaintenanceTicketsPage,
  },
  { id: 'my-use', path: '/my-use', title: 'My use', roles: ['COURIER'], component: MyUsePage },
  { id: 'my-shift', path: '/my-shift', title: 'My shift', roles: ['COURIER'], component: MyShiftPage },
  { id: 'my-trips', path: '/my-trips', title: 'My trips', roles: ['COURIER'], component: MyTripsPage },
  {
    id: 'tickets',
    path: '/tickets',
    title: 'Tickets',
    roles: ['OPERATOR', 'TECHNICIAN'],
    component: TicketsPage,
  },
  {
    id: 'unlock-commands',
    path: '/unlock-commands',
    title: 'Unlock commands',
    roles: ['OPERATOR', 'TECHNICIAN'],
    component: UnlockCommandsPage,
  },
  { id: 'reports', path: '/reports', title: 'Reports', roles: ['CHAIN_MANAGER', 'ADMIN'], component: ReportsPage },
  // HE-205: the overtime (BR7) and damage (BR11) charges to the chain, with the scooter and the store of each (HE-206);
  // the backend lets these two roles list them.
  { id: 'charges', path: '/charges', title: 'Charges', roles: ['CHAIN_MANAGER', 'ADMIN'], component: ChargesPage },
  {
    id: 'rules-of-use',
    path: '/rules-of-use',
    title: 'Rules of use',
    roles: ['CHAIN_MANAGER'],
    component: RulesOfUsePage,
  },
  {
    id: 'technology-metrics',
    path: '/technology-metrics',
    title: 'Technology metrics',
    roles: ['CHAIN_MANAGER', 'ADMIN'],
    component: TechnologyMetricsPage,
  },
]

export const HOME = {
  ADMIN: '/accounts',
  OPERATOR: '/scooters',
  COURIER: '/available-scooters',
  TECHNICIAN: '/tickets',
  CHAIN_MANAGER: '/reports',
}

/** The pages the role can open. */
export function pagesOf(role, pages = PAGES) {
  return pages.filter((page) => page.roles.includes(role))
}

/** The pages of the role listed in the menu. */
export function menuOf(role, pages = PAGES) {
  return pagesOf(role, pages).filter((page) => page.inMenu !== false)
}

/** The page a user lands on after logging in; the forbidden page for a role with no pages. */
export function homeOf(role) {
  return Object.hasOwn(HOME, role) ? HOME[role] : '/forbidden'
}
