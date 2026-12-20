import { useEffect, useId, useRef, useState } from 'react'
import { ApiError } from '../api/http'

interface DeleteProjectDialogProps {
  projectName: string
  /** Deletes the project. Must reject with an ApiError if that fails. */
  onConfirm: () => Promise<unknown>
  /** Called after a delete, a cancel or the Escape key. */
  onClose: () => void
}

export function DeleteProjectDialog({ projectName, onConfirm, onClose }: DeleteProjectDialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const id = useId()
  const [error, setError] = useState<string>()
  const [isDeleting, setIsDeleting] = useState(false)

  useEffect(() => {
    const dialog = dialogRef.current
    // Strict Mode runs effects twice, and the dialog is already open the second time.
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  async function confirm() {
    if (isDeleting) return

    setError(undefined)
    setIsDeleting(true)
    try {
      await onConfirm()
    } catch (error) {
      setIsDeleting(false)
      if (!(error instanceof ApiError)) throw error
      setError(error.message)
      return
    }
    // The dialog's close event calls onClose. The ref is null if the dialog is already gone.
    dialogRef.current?.close()
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby={`${id}-title`}
      aria-describedby={`${id}-warning`}
      // A running delete cannot be taken back, so the dialog stays open to show how it ends.
      // Chrome can close it on Escape despite onCancel; browsers without closedby need onCancel.
      closedby={isDeleting ? 'none' : 'closerequest'}
      onCancel={(event) => {
        if (isDeleting) event.preventDefault()
      }}
      onClose={onClose}
    >
      <h2 id={`${id}-title`}>Delete project</h2>
      <p id={`${id}-warning`}>
        The project “{projectName}” and all its tasks will be permanently deleted.
      </p>
      {error && <p role="alert">{error}</p>}
      {/* Cancel is first because the browser focuses the first button, and a stray Enter must not delete. */}
      <button type="button" disabled={isDeleting} onClick={() => dialogRef.current?.close()}>
        Cancel
      </button>
      <button type="button" onClick={() => void confirm()}>
        Delete
      </button>
    </dialog>
  )
}
