import { onlineManager } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import type { components } from '../api/types'

type Project = components['schemas']['ProjectResponse']
type ProjectRequest = components['schemas']['ProjectRequest']

const PROMPT = 'Create your first project'

const website: Project = {
  id: 1,
  name: 'Website',
  description: 'Our public site',
  createdAt: '2026-12-19T10:00:00Z',
}
const mobile: Project = {
  id: 2,
  name: 'Mobile',
  description: null,
  createdAt: '2026-12-20T10:00:00Z',
}

// Keeps projects as the backend does: new ones go first.
function stubBackend(...projects: Project[]) {
  const fetchMock = vi.fn<typeof fetch>().mockImplementation((_url, init) => {
    if (init?.method !== 'POST') return Promise.resolve(Response.json(projects))
    const { name, description = null } = JSON.parse(init.body as string) as ProjectRequest
    const created = { id: 10, name, description, createdAt: '2026-12-21T10:00:00Z' }
    projects.unshift(created)
    return Promise.resolve(Response.json(created, { status: 201 }))
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

function openApp(path = '/projects') {
  window.history.replaceState(null, '', path)
  return render(<App />)
}

const promptButton = () => screen.queryByRole('button', { name: PROMPT })
const projectNames = () =>
  screen.getAllByRole('heading', { level: 2 }).map((heading) => heading.textContent)

beforeEach(() => {
  // jsdom has no ResizeObserver, which ProjectDescription uses.
  vi.stubGlobal(
    'ResizeObserver',
    class {
      observe() {}
      disconnect() {}
    },
  )
})

afterEach(() => {
  vi.unstubAllGlobals()
  onlineManager.setOnline(true)
})

describe('ProjectsPage', () => {
  it('AC-001-01: opening / leads to the project list at /projects', async () => {
    stubBackend(website)
    openApp('/')

    expect(await screen.findByRole('heading', { name: 'Website' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/projects')
  })

  it('AC-001-01: an empty list shows a prompt that opens the create form', async () => {
    stubBackend()
    const user = userEvent.setup()
    openApp()

    await user.click(await screen.findByRole('button', { name: PROMPT }))

    expect(screen.getByRole('dialog', { name: 'Create project' })).toBeInTheDocument()
  })

  it('AC-001-32: a loading message shows until the list arrives, without the prompt', async () => {
    let respond!: (response: Response) => void
    const response = new Promise<Response>((resolve) => {
      respond = resolve
    })
    vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockReturnValue(response))
    openApp()

    expect(screen.getByText('Loading projects…')).toBeInTheDocument()
    expect(promptButton()).not.toBeInTheDocument()

    respond(Response.json([]))

    expect(await screen.findByRole('button', { name: PROMPT })).toBeInTheDocument()
    expect(screen.queryByText('Loading projects…')).not.toBeInTheDocument()
  })

  it('AC-001-02: projects show in the order received, without the prompt', async () => {
    // Not sorted by id, name or date, so sorting in the page would be noticed.
    stubBackend(mobile, { ...website, id: 3 }, { ...mobile, id: 1, name: 'Office' })
    openApp()

    expect(await screen.findAllByRole('listitem')).toHaveLength(3)
    expect(projectNames()).toEqual(['Mobile', 'Website', 'Office'])
    expect(screen.getByText('Our public site')).toBeInTheDocument()
    expect(promptButton()).not.toBeInTheDocument()
  })

  it('AC-001-03, AC-001-10: a created project appears first and is still there after a reload', async () => {
    stubBackend(website)
    const user = userEvent.setup()
    const { unmount } = openApp()

    await user.click(await screen.findByRole('button', { name: 'New project' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Shop')
    await user.type(screen.getByRole('textbox', { name: 'Description (optional)' }), 'Sells things')
    await user.click(screen.getByRole('button', { name: 'Create' }))

    expect(await screen.findByRole('heading', { name: 'Shop' })).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(projectNames()).toEqual(['Shop', 'Website'])
    expect(screen.getByText('Sells things')).toBeInTheDocument()

    unmount()
    openApp()

    expect(await screen.findByRole('heading', { name: 'Shop' })).toBeInTheDocument()
    expect(projectNames()).toEqual(['Shop', 'Website'])
    expect(screen.getByText('Sells things')).toBeInTheDocument()
  })

  it('AC-001-23: a failed load shows an error and a working retry button, not the prompt', async () => {
    const fetchMock = stubBackend(website)
    fetchMock.mockRejectedValueOnce(new TypeError('Failed to fetch'))
    const user = userEvent.setup()
    openApp()

    expect(await screen.findByRole('alert')).toHaveTextContent('Projects could not be loaded.')
    expect(promptButton()).not.toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledOnce()

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByRole('heading', { name: 'Website' })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('AC-001-23: an offline browser gets the error instead of loading forever', async () => {
    vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockRejectedValue(new TypeError('Failed to fetch')))
    onlineManager.setOnline(false)
    openApp()

    expect(await screen.findByRole('alert')).toBeInTheDocument()
  })

  it('AC-001-23: an empty list that fails to refresh shows the error, not the prompt', async () => {
    const fetchMock = stubBackend()
    const user = userEvent.setup()
    openApp()
    await user.click(await screen.findByRole('button', { name: PROMPT }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Shop')

    // The project is created, but loading the list again fails.
    fetchMock
      .mockResolvedValueOnce(Response.json(website, { status: 201 }))
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
    await user.click(screen.getByRole('button', { name: 'Create' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Projects could not be loaded.')
    expect(promptButton()).not.toBeInTheDocument()
  })
})
