import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/http'
import { ProjectForm } from './ProjectForm'

type FormProps = Parameters<typeof ProjectForm>[0]
type OnSubmit = FormProps['onSubmit']

const NAME_REQUIRED = 'Name is required'
const NAME_TOO_LONG = 'Name must be at most 100 characters'
const DESCRIPTION_TOO_LONG = 'Description must be at most 1,000 characters'
const UNSUPPORTED_CHARACTER = 'Contains an unsupported character'

const nameField = () => screen.getByRole('textbox', { name: 'Name' })
const descriptionField = () => screen.getByRole('textbox', { name: 'Description (optional)' })

function openForm(
  onSubmit = vi.fn<OnSubmit>().mockResolvedValue(undefined),
  project?: FormProps['project'],
) {
  const user = userEvent.setup()
  const onClose = vi.fn<() => void>()
  render(<ProjectForm project={project} onSubmit={onSubmit} onClose={onClose} />)

  // Pasting is fast for long text, and would be cut short if a field had a maxlength.
  async function fillIn(field: HTMLElement, text: string) {
    await user.clear(field)
    if (text) await user.paste(text)
  }
  const submit = () =>
    user.click(screen.getByRole('button', { name: project ? 'Save' : 'Create' }))

  return { user, onSubmit, onClose, fillIn, submit }
}

