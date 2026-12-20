import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, request } from './http'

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
    controller.abort()

    expect((await result).message).toBe(GENERAL_MESSAGE)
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
