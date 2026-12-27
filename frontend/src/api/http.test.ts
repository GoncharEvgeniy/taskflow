import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, request, setLogin } from './http'

const GENERAL_MESSAGE = 'Something went wrong. Please try again.'

function stubFetch(response: Response) {
  const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(response)
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

function problemResponse(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  })
}

async function requestError() {
  const error: unknown = await request('GET', '/api/v1/projects').catch((e: unknown) => e)
  expect(error).toBeInstanceOf(ApiError)
  return error as ApiError
}

afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  setLogin(undefined)
})

describe('request', () => {
  it('returns a JSON response', async () => {
    const fetchMock = stubFetch(Response.json([{ id: 1 }]))

    await expect(request('GET', '/api/v1/projects')).resolves.toEqual([{ id: 1 }])
    expect(fetchMock).toHaveBeenCalledExactlyOnceWith('/api/v1/projects', {
      method: 'GET',
      signal: expect.any(AbortSignal) as AbortSignal,
    })
  })

  it('sends a body as JSON', async () => {
    const fetchMock = stubFetch(Response.json({ id: 1 }, { status: 201 }))

    await request('POST', '/api/v1/projects', { name: 'Website' })

    expect(fetchMock).toHaveBeenCalledExactlyOnceWith('/api/v1/projects', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{"name":"Website"}',
      signal: expect.any(AbortSignal) as AbortSignal,
    })
  })

  it('returns undefined for an empty 204 response', async () => {
    stubFetch(new Response(null, { status: 204 }))

    await expect(request('DELETE', '/api/v1/projects/1')).resolves.toBeUndefined()
  })

  it('AC-001-24: a problem response becomes an ApiError with status, message and field errors', async () => {
    const errors = [{ field: 'name', message: 'Name is already in use' }]
    stubFetch(
      problemResponse(409, { title: 'Conflict', status: 409, detail: 'Name is already in use.', errors }),
    )

    const error = await requestError()

    expect(error.status).toBe(409)
    expect(error.message).toBe('Name is already in use.')
    expect(error.fieldErrors).toEqual(errors)
  })

  it('AC-001-24: a problem without field errors gives an empty list', async () => {
    stubFetch(
      problemResponse(404, { title: 'Not Found', status: 404, detail: 'This project no longer exists.' }),
    )

    const error = await requestError()

    expect(error.status).toBe(404)
    expect(error.message).toBe('This project no longer exists.')
    expect(error.fieldErrors).toEqual([])
  })

  it('AC-001-23: a network failure becomes an ApiError with a general message and no status', async () => {
    const cause = new TypeError('Failed to fetch')
    vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockRejectedValue(cause))

    const error = await requestError()

    expect(error.status).toBeUndefined()
    expect(error.message).toBe(GENERAL_MESSAGE)
    expect(error.fieldErrors).toEqual([])
    expect(error.cause).toBe(cause)
  })

  it('AC-001-24: a request without an answer is given up after 10 seconds', async () => {
    const controller = new AbortController()
    const timeout = vi.spyOn(AbortSignal, 'timeout').mockReturnValue(controller.signal)
    const fetchMock = vi.fn<typeof fetch>().mockImplementation(
      (_url, init) =>
        new Promise((_resolve, reject) => {
          init?.signal?.addEventListener('abort', () => reject(new DOMException('', 'TimeoutError')))
        }),
    )
    vi.stubGlobal('fetch', fetchMock)

    const result = requestError()
    expect(timeout).toHaveBeenCalledExactlyOnceWith(10_000)
    await vi.waitFor(() => expect(fetchMock).toHaveBeenCalled())
    controller.abort()

    expect((await result).message).toBe(GENERAL_MESSAGE)
  })

  it('AC-004-06: every request carries the token that is current at that moment', async () => {
    const fetchMock = stubFetch(new Response(null, { status: 204 }))
    let token = 'first'
    setLogin({ accessToken: () => Promise.resolve(token), onRefused: () => {} })

    await request('GET', '/api/v1/projects')
    token = 'renewed'
    await request('PUT', '/api/v1/projects/1', { name: 'Website' })

    expect(fetchMock.mock.calls.map(([, init]) => init?.headers)).toEqual([
      { Authorization: 'Bearer first' },
      { Authorization: 'Bearer renewed', 'Content-Type': 'application/json' },
    ])
  })

  it('AC-004-10: a request without a login carries no token', async () => {
    const fetchMock = stubFetch(Response.json([]))
    setLogin({ accessToken: () => Promise.resolve(undefined), onRefused: () => {} })

    await request('GET', '/api/v1/projects')

    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).has('Authorization')).toBe(false)
  })

  it('AC-004-22: a token that cannot be renewed gives the general message, and nothing is sent', async () => {
    const fetchMock = stubFetch(Response.json([]))
    setLogin({ accessToken: () => Promise.reject(new TypeError('Failed to fetch')), onRefused: () => {} })

    const error = await requestError()

    expect(error.message).toBe(GENERAL_MESSAGE)
    expect(error.status).toBeUndefined()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it.each([
    ['AC-004-16: a 401 is reported to the login code', 401, 1],
    ['AC-004-22: a 500 is not reported to the login code', 500, 0],
  ])('%s, and still becomes an ApiError', async (_name, status, times) => {
    stubFetch(problemResponse(status, { title: '', status, detail: 'The detail.' }))
    const onRefused = vi.fn()
    setLogin({ accessToken: () => Promise.resolve('token'), onRefused })

    const error = await requestError()

    expect(onRefused).toHaveBeenCalledTimes(times)
    expect(error.status).toBe(status)
    expect(error.message).toBe('The detail.')
  })

  it('AC-001-24: the 10 seconds include the time to get the token', async () => {
    const timeout = vi.spyOn(AbortSignal, 'timeout')
    stubFetch(Response.json([]))
    const accessToken = vi.fn(() => Promise.resolve('token'))
    setLogin({ accessToken, onRefused: () => {} })

    await request('GET', '/api/v1/projects')

    expect(timeout).toHaveBeenCalledBefore(accessToken)
  })

  it('AC-001-24: a token that never comes does not keep the request waiting for more than 10 seconds', async () => {
    const controller = new AbortController()
    vi.spyOn(AbortSignal, 'timeout').mockReturnValue(controller.signal)
    const fetchMock = stubFetch(Response.json([]))
    setLogin({ accessToken: () => new Promise(() => {}), onRefused: () => {} })

    const result = requestError()
    controller.abort()

    expect((await result).message).toBe(GENERAL_MESSAGE)
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it.each([
    ['an HTML error page', 502, 'text/html', '<h1>Bad Gateway</h1>'],
    ['a 404 page from a proxy', 404, 'text/html', '<h1>Not Found</h1>'],
    ['a malformed problem', 500, 'application/problem+json', '{"title":'],
    ['a successful response that is not JSON', 200, 'text/html', '<!doctype html>'],
  ])(
    'AC-001-23, AC-001-24: %s becomes an ApiError with a general message and no status',
    async (_name, status, contentType, body) => {
      stubFetch(new Response(body, { status, headers: { 'Content-Type': contentType } }))

      const error = await requestError()

      expect(error.status).toBeUndefined()
      expect(error.message).toBe(GENERAL_MESSAGE)
      expect(error.fieldErrors).toEqual([])
    },
  )
})
