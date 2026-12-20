import { useEffect, useRef, useState } from 'react'
import './ProjectDescription.css'

const CLAMPED = 'project-description-clamped'

interface ProjectDescriptionProps {
  /** Tells the "Show more" buttons of different projects apart. */
  projectName: string
  description: string | null
}

export function ProjectDescription({ projectName, description }: ProjectDescriptionProps) {
  const textRef = useRef<HTMLParagraphElement>(null)
  const [isLong, setIsLong] = useState(false)
  const [isExpanded, setIsExpanded] = useState(false)

  useEffect(() => {
    const element = textRef.current
    if (!element) return

    // Expanded text hides nothing, so it is shortened for a moment to measure it.
    // This happens before the browser paints, so the user does not see it.
    const observer = new ResizeObserver(() => {
      const wasClamped = element.classList.contains(CLAMPED)
      element.classList.add(CLAMPED)
      setIsLong(element.scrollHeight > element.clientHeight)
      if (!wasClamped) element.classList.remove(CLAMPED)
    })
    observer.observe(element)
    return () => observer.disconnect()
    // A new text can have the same visible size, so it needs a new measurement.
  }, [description])

  if (description === null) return null

  return (
    <div>
      <p ref={textRef} className={`project-description${isExpanded ? '' : ` ${CLAMPED}`}`}>
        {description}
      </p>
      {isLong && (
        <button
          type="button"
          // Starts with the visible text, so that voice control still finds the button by it.
          aria-label={`${isExpanded ? 'Show less' : 'Show more'} about ${projectName}`}
          aria-expanded={isExpanded}
          onClick={() => setIsExpanded(!isExpanded)}
        >
          {isExpanded ? 'Show less' : 'Show more'}
        </button>
      )}
    </div>
  )
}
