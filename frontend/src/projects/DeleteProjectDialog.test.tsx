import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/http'
import { DeleteProjectDialog } from './DeleteProjectDialog'

type OnConfirm = Parameters<typeof DeleteProjectDialog>[0]['onConfirm']

function openDialog(onConfirm = vi.fn<OnConfirm>().mockResolvedValue(undefined)) {
  const user = userEvent.setup()
  const onClose = vi.fn<() => void>()
  render(<DeleteProjectDialog projectName="Website" onConfirm={onConfirm} onClose={onClose} />)
  const confirm = () => user.click(screen.getByRole('button', { name: 'Delete' }))

  return { user, onConfirm, onClose, confirm }
}

describe('DeleteProjectDialog', () => {
  it('AC-001-16: it names the project, warns about its tasks and deletes nothing on opening', () => {
    const { onConfirm, onClose } = openDialog()

    expect(screen.getByRole('dialog', { name: 'Delete project' })).toHaveAccessibleDescription(
      'The project “Website” and all its tasks will be permanently deleted.',
    )
    expect(onConfirm).not.toHaveBeenCalled()
    expect(onClose).not.toHaveBeenCalled()
  })

  it('AC-001-16: Cancel comes first, so it gets the focus when the browser opens the dialog', () => {
    openDialog()

    expect(screen.getAllByRole('button').map((button) => button.textContent)).toEqual([
      'Cancel',
      'Delete',
    ])
  })

  it('AC-001-17: confirm deletes the project and closes the dialog', async () => {
    const { onConfirm, onClose, confirm } = openDialog()

    await confirm()

    expect(onConfirm).toHaveBeenCalledOnce()
    expect(onClose).toHaveBeenCalledOnce()
  })

  it('AC-001-17: clicking confirm twice deletes once, and the dialog waits for the result', async () => {
    const { onConfirm, onClose, confirm } = openDialog(
      vi.fn<OnConfirm>().mockReturnValue(new Promise(() => {})),
    )

    await confirm()
    await confirm()

    expect(onConfirm).toHaveBeenCalledOnce()
    expect(onClose).not.toHaveBeenCalled()
  })

  it('AC-001-18, AC-001-24: cancel and Escape wait while the delete is running', async () => {
    let fail!: (error: ApiError) => void
    const { user, onClose, confirm } = openDialog(
      vi.fn<OnConfirm>().mockReturnValue(
        new Promise((_resolve, reject) => {
          fail = reject
        }),
      ),
    )
    const dialog = screen.getByRole<HTMLDialogElement>('dialog')
    const cancel = screen.getByRole('button', { name: 'Cancel' })
    expect(dialog).toHaveAttribute('closedby', 'closerequest')

    await confirm()
    await user.click(cancel)

    expect(cancel).toBeDisabled()
    expect(dialog).toHaveAttribute('closedby', 'none')
    // Browsers without closedby still send cancel for Escape.
    expect(fireEvent(dialog, new Event('cancel', { cancelable: true }))).toBe(false)
    expect(onClose).not.toHaveBeenCalled()

    fail(new ApiError('Something went wrong. Please try again.', 500))

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong.')
    expect(dialog).toHaveAttribute('closedby', 'closerequest')
    await user.click(cancel)
    expect(onClose).toHaveBeenCalledOnce()
  })

  it('AC-001-18: cancel closes the dialog and deletes nothing', async () => {
    const { user, onConfirm, onClose } = openDialog()

    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(onClose).toHaveBeenCalledOnce()
    expect(onConfirm).not.toHaveBeenCalled()
  })

  it('AC-001-18: Escape closes the dialog and deletes nothing', () => {
    const { onConfirm, onClose } = openDialog()
    const dialog = screen.getByRole<HTMLDialogElement>('dialog')

    // The test dialog ignores the key, so do what a browser does: send cancel, then close.
    if (fireEvent(dialog, new Event('cancel', { cancelable: true }))) dialog.close()

    expect(onClose).toHaveBeenCalledOnce()
    expect(onConfirm).not.toHaveBeenCalled()
  })

  it('AC-001-24: a failure shows a message, keeps the dialog open and allows another try', async () => {
    const message = 'Something went wrong. Please try again.'
    const { onConfirm, onClose, confirm } = openDialog(
      vi
        .fn<OnConfirm>()
        .mockRejectedValueOnce(new ApiError(message, 500))
        .mockReturnValue(new Promise(() => {})),
    )

    await confirm()

    expect(screen.getByRole('alert')).toHaveTextContent(message)
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    expect(onClose).not.toHaveBeenCalled()

    await confirm()

    expect(onConfirm).toHaveBeenCalledTimes(2)
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })
})
