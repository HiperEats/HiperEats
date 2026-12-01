// The pages of each role (HE-184). The menu shows only the pages of the user's role, and the first
// one is the home page of the role. The backend still checks the role on every endpoint; this only
// decides what the UI shows. The frontend tasks of each story (HE-179 to HE-183) fill these pages
// and add their own.

export const PAGES = [
  { path: '/accounts', title: 'Accounts', roles: ['ADMIN'] },
  { path: '/scooters', title: 'Scooters', roles: ['OPERATOR'] },
  { path: '/available-scooters', title: 'Available scooters', roles: ['COURIER'] },
  { path: '/tickets', title: 'Tickets', roles: ['TECHNICIAN'] },
  { path: '/reports', title: 'Reports', roles: ['CHAIN_MANAGER'] },
]

export function pagesOf(role) {
  return PAGES.filter((page) => page.roles.includes(role))
}

/** The page a user lands on after logging in. */
export function homeOf(role) {
  return pagesOf(role)[0]?.path ?? '/forbidden'
}
