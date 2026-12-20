import { useRef, useState } from 'react'
import { DeleteProjectDialog } from './DeleteProjectDialog'
import { ProjectDescription } from './ProjectDescription'
import { ProjectForm } from './ProjectForm'
import {
  isProjectGone,
  useCreateProject,
  useDeleteProject,
  useProjects,
  useUpdateProject,
  type ProjectResponse,
} from './projectsApi'

export function ProjectsPage() {
  const { data: projects, error, isPending, refetch } = useProjects()
  const createProject = useCreateProject()
  const updateProject = useUpdateProject()
  const deleteProject = useDeleteProject()
  const [isCreating, setIsCreating] = useState(false)
  const [editedProject, setEditedProject] = useState<ProjectResponse>()
  const [projectToDelete, setProjectToDelete] = useState<ProjectResponse>()
  /** Why the last action closed its dialog without being done. */
  const [notice, setNotice] = useState<string>()
  const newProjectButton = useRef<HTMLButtonElement>(null)
  /** Set when a project is gone, and with it the button that opened the dialog. */
  const isProjectRemoved = useRef(false)

  /** Called once a dialog has closed. Without this, the focus would be left on the page body. */
  function keepFocus() {
    if (!isProjectRemoved.current) return
    isProjectRemoved.current = false
    newProjectButton.current?.focus()
  }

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
      {notice && <p role="alert">{notice}</p>}
      {projects && (
        <>
          {/* One button for both cases, so focus can return to it after the first project is created. */}
          <button
            ref={newProjectButton}
            type="button"
            onClick={() => {
              setNotice(undefined)
              setIsCreating(true)
            }}
          >
            {projects.length === 0 && !error ? 'Create your first project' : 'New project'}
          </button>
          <ul className="project-list">
            {projects.map((project) => (
              <li key={project.id}>
                <h2>{project.name}</h2>
                <ProjectDescription projectName={project.name} description={project.description} />
                <button
                  type="button"
                  aria-label={`Edit ${project.name}`}
                  onClick={() => {
                    setNotice(undefined)
                    setEditedProject(project)
                  }}
                >
                  Edit
                </button>
                <button
                  type="button"
                  aria-label={`Delete ${project.name}`}
                  onClick={() => {
                    setNotice(undefined)
                    setProjectToDelete(project)
                  }}
                >
                  Delete
                </button>
              </li>
            ))}
          </ul>
        </>
      )}
      {isCreating && (
        <ProjectForm onSubmit={createProject.mutateAsync} onClose={() => setIsCreating(false)} />
      )}
      {editedProject && (
        <ProjectForm
          project={editedProject}
          onSubmit={async (project) => {
            try {
              await updateProject.mutateAsync({ id: editedProject.id, project })
            } catch (error) {
              // Nothing is left to edit, so let the form close and explain why on the page.
              if (!isProjectGone(error)) throw error
              setNotice(error.message)
              isProjectRemoved.current = true
            }
          }}
          onClose={() => {
            setEditedProject(undefined)
            keepFocus()
          }}
        />
      )}
      {projectToDelete && (
        <DeleteProjectDialog
          projectName={projectToDelete.name}
          onConfirm={async () => {
            try {
              await deleteProject.mutateAsync(projectToDelete.id)
            } catch (error) {
              // Nothing is left to delete, so let the dialog close and explain why on the page.
              if (!isProjectGone(error)) throw error
              setNotice(error.message)
            }
            isProjectRemoved.current = true
          }}
          onClose={() => {
            setProjectToDelete(undefined)
            keepFocus()
          }}
        />
      )}
    </main>
  )
}
