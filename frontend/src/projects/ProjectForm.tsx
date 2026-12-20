import { useEffect, useId, useRef, useState } from 'react'
import { ApiError } from '../api/http'
import type { components } from '../api/types'

type ProjectRequest = components['schemas']['ProjectRequest']

interface FormErrors {
  name?: string
  description?: string
  /** A failure that does not belong to a field. */
  form?: string
}

// The same rules as the backend's ProjectRequest. trim() differs from this set of whitespace. The zero-width space,
// word joiner and byte order mark count too, because at either end of a text they show nothing.
// The lookbehind tries each run of whitespace only once, so a very long run inside the text stays fast.
const OUTER_WHITESPACE =
  /^[\t-\r\p{Z}\u200B\u2060\uFEFF]+|(?<![\t-\r\p{Z}\u200B\u2060\uFEFF])[\t-\r\p{Z}\u200B\u2060\uFEFF]+$/gu
// A name of only these would look empty. Inside other text they stay, because emoji and some scripts need them.
const INVISIBLE_ONLY = /^[\t-\r\p{Z}\p{Cf}]*$/u
// NUL, or half of an emoji (a lone surrogate)
const UNSUPPORTED_CHARACTER = /[\0\p{Cs}]/u

function trim(text: string) {
  return text.replace(OUTER_WHITESPACE, '')
}

function checkText(label: string, text: string, maxLength: number) {
  // Spreading counts code points, as the backend does; .length counts most emoji as two.
  if ([...text].length > maxLength) {
    return `${label} must be at most ${maxLength.toLocaleString('en-US')} characters`
  }
  if (UNSUPPORTED_CHARACTER.test(text)) return 'Contains an unsupported character'
}

function validate({ name, description }: ProjectRequest): FormErrors {
  return {
    name: name === '' ? 'Name is required' : checkText('Name', name, 100),
    description: checkText('Description', description ?? '', 1000),
  }
}

function toFormErrors({ message, fieldErrors }: ApiError): FormErrors {
  const name = fieldErrors.find(({ field }) => field === 'name')?.message
  const description = fieldErrors.find(({ field }) => field === 'description')?.message
  return name || description ? { name, description } : { form: message }
}

interface ProjectFormProps {
  /** The project to edit. Without one, the form creates a project. */
  project?: ProjectRequest
  /** Saves the project. Must reject with an ApiError if that fails. */
  onSubmit: (project: ProjectRequest) => Promise<unknown>
  /** Called after a save, a cancel or the Escape key. */
  onClose: () => void
}

export function ProjectForm({ project, onSubmit, onClose }: ProjectFormProps) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const id = useId()
  const [name, setName] = useState(project?.name ?? '')
  const [description, setDescription] = useState(project?.description ?? '')
  const [errors, setErrors] = useState<FormErrors>({})
  const [isSaving, setIsSaving] = useState(false)

  useEffect(() => {
    const dialog = dialogRef.current
    // Strict Mode runs effects twice, and the dialog is already open the second time.
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  async function save() {
    if (isSaving) return

    const trimmedName = trim(name)
    const cleaned = {
      name: INVISIBLE_ONLY.test(trimmedName) ? '' : trimmedName,
      description: trim(description) === '' ? null : description,
    }
    const invalid = validate(cleaned)
    setErrors(invalid)
    if (invalid.name || invalid.description) return

    setIsSaving(true)
    try {
      await onSubmit(cleaned)
    } catch (error) {
      setIsSaving(false)
      if (!(error instanceof ApiError)) throw error
      setErrors(toFormErrors(error))
      return
    }
    // The dialog's close event calls onClose. The ref is null if the form is already gone.
    dialogRef.current?.close()
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby={`${id}-title`}
      // A running save cannot be taken back, so the form stays open to keep the text if it fails.
      // Chrome can close it on Escape despite onCancel; browsers without closedby need onCancel.
      closedby={isSaving ? 'none' : 'closerequest'}
      onCancel={(event) => {
        if (isSaving) event.preventDefault()
      }}
      onClose={onClose}
    >
      <h2 id={`${id}-title`}>{project ? 'Edit project' : 'Create project'}</h2>
      <form
        onSubmit={(event) => {
          event.preventDefault()
          void save()
        }}
      >
        <div>
          <label htmlFor={`${id}-name`}>Name</label>
          <input
            id={`${id}-name`}
            value={name}
            readOnly={isSaving}
            onChange={(event) => setName(event.target.value)}
            aria-invalid={errors.name !== undefined}
            aria-describedby={errors.name && `${id}-name-error`}
          />
          {/* An alert, so that it is announced even if the focus is already in the field. */}
          {errors.name && (
            <p id={`${id}-name-error`} role="alert">
              {errors.name}
            </p>
          )}
        </div>
        <div>
          <label htmlFor={`${id}-description`}>Description (optional)</label>
          <textarea
            id={`${id}-description`}
            value={description}
            readOnly={isSaving}
            onChange={(event) => setDescription(event.target.value)}
            aria-invalid={errors.description !== undefined}
            aria-describedby={errors.description && `${id}-description-error`}
          />
          {errors.description && (
            <p id={`${id}-description-error`} role="alert">
              {errors.description}
            </p>
          )}
        </div>
        {errors.form && <p role="alert">{errors.form}</p>}
        <button type="submit">{project ? 'Save' : 'Create'}</button>
        <button type="button" disabled={isSaving} onClick={() => dialogRef.current?.close()}>
          Cancel
        </button>
      </form>
    </dialog>
  )
}
