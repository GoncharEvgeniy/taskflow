import { onlineManager } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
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

// Keeps projects as the backend does: new ones go first, and edited ones keep their place.
function stubBackend(...projects: Project[]) {
  const fetchMock = vi.fn<typeof fetch>().mockImplementation((url, init) => {
    if (init?.method === 'DELETE') {
      projects = projects.filter(({ id }) => url !== `/api/v1/projects/${id}`)
      return Promise.resolve(new Response(null, { status: 204 }))
    }
    if (init?.method !== 'POST' && init?.method !== 'PUT') {
      return Promise.resolve(Response.json(projects))
    }
    const { name, description = null } = JSON.parse(init.body as string) as ProjectRequest
    if (init.method === 'PUT') {
      const index = projects.findIndex(({ id }) => url === `/api/v1/projects/${id}`)
      projects[index] = { ...projects[index], name, description }
      return Promise.resolve(Response.json(projects[index]))
    }
    const created = { id: 10, name, description, createdAt: '2026-12-21T10:00:00Z' }
    projects.unshift(created)
    return Promise.resolve(Response.json(created, { status: 201 }))
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

function problem(status: number, detail: string) {
  return Response.json(
    { title: 'Problem', status, detail },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

// What a proxy sends when it cannot reach the API. It says nothing about the project.
function proxyNotFound() {
  return new Response('<h1>Not Found</h1>', {
    status: 404,
    headers: { 'Content-Type': 'text/html' },
  })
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

  it('an unknown address leads to the project list instead of a blank page', async () => {
    stubBackend(website)
    openApp('/project')

    expect(await screen.findByRole('heading', { name: 'Website' })).toBeInTheDocument()
    expect(window.location.pathname).toBe('/projects')
  })

  it('AC-001-24: a failed create reloads the list, so a project saved meanwhile shows', async () => {
    const fetchMock = stubBackend(website)
    const user = userEvent.setup()
    openApp()
    await user.click(await screen.findByRole('button', { name: 'New project' }))
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Mobile')

    // Another tab has created it in the meantime.
    fetchMock
      .mockResolvedValueOnce(problem(409, 'Name is already in use.'))
      .mockResolvedValueOnce(Response.json([mobile, website]))
    await user.click(screen.getByRole('button', { name: 'Create' }))

    expect(await screen.findByRole('heading', { name: 'Mobile' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Mobile')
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

describe('ProjectsPage edit', () => {
  const office: Project = { ...website, id: 3, name: 'Office', description: 'Plants and desks' }

  async function openEditForm(name: string) {
    const user = userEvent.setup()
    openApp()
    await user.click(await screen.findByRole('button', { name: `Edit ${name}` }))
    return user
  }

  async function replaceText(user: ReturnType<typeof userEvent.setup>, field: string, text: string) {
    const input = screen.getByRole('textbox', { name: field })
    await user.clear(input)
    await user.type(input, text)
  }

  it('AC-001-11: each project has an edit button that names it and opens its values', async () => {
    stubBackend(mobile, website)
    await openEditForm('Website')

    expect(screen.getByRole('button', { name: 'Edit Mobile' })).toBeInTheDocument()
    expect(screen.getByRole('dialog', { name: 'Edit project' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Website')
    expect(screen.getByRole('textbox', { name: 'Description (optional)' })).toHaveValue(
      'Our public site',
    )
  })

  it('AC-001-11: a new name shows in the same position with the same description', async () => {
    stubBackend(mobile, website, office)
    const user = await openEditForm('Website')

    await replaceText(user, 'Name', 'Shop')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByRole('heading', { name: 'Shop' })).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(projectNames()).toEqual(['Mobile', 'Shop', 'Office'])
    expect(screen.getByText('Our public site')).toBeInTheDocument()
  })

  it('AC-001-25: a new description shows in the same position with the same name', async () => {
    stubBackend(mobile, website, office)
    const user = await openEditForm('Website')

    await replaceText(user, 'Description (optional)', 'Sells things')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByText('Sells things', { selector: 'li *' })).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.queryByText('Our public site')).not.toBeInTheDocument()
    expect(projectNames()).toEqual(['Mobile', 'Website', 'Office'])
  })

  it('AC-001-15: cancel leaves the list unchanged and sends nothing', async () => {
    const fetchMock = stubBackend(mobile, website)
    const user = await openEditForm('Website')

    await replaceText(user, 'Name', 'Shop')
    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(projectNames()).toEqual(['Mobile', 'Website'])
    expect(screen.getByText('Our public site')).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledOnce()
  })

  it('AC-001-21: a project that no longer exists gives a message and leaves the list', async () => {
    const fetchMock = stubBackend(mobile)
    fetchMock.mockResolvedValueOnce(Response.json([mobile, website]))
    const user = await openEditForm('Website')

    fetchMock.mockResolvedValueOnce(problem(404, 'This project no longer exists.'))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('This project no longer exists')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(projectNames()).toEqual(['Mobile'])
    // The button that had the focus is gone with its project.
    expect(screen.getByRole('button', { name: 'New project' })).toHaveFocus()

    // The message is about the last action, so the next one clears it.
    await user.click(screen.getByRole('button', { name: 'Edit Mobile' }))

    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('AC-001-24: an unexpected failure keeps the form open and the list unchanged', async () => {
    const fetchMock = stubBackend(mobile, website)
    const user = await openEditForm('Website')

    await replaceText(user, 'Name', 'Shop')
    fetchMock.mockResolvedValueOnce(problem(500, 'Something went wrong. Please try again.'))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong.')
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Shop')
    expect(screen.getByRole('heading', { name: 'Website' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Shop' })).not.toBeInTheDocument()
  })

  it('AC-001-24: a 404 that is not from the API keeps the form open with its text', async () => {
    const fetchMock = stubBackend(mobile, website)
    const user = await openEditForm('Website')

    await replaceText(user, 'Name', 'Shop')
    fetchMock.mockResolvedValueOnce(proxyNotFound())
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong.')
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Shop')
  })
})

describe('ProjectsPage delete', () => {
  const office: Project = { ...website, id: 3, name: 'Office', description: 'Plants and desks' }

  async function openDeleteDialog(name: string) {
    const user = userEvent.setup()
    openApp()
    await user.click(await screen.findByRole('button', { name: `Delete ${name}` }))
    return user
  }

  it('AC-001-16: each project has a delete button that names it and asks for confirmation', async () => {
    const fetchMock = stubBackend(mobile, website)
    await openDeleteDialog('Website')

    expect(screen.getByRole('button', { name: 'Delete Mobile' })).toBeInTheDocument()
    expect(screen.getByRole('dialog', { name: 'Delete project' })).toHaveAccessibleDescription(
      /“Website” and all its tasks/,
    )
    // Only the list was requested.
    expect(fetchMock).toHaveBeenCalledOnce()
  })

  it('AC-001-17: a confirmed delete removes only that project', async () => {
    const fetchMock = stubBackend(mobile, website, office)
    const user = await openDeleteDialog('Website')

    await user.click(screen.getByRole('button', { name: 'Delete' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(projectNames()).toEqual(['Mobile', 'Office'])
    expect(screen.getByText('Plants and desks')).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/projects/1', {
      method: 'DELETE',
      signal: expect.any(AbortSignal) as AbortSignal,
    })
    // The button that had the focus is gone with its project.
    expect(screen.getByRole('button', { name: 'New project' })).toHaveFocus()
  })

  it('AC-001-24: a failed delete reloads the list, in case only the answer was lost', async () => {
    const fetchMock = stubBackend(mobile, website)
    const user = await openDeleteDialog('Website')

    fetchMock
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(Response.json([mobile]))
    await user.click(screen.getByRole('button', { name: 'Delete' }))

    await waitFor(() =>
      expect(screen.queryByRole('heading', { name: 'Website' })).not.toBeInTheDocument(),
    )
    expect(screen.getByRole('alert')).toHaveTextContent('Something went wrong.')
  })

  it('AC-001-18: cancel changes nothing and sends nothing', async () => {
    const fetchMock = stubBackend(mobile, website)
    const user = await openDeleteDialog('Website')

    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(projectNames()).toEqual(['Mobile', 'Website'])
    expect(fetchMock).toHaveBeenCalledOnce()
  })

  it('AC-001-19: deleting the last project shows the prompt', async () => {
    stubBackend(website)
    const user = await openDeleteDialog('Website')

    await user.click(screen.getByRole('button', { name: 'Delete' }))

    expect(await screen.findByRole('button', { name: PROMPT })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Website' })).not.toBeInTheDocument()
  })

  it('AC-001-21: a project that no longer exists gives a message and leaves the list', async () => {
    const fetchMock = stubBackend(mobile)
    fetchMock.mockResolvedValueOnce(Response.json([mobile, website]))
    const user = await openDeleteDialog('Website')

    fetchMock.mockResolvedValueOnce(problem(404, 'This project no longer exists.'))
    await user.click(screen.getByRole('button', { name: 'Delete' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('This project no longer exists')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(projectNames()).toEqual(['Mobile'])
    expect(screen.getByRole('button', { name: 'New project' })).toHaveFocus()

    // The message is about the last action, so the next one clears it.
    await user.click(screen.getByRole('button', { name: 'Delete Mobile' }))

    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('AC-001-24: an unexpected failure keeps the dialog open and the list unchanged', async () => {
    const fetchMock = stubBackend(mobile, website)
    const user = await openDeleteDialog('Website')

    fetchMock.mockResolvedValueOnce(problem(500, 'Something went wrong. Please try again.'))
    await user.click(screen.getByRole('button', { name: 'Delete' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong.')
    expect(screen.getByRole('dialog', { name: 'Delete project' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Website' })).toBeInTheDocument()
  })

  it('AC-001-24: a 404 that is not from the API keeps the dialog open', async () => {
    const fetchMock = stubBackend(mobile, website)
    const user = await openDeleteDialog('Website')

    fetchMock.mockResolvedValueOnce(proxyNotFound())
    await user.click(screen.getByRole('button', { name: 'Delete' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong.')
    expect(screen.getByRole('dialog', { name: 'Delete project' })).toBeInTheDocument()
  })
})
