import { fireEvent, screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, loggedInAs, renderAt, stubApi } from '../test/helpers'

// The page where the operator registers a store with its address, location and fleet capacity (HE-859).

const STORES = '/api/v1/stores'

const GLICINIAS = {
  id: 7,
  name: 'Aveiro Glicínias',
  address: 'Rua Direita 10, Aveiro',
  latitude: 40.6405,
  longitude: -8.6538,
  fleetCapacity: 12,
}

function fillIn({
  name = 'Aveiro Glicínias',
  address = 'Rua Direita 10, Aveiro',
  latitude = '40.6405',
  longitude = '-8.6538',
  fleetCapacity = '12',
} = {}) {
  fireEvent.change(screen.getByLabelText('Name'), { target: { value: name } })
  fireEvent.change(screen.getByLabelText('Address'), { target: { value: address } })
  fireEvent.change(screen.getByLabelText('Latitude'), { target: { value: latitude } })
  fireEvent.change(screen.getByLabelText('Longitude'), { target: { value: longitude } })
  fireEvent.change(screen.getByLabelText('Fleet capacity'), { target: { value: fleetCapacity } })
}

function register() {
  fireEvent.click(screen.getByRole('button', { name: 'Register' }))
}

function posts() {
  return fetch.mock.calls.filter(([url, request]) => url === STORES && request?.method === 'POST')
}

async function openAsOperator(responses = {}) {
  stubApi(responses)
  loggedInAs('OPERATOR')
  renderAt('/stores/new')
  await screen.findByRole('heading', { name: 'Register store' })
}

