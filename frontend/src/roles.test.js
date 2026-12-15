import { describe, expect, it } from 'vitest'
import { HOME, homeOf, menuOf, PAGES, pagesOf } from './roles'

describe('roles', () => {
  it.each(Object.entries(HOME))('when %s logs in, its home page is one of its own pages', (role, home) => {
    expect(pagesOf(role).map((page) => page.path)).toContain(home)
    expect(homeOf(role)).toBe(home)
  })

  it('when the role is unknown, the home page is the forbidden page and the menu is empty', () => {
    expect(homeOf('PILOT')).toBe('/forbidden')
    expect(homeOf('constructor')).toBe('/forbidden')
    expect(menuOf('PILOT')).toEqual([])
  })

  it('when a page is not in the menu, it is still a page of the role', () => {
    const pages = [
      ...PAGES,
      { id: 'scooter-details', path: '/scooters/:code', title: 'Scooter', roles: ['OPERATOR'], inMenu: false },
    ]

    expect(menuOf('OPERATOR', pages).map((page) => page.id)).toEqual([
      'scooters',
      'register-scooter',
      'register-store',
      'fleet',
      'maintenance-tickets',
      'tickets',
      'unlock-commands',
    ])
    expect(pagesOf('OPERATOR', pages).map((page) => page.id)).toEqual([
      'scooters',
      'register-scooter',
      'register-store',
      'fleet',
      'maintenance-tickets',
      'tickets',
      'unlock-commands',
      'scooter-details',
    ])
  })

  it.each(['OPERATOR', 'TECHNICIAN'])('when %s logs in, the menu has the fleet state (HE-61)', (role) => {
    expect(menuOf(role).map((page) => page.path)).toContain('/fleet')
  })

  it.each(['OPERATOR', 'TECHNICIAN'])('when %s logs in, the menu has the unlock commands (HE-63)', (role) => {
    expect(menuOf(role).map((page) => page.path)).toContain('/unlock-commands')
  })

  it.each(['COURIER', 'CHAIN_MANAGER', 'ADMIN'])(
    'when %s logs in, the unlock commands are not one of its pages',
    (role) => {
      expect(pagesOf(role).map((page) => page.path)).not.toContain('/unlock-commands')
    },
  )

  it.each(['COURIER', 'CHAIN_MANAGER', 'ADMIN'])('when %s logs in, the fleet state is not one of its pages', (role) => {
    expect(pagesOf(role).map((page) => page.path)).not.toContain('/fleet')
  })

  it('when the operator logs in, the menu has "Register store" (HE-859), and no other role has it', () => {
    expect(menuOf('OPERATOR').map((page) => page.path)).toContain('/stores/new')
    for (const role of ['ADMIN', 'COURIER', 'TECHNICIAN', 'CHAIN_MANAGER']) {
      expect(pagesOf(role).map((page) => page.path)).not.toContain('/stores/new')
    }
  })

  it('when the pages are listed, each has its own id and path', () => {
    expect(new Set(PAGES.map((page) => page.id)).size).toBe(PAGES.length)
    expect(new Set(PAGES.map((page) => page.path)).size).toBe(PAGES.length)
  })
})