describe('ProjectForm for create', () => {
  it('AC-001-03: a name and description are sent and the form closes', async () => {
    const { onSubmit, onClose, fillIn, submit } = openForm()
    expect(screen.getByRole('dialog', { name: 'Create project' })).toBeInTheDocument()

    await fillIn(nameField(), 'Website')
    await fillIn(descriptionField(), ' First line\nSecond line ')
    await submit()

    expect(onSubmit).toHaveBeenCalledExactlyOnceWith({
      name: 'Website',
      description: ' First line\nSecond line ',
    })
    expect(onClose).toHaveBeenCalledOnce()
  })

  it.each([
    ['missing', ''],
    ['blank', ' \n\u00a0'],
  ])('AC-001-04: a %s description is sent as none', async (_case, description) => {
    const { onSubmit, fillIn, submit } = openForm()

    await fillIn(nameField(), 'Website')
    await fillIn(descriptionField(), description)
    await submit()

    expect(onSubmit).toHaveBeenCalledExactlyOnceWith({ name: 'Website', description: null })
  })

  it.each([
    ['AC-001-05: an empty name', '', NAME_REQUIRED],
    ['AC-001-05: a name of only spaces', '   ', NAME_REQUIRED],
    ['AC-001-05: a name of only non-breaking spaces and tabs', '\u00a0\t\u00a0', NAME_REQUIRED],
    ['AC-001-07: a name of 101 characters', 'a'.repeat(101), NAME_TOO_LONG],
    ['AC-001-07: a name of 101 emoji', '😀'.repeat(101), NAME_TOO_LONG],
    ['a name with a NUL character', 'a\0b', UNSUPPORTED_CHARACTER],
    ['a name with half an emoji', 'a\ud83d', UNSUPPORTED_CHARACTER],
    ['AC-001-05: a name of only zero-width characters', '\u200b\ufeff\u2060', NAME_REQUIRED],
    ['AC-001-05: a name of only invisible formatting characters', '\u200d \u200e', NAME_REQUIRED],
  ])('%s is rejected', async (_case, name, message) => {
    const { onSubmit, onClose, fillIn, submit } = openForm()

    await fillIn(nameField(), name)
    await submit()

    expect(nameField()).toBeInvalid()
    expect(nameField()).toHaveAccessibleDescription(message)
    expect(descriptionField()).toBeValid()
    expect(onSubmit).not.toHaveBeenCalled()
    expect(onClose).not.toHaveBeenCalled()
  })

  it.each([
    ['AC-001-06: a name of 1 character', 'a', 'a'],
    ['AC-001-06: a name of 100 characters', 'a'.repeat(100), 'a'.repeat(100)],
    ['AC-001-06: a name of 100 emoji', '😀'.repeat(100), '😀'.repeat(100)],
    ['AC-001-08: a name in non-breaking spaces and tabs', '\u00a0\t My site \t\u00a0', 'My site'],
    ['AC-001-08: a name in zero-width spaces', '\u200bMy site\ufeff\u2060', 'My site'],
    // Emoji can be built with invisible characters, which must stay.
    ['a name ending in a flag made of tag characters', 'Team \u{1F3F4}\u{E0067}\u{E0062}\u{E007F}', 'Team \u{1F3F4}\u{E0067}\u{E0062}\u{E007F}'],
    ['a name with a joined emoji', '\u{1F468}\u200d\u{1F469} home', '\u{1F468}\u200d\u{1F469} home'],
  ])('%s is sent', async (_case, typed, sent) => {
    const { onSubmit, fillIn, submit } = openForm()

    await fillIn(nameField(), typed)
    await submit()

    expect(onSubmit).toHaveBeenCalledExactlyOnceWith({ name: sent, description: null })
  })

  it('AC-001-08: a taken name shows the error beside the name until the next submit', async () => {
    const taken = new ApiError('Name is already in use.', 409, [
      { field: 'name', message: 'Name is already in use' },
    ])
    const { onSubmit, onClose, fillIn, submit } = openForm(
      vi.fn<OnSubmit>().mockRejectedValueOnce(taken).mockResolvedValue(undefined),
    )

    await fillIn(nameField(), 'Website')
    await submit()

    expect(nameField()).toBeInvalid()
    expect(nameField()).toHaveAccessibleDescription('Name is already in use')
    expect(nameField()).toHaveValue('Website')
    // Only the field's message is announced, with no second one for the whole form.
    expect(screen.getByRole('alert')).toHaveTextContent(/^Name is already in use$/)
    expect(onClose).not.toHaveBeenCalled()

    await fillIn(nameField(), 'Mobile')
    await submit()

    // The form is closed now, so its fields no longer have a role.
    expect(screen.getByLabelText('Name')).toBeValid()
    expect(onSubmit).toHaveBeenLastCalledWith({ name: 'Mobile', description: null })
    expect(onClose).toHaveBeenCalledOnce()
  })

  it.each([
    ['AC-001-09: a description of 1,001 characters', 'a'.repeat(1001), DESCRIPTION_TOO_LONG],
    ['a description with a NUL character', 'a\0b', UNSUPPORTED_CHARACTER],
  ])('%s is rejected', async (_case, description, message) => {
    const { onSubmit, fillIn, submit } = openForm()

    await fillIn(nameField(), 'Website')
    await fillIn(descriptionField(), description)
    await submit()

    expect(descriptionField()).toBeInvalid()
    expect(descriptionField()).toHaveAccessibleDescription(message)
    expect(nameField()).toBeValid()
    expect(onSubmit).not.toHaveBeenCalled()
  })

  it('FR-011: a name error is announced, also when Enter was pressed in the field', async () => {
    const { user } = openForm()

    // The focus stays in the field, so only a live region tells a screen reader what happened.
    await user.type(nameField(), '{Enter}')

    expect(screen.getByRole('alert')).toHaveTextContent(NAME_REQUIRED)
  })

  it('FR-011: a description error is announced', async () => {
    const { fillIn, submit } = openForm()

    await fillIn(nameField(), 'Website')
    await fillIn(descriptionField(), 'a'.repeat(1001))
    await submit()

    expect(screen.getByRole('alert')).toHaveTextContent(DESCRIPTION_TOO_LONG)
  })

  it('AC-001-24: the text cannot be changed while the save is running, so no typing is lost', async () => {
    let fail!: (error: ApiError) => void
    const { user, fillIn, submit } = openForm(
      vi.fn<OnSubmit>().mockReturnValue(
        new Promise((_resolve, reject) => {
          fail = reject
        }),
      ),
    )

    await fillIn(nameField(), 'Website')
    await fillIn(descriptionField(), 'Our site')
    await submit()
    await user.type(nameField(), ' 2')
    await user.type(descriptionField(), ' and more')

    expect(nameField()).toHaveValue('Website')
    expect(descriptionField()).toHaveValue('Our site')

    fail(new ApiError('Something went wrong. Please try again.', 500))
    await screen.findByRole('alert')
    await user.type(nameField(), ' 2')

    expect(nameField()).toHaveValue('Website 2')
  })

  it('AC-001-09: a description of 1,000 emoji is sent', async () => {
    const { onSubmit, fillIn, submit } = openForm()
    const description = '😀'.repeat(1000)

    await fillIn(nameField(), 'Website')
    await fillIn(descriptionField(), description)
    await submit()

    expect(onSubmit).toHaveBeenCalledExactlyOnceWith({ name: 'Website', description })
  })

  it('AC-001-24: an unexpected failure shows a message, keeps the text and allows another try', async () => {
    const message = 'Something went wrong. Please try again.'
    const { onSubmit, onClose, fillIn, submit } = openForm(
      vi.fn<OnSubmit>().mockRejectedValueOnce(new ApiError(message, 500)).mockResolvedValue(undefined),
    )

    await fillIn(nameField(), 'Website')
    await fillIn(descriptionField(), 'Our site')
    await submit()

    expect(screen.getByRole('alert')).toHaveTextContent(message)
    expect(nameField()).toHaveValue('Website')
    expect(descriptionField()).toHaveValue('Our site')
    expect(onClose).not.toHaveBeenCalled()

    await submit()

    expect(onSubmit).toHaveBeenCalledTimes(2)
    expect(onClose).toHaveBeenCalledOnce()
  })

  it('AC-001-03: submitting again while the first request is running sends only one', async () => {
    const { user, onSubmit, fillIn, submit } = openForm(
      vi.fn<OnSubmit>().mockReturnValue(new Promise(() => {})),
    )

    await fillIn(nameField(), 'Website')
    await submit()
    await submit()
    await user.type(nameField(), '{Enter}')

    expect(onSubmit).toHaveBeenCalledOnce()
  })

  it('AC-001-24: cancel and Escape wait while the save is running, so a failure keeps the text', async () => {
    let fail!: (error: ApiError) => void
    const { user, onClose, fillIn, submit } = openForm(
      vi.fn<OnSubmit>().mockReturnValue(
        new Promise((_resolve, reject) => {
          fail = reject
        }),
      ),
    )
    const dialog = screen.getByRole<HTMLDialogElement>('dialog')
    const cancel = screen.getByRole('button', { name: 'Cancel' })
    expect(dialog).toHaveAttribute('closedby', 'closerequest')

    await fillIn(nameField(), 'Website')
    await submit()
    await user.click(cancel)

    expect(cancel).toBeDisabled()
    expect(dialog).toHaveAttribute('closedby', 'none')
    // Browsers without closedby still send cancel for Escape.
    expect(fireEvent(dialog, new Event('cancel', { cancelable: true }))).toBe(false)
    expect(onClose).not.toHaveBeenCalled()

    fail(new ApiError('Something went wrong. Please try again.', 500))

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong.')
    expect(nameField()).toHaveValue('Website')
    expect(dialog).toHaveAttribute('closedby', 'closerequest')
    await user.click(cancel)
    expect(onClose).toHaveBeenCalledOnce()
  })

  it('cancel closes the form and sends nothing', async () => {
    const { user, onSubmit, onClose, fillIn } = openForm()

    await fillIn(nameField(), 'Website')
    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(onClose).toHaveBeenCalledOnce()
    expect(onSubmit).not.toHaveBeenCalled()
  })
})

