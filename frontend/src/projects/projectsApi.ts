import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError, request } from '../api/http'
import type { components } from '../api/types'

type ProjectRequest = components['schemas']['ProjectRequest']
export type ProjectResponse = components['schemas']['ProjectResponse']

const PROJECTS_URL = '/api/v1/projects'
const PROJECTS_KEY = ['projects']

/** Whether a request failed because its project was already deleted, for example in another tab. */
export function isProjectGone(error: unknown): error is ApiError {
  return error instanceof ApiError && error.status === 404
}

export function useProjects() {
  return useQuery({
    queryKey: PROJECTS_KEY,
    queryFn: () => request<ProjectResponse[]>('GET', PROJECTS_URL),
  })
}

/**
 * Reloads the list after a change. A failed change reloads it too, because the name may belong to a project that is not
 * shown yet, or the change was saved and only the answer was lost.
 */
function useReloadProjects() {
  const queryClient = useQueryClient()
  const reload = () => queryClient.invalidateQueries({ queryKey: PROJECTS_KEY })
  return {
    // Returning the promise keeps the dialog open until the list is up to date.
    onSuccess: reload,
    // The error message does not wait for the list, unless the project is gone and has to leave it first.
    onError: (error: Error) => {
      const reloading = reload()
      return isProjectGone(error) ? reloading : undefined
    },
  }
}

export function useCreateProject() {
  return useMutation({
    mutationFn: (project: ProjectRequest) =>
      request<ProjectResponse>('POST', PROJECTS_URL, project),
    ...useReloadProjects(),
  })
}

export function useUpdateProject() {
  return useMutation({
    mutationFn: ({ id, project }: { id: number; project: ProjectRequest }) =>
      request<ProjectResponse>('PUT', `${PROJECTS_URL}/${id}`, project),
    ...useReloadProjects(),
  })
}

export function useDeleteProject() {
  return useMutation({
    mutationFn: (id: number) => request<undefined>('DELETE', `${PROJECTS_URL}/${id}`),
    ...useReloadProjects(),
  })
}
