import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { request } from '../api/http'
import type { components } from '../api/types'

type ProjectRequest = components['schemas']['ProjectRequest']
type ProjectResponse = components['schemas']['ProjectResponse']

const PROJECTS_URL = '/api/v1/projects'
const PROJECTS_KEY = ['projects']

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