describe('Register store page (HE-859)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('when an operator is logged in, the menu has "Register store" and the page opens', async () => {
    await openAsOperator()

    const menu = screen.getByRole('navigation', { name: 'Main' })
    expect(within(menu).getByRole('link', { name: 'Register store' })).toHaveAttribute('href', '/stores/new')
  })

  it.each(['ADMIN', 'COURIER', 'TECHNICIAN', 'CHAIN_MANAGER'])(
    'when a user with role %s opens it, shows the forbidden page and no menu entry',
    (role) => {
      stubApi()
      loggedInAs(role)
      renderAt('/stores/new')

      expect(screen.getByRole('heading', { name: 'Forbidden' })).toBeInTheDocument()
      expect(screen.queryByRole('link', { name: 'Register store' })).not.toBeInTheDocument()
      expect(screen.queryByLabelText('Name')).not.toBeInTheDocument()
    },
  )

  it('asks for the name, address, location and fleet capacity, all required', async () => {
    await openAsOperator()

    for (const label of ['Name', 'Address', 'Latitude', 'Longitude', 'Fleet capacity']) {
      expect(screen.getByLabelText(label)).toBeRequired()
    }
  })

  it('when the store is registered, sends it with numbers, read with the token, and shows it', async () => {
    const post = vi.fn(() => json(201, GLICINIAS))
    await openAsOperator({ [STORES]: post })

    fillIn()
    register()

    const registered = await screen.findByTestId('registered-store')
    expect(registered).toHaveTextContent('Aveiro Glicínias')
    expect(registered).toHaveTextContent('Rua Direita 10, Aveiro')
    expect(registered).toHaveTextContent('12')
    const [request] = post.mock.calls[0]
    expect(request.method).toBe('POST')
    expect(JSON.parse(request.body)).toEqual({
      name: 'Aveiro Glicínias',
      address: 'Rua Direita 10, Aveiro',
      latitude: 40.6405,
      longitude: -8.6538,
      fleetCapacity: 12,
    })
    expect(new Headers(request.headers).get('Authorization')).toBe('Bearer token-of-OPERATOR')
    expect(screen.getByLabelText('Name')).toHaveValue('')
  })

  it('when the name and address have spaces around, sends them without', async () => {
    const post = vi.fn(() => json(201, GLICINIAS))
    await openAsOperator({ [STORES]: post })

    fillIn({ name: '  Aveiro Glicínias ', address: ' Rua Direita 10, Aveiro ' })
    register()

    await screen.findByTestId('registered-store')
    const body = JSON.parse(post.mock.calls[0][0].body)
    expect(body.name).toBe('Aveiro Glicínias')
    expect(body.address).toBe('Rua Direita 10, Aveiro')
  })

  it('when a field is empty, says which and sends nothing, with the focus on the first one', async () => {
    await openAsOperator()

    fillIn({ name: ' ', fleetCapacity: '' })
    register()

    expect(screen.getByLabelText('Name')).toHaveAccessibleDescription('Enter the name.')
    expect(screen.getByLabelText('Fleet capacity')).toHaveAccessibleDescription('Enter a whole number of at least 1.')
    expect(screen.getByLabelText('Name')).toHaveFocus()
    expect(posts()).toHaveLength(0)
  })

  it.each([
    ['0', 'Enter a whole number of at least 1.'],
    ['1.5', 'Enter a whole number of at least 1.'],
    ['1e1', 'Enter a whole number of at least 1.'],
    ['0x10', 'Enter a whole number of at least 1.'],
    ['2147483648', 'Enter a whole number of at least 1.'],
  ])('BR13: when the fleet capacity is %s, says it must be at least 1 and sends nothing', async (capacity, message) => {
    await openAsOperator()

    fillIn({ fleetCapacity: capacity })
    register()

    expect(screen.getByLabelText('Fleet capacity')).toHaveAccessibleDescription(message)
    expect(posts()).toHaveLength(0)
  })

  it('BR13: a fleet capacity of 1 is sent', async () => {
    const post = vi.fn(() => json(201, { ...GLICINIAS, fleetCapacity: 1 }))
    await openAsOperator({ [STORES]: post })

    fillIn({ fleetCapacity: '1' })
    register()

    await screen.findByTestId('registered-store')
    expect(JSON.parse(post.mock.calls[0][0].body).fleetCapacity).toBe(1)
  })

  it.each([
    ['Latitude', { latitude: '91' }, 'Enter a latitude from -90 to 90.'],
    ['Latitude', { latitude: 'north' }, 'Enter a latitude from -90 to 90.'],
    ['Longitude', { longitude: '-181' }, 'Enter a longitude from -180 to 180.'],
    ['Latitude', { latitude: '4e1' }, 'Enter a latitude from -90 to 90.'],
  ])('when the %s is out of range, says so and sends nothing', async (label, values, message) => {
    await openAsOperator()

    fillIn(values)
    register()

    expect(screen.getByLabelText(label)).toHaveAccessibleDescription(message)
    expect(posts()).toHaveLength(0)
  })

  it.each([
    ['40.', 40],
    ['.5', 0.5],
    ['-.5', -0.5],
  ])('a latitude written as "%s" is a valid number and is sent as %s', async (text, number) => {
    const post = vi.fn(() => json(201, GLICINIAS))
    await openAsOperator({ [STORES]: post })

    fillIn({ latitude: text })
    register()

    await screen.findByTestId('registered-store')
    expect(JSON.parse(post.mock.calls[0][0].body).latitude).toBe(number)
  })

  it('a location on the edge of the valid range is sent', async () => {
    const post = vi.fn(() => json(201, { ...GLICINIAS, latitude: -90, longitude: 180 }))
    await openAsOperator({ [STORES]: post })

    fillIn({ latitude: '-90', longitude: '180' })
    register()

    await screen.findByTestId('registered-store')
    const body = JSON.parse(post.mock.calls[0][0].body)
    expect([body.latitude, body.longitude]).toEqual([-90, 180])
  })

  it('when the store is registered, a screen reader is told', async () => {
    await openAsOperator({ [STORES]: json(201, GLICINIAS) })

    fillIn()
    register()

    expect(await screen.findByRole('status')).toHaveTextContent('Store registered')
  })

  it('when the name is already in use, shows the reason the platform gives and keeps the form', async () => {
    await openAsOperator({ [STORES]: json(409, { detail: 'A store named "Aveiro Glicínias" already exists' }) })

    fillIn()
    register()

    expect(await screen.findByTestId('store-failure')).toHaveTextContent(
      'A store named "Aveiro Glicínias" already exists',
    )
    expect(screen.getByLabelText('Name')).toHaveValue('Aveiro Glicínias')
  })

  it('when the store cannot be registered for another reason, says to try again', async () => {
    await openAsOperator({ [STORES]: json(500, {}) })

    fillIn()
    register()

    expect(await screen.findByTestId('store-failure')).toHaveTextContent(
      'The store could not be registered. Try again.',
    )
  })
})
