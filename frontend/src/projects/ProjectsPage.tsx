import { useState } from 'react'
import { ProjectDescription } from './ProjectDescription'
import { ProjectForm } from './ProjectForm'
import { useCreateProject, useProjects } from './projectsApi'

export function ProjectsPage() {
  const { data: projects, error, isPending, refetch } = useProjects()
  const createProject = useCreateProject()
  const [isCreating, setIsCreating] = useState(false)

  return (
    <main>
      <h1>Projects</h1>
      {isPending && <p role="status">Loading projects…</p>}
      {error && (
        <div role="alert">
          <p>Projects could not be loaded. {error.message}</p>
          <button type="button" onClick={() => void refetch()}>
            Try again
          </button>
        </div>
      )}
      {projects && (
        <>
          {/* One button for both cases, so focus can return to it after the first project is created. */}
          <button type="button" onClick={() => setIsCreating(true)}>
            {projects.length === 0 && !error ? 'Create your first project' : 'New project'}
          </button>
          <ul className="project-list">
            {projects.map((project) => (
              <li key={project.id}>
                <h2>{project.name}</h2>
                <ProjectDescription description={project.description} />
              </li>
            ))}
          </ul>
        </>
      )}
      {isCreating && (
        <ProjectForm onSubmit={createProject.mutateAsync} onClose={() => setIsCreating(false)} />
      )}
    </main>
  )
}
