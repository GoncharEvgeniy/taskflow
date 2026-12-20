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

export function useCreateProject() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (project: ProjectRequest) =>
      request<ProjectResponse>('POST', PROJECTS_URL, project),
    // Returning the promise keeps the form open until the list shows the new project.
    onSuccess: () => queryClient.invalidateQueries({ queryKey: PROJECTS_KEY }),
  })
}

export function useUpdateProject() {
  const queryClient = useQueryClient()
  const reloadProjects = () => queryClient.invalidateQueries({ queryKey: PROJECTS_KEY })
  return useMutation({
    mutationFn: ({ id, project }: { id: number; project: ProjectRequest }) =>
      request<ProjectResponse>('PUT', `${PROJECTS_URL}/${id}`, project),
    // As for create, the form stays open until the list is up to date.
    onSuccess: reloadProjects,
    onError: (error) => (isProjectGone(error) ? reloadProjects() : undefined),
  })
}

export function useDeleteProject() {
  const queryClient = useQueryClient()
  const reloadProjects = () => queryClient.invalidateQueries({ queryKey: PROJECTS_KEY })
  return useMutation({
    mutationFn: (id: number) => request<undefined>('DELETE', `${PROJECTS_URL}/${id}`),
    // As for create, the dialog stays open until the list is up to date.
    onSuccess: reloadProjects,
    onError: (error) => (isProjectGone(error) ? reloadProjects() : undefined),
  })
}
