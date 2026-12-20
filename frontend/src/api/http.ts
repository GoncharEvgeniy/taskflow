import type { components } from './types'

type Problem = components['schemas']['Problem']
type FieldProblem = components['schemas']['FieldProblem']

const GENERAL_MESSAGE = 'Something went wrong. Please try again.'
// Long enough for a slow connection, and short enough that a hung save does not lock its dialog for good.
const TIMEOUT_MS = 10_000

/** The only error that `request` throws. Its message can be shown to the user. */
export class ApiError extends Error {
  override readonly name = 'ApiError'
  /** Undefined unless the API itself reported the error. A proxy's 404, for example, says nothing about a project. */
  readonly status: number | undefined
  readonly fieldErrors: FieldProblem[]

  constructor(
    message: string,
    status?: number,
    fieldErrors: FieldProblem[] = [],
    options?: ErrorOptions,
  ) {
    super(message, options)
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

/** Sends a request and returns its JSON body, or undefined for an empty 204 response. */
export async function request<T>(method: string, url: string, body?: unknown): Promise<T> {
  let response: Response
  let problem: Problem
  try {
    response = await fetch(url, {
      method,
      // Also limits reading the answer.
      signal: AbortSignal.timeout(TIMEOUT_MS),
      ...(body !== undefined && {
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      }),
    })
    if (response.status === 204) return undefined as T
    if (response.ok) return (await response.json()) as T
    if (!response.headers.get('Content-Type')?.startsWith('application/problem+json')) {
      throw new Error(`Unexpected ${response.status} response that is not a problem`)
    }
    problem = (await response.json()) as Problem
  } catch (cause) {
    throw new ApiError(GENERAL_MESSAGE, undefined, [], { cause })
  }
  throw new ApiError(problem.detail, response.status, problem.errors)
}