describe('ProjectForm for edit', () => {
  const website = { name: 'Website', description: 'First line\nSecond line' }
  const openEditForm = (onSubmit?: Parameters<typeof openForm>[0]) => openForm(onSubmit, website)

  it('AC-001-15: it opens with the current values, and cancel sends nothing', async () => {
    const { user, onSubmit, onClose, fillIn } = openEditForm()

    expect(screen.getByRole('dialog', { name: 'Edit project' })).toBeInTheDocument()
    expect(nameField()).toHaveValue('Website')
    expect(descriptionField()).toHaveValue('First line\nSecond line')

    await fillIn(nameField(), 'Shop')
    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(onClose).toHaveBeenCalledOnce()
    expect(onSubmit).not.toHaveBeenCalled()
  })

  it('AC-001-15: a project without a description opens with an empty field', () => {
    openForm(undefined, { name: 'Website', description: null })

    expect(screen.getByRole('dialog', { name: 'Edit project' })).toBeInTheDocument()
    expect(descriptionField()).toHaveValue('')
  })

  it('AC-001-11: a new name is sent with the unchanged description, and the form closes', async () => {
    const { onSubmit, onClose, fillIn, submit } = openEditForm()

    await fillIn(nameField(), 'Shop')
    await submit()

    expect(onSubmit).toHaveBeenCalledExactlyOnceWith({ ...website, name: 'Shop' })
    expect(onClose).toHaveBeenCalledOnce()
  })

  it.each([
    ['an empty name', '', NAME_REQUIRED],
    ['a name of only spaces', '   ', NAME_REQUIRED],
    ['a name of 101 characters', 'a'.repeat(101), NAME_TOO_LONG],
  ])('AC-001-12: %s is rejected', async (_case, name, message) => {
    const { onSubmit, onClose, fillIn, submit } = openEditForm()

    await fillIn(nameField(), name)
    await submit()

    expect(nameField()).toBeInvalid()
    expect(nameField()).toHaveAccessibleDescription(message)
    expect(onSubmit).not.toHaveBeenCalled()
    expect(onClose).not.toHaveBeenCalled()
  })

  it('AC-001-13: a taken name shows the error beside the name', async () => {
    const taken = new ApiError('Name is already in use.', 409, [
      { field: 'name', message: 'Name is already in use' },
    ])
    const { onClose, fillIn, submit } = openEditForm(vi.fn<OnSubmit>().mockRejectedValue(taken))

    await fillIn(nameField(), 'mobile')
    await submit()

    expect(nameField()).toBeInvalid()
    expect(nameField()).toHaveAccessibleDescription('Name is already in use')
    expect(nameField()).toHaveValue('mobile')
    expect(onClose).not.toHaveBeenCalled()
  })

  it('AC-001-26: a cleared description is sent as none', async () => {
    const { onSubmit, fillIn, submit } = openEditForm()

    await fillIn(descriptionField(), '')
    await submit()

    expect(onSubmit).toHaveBeenCalledExactlyOnceWith({ name: 'Website', description: null })
  })

  it('AC-001-27: a description of 1,001 characters is rejected', async () => {
    const { onSubmit, onClose, fillIn, submit } = openEditForm()

    await fillIn(descriptionField(), 'a'.repeat(1001))
    await submit()

    expect(descriptionField()).toBeInvalid()
    expect(descriptionField()).toHaveAccessibleDescription(DESCRIPTION_TOO_LONG)
    expect(onSubmit).not.toHaveBeenCalled()
    expect(onClose).not.toHaveBeenCalled()
  })

  it('AC-001-24: an unexpected failure shows a message and keeps the text', async () => {
    const message = 'Something went wrong. Please try again.'
    const { onClose, fillIn, submit } = openEditForm(
      vi.fn<OnSubmit>().mockRejectedValue(new ApiError(message, 500)),
    )

    await fillIn(nameField(), 'Shop')
    await fillIn(descriptionField(), 'Sells things')
    await submit()

    expect(screen.getByRole('alert')).toHaveTextContent(message)
    expect(nameField()).toHaveValue('Shop')
    expect(descriptionField()).toHaveValue('Sells things')
    expect(onClose).not.toHaveBeenCalled()
  })
})
