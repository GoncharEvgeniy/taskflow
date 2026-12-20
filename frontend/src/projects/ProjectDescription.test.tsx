import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ProjectDescription } from './ProjectDescription'

const LINE_HEIGHT = 24
const CLAMPED = 'project-description-clamped'

// jsdom has no layout, so these tests supply the number of lines the text takes up.
let lines: number
const resizeCallbacks = new Set<() => void>()

class FakeResizeObserver {
  private readonly callback: () => void

  constructor(callback: () => void) {
    this.callback = callback
  }

  observe() {
    resizeCallbacks.add(this.callback)
    this.callback() // Browsers also report the size once when observing starts
  }

  disconnect() {
    resizeCallbacks.delete(this.callback)
  }
}

function resizeSoTextTakes(newLines: number) {
  lines = newLines
  act(() => resizeCallbacks.forEach((callback) => callback()))
}

beforeEach(() => {
  vi.stubGlobal('ResizeObserver', FakeResizeObserver)
  vi.spyOn(Element.prototype, 'scrollHeight', 'get').mockImplementation(() => lines * LINE_HEIGHT)
  vi.spyOn(Element.prototype, 'clientHeight', 'get').mockImplementation(function (this: Element) {
    const visibleLines = this.classList.contains(CLAMPED) ? Math.min(lines, 2) : lines
    return visibleLines * LINE_HEIGHT
  })
})

afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  resizeCallbacks.clear()
})

describe('ProjectDescription', () => {
  it('AC-001-29: text over two lines expands and shortens by keyboard', async () => {
    lines = 3
    const user = userEvent.setup()
    render(<ProjectDescription description={'one\ntwo\nthree'} />)
    const text = screen.getByText(/one/)
    expect(text.textContent).toBe('one\ntwo\nthree')
    expect(text).toHaveClass(CLAMPED)

    await user.tab()
    expect(screen.getByRole('button', { name: 'Show more' })).toHaveFocus()
    await user.keyboard('{Enter}')

    expect(text).not.toHaveClass(CLAMPED)
    expect(screen.queryByRole('button', { name: 'Show more' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Show less' })).toHaveFocus()

    await user.keyboard(' ')

    expect(text).toHaveClass(CLAMPED)
    expect(screen.getByRole('button', { name: 'Show more' })).toHaveFocus()
  })

  it('AC-001-30: text that fits in two lines has no control', () => {
    lines = 2
    render(<ProjectDescription description="Short text" />)

    expect(screen.getByText('Short text')).toBeInTheDocument()
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })

  it('AC-001-30: removing the description removes the text and its control', () => {
    lines = 3
    const { container, rerender } = render(<ProjectDescription description="Long text" />)
    expect(screen.getByRole('button', { name: 'Show more' })).toBeInTheDocument()

    rerender(<ProjectDescription description={null} />)

    expect(container).toBeEmptyDOMElement()
  })

  it('AC-001-29, AC-001-30: a resize adds and removes "Show more"', () => {
    lines = 2
    render(<ProjectDescription description="Some text" />)
    expect(screen.queryByRole('button')).not.toBeInTheDocument()

    resizeSoTextTakes(3)
    expect(screen.getByRole('button', { name: 'Show more' })).toBeInTheDocument()

    resizeSoTextTakes(2)
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })

  it('AC-001-29, AC-001-30: a resize while expanded keeps "Show less" only while it is needed', async () => {
    lines = 4
    const user = userEvent.setup()
    render(<ProjectDescription description="Some text" />)
    await user.click(screen.getByRole('button', { name: 'Show more' }))

    resizeSoTextTakes(3)
    expect(screen.getByRole('button', { name: 'Show less' })).toBeInTheDocument()
    expect(screen.getByText('Some text')).not.toHaveClass(CLAMPED)

    resizeSoTextTakes(2)
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })

  it('AC-001-29, AC-001-30: a changed description is measured again', () => {
    lines = 2
    const { rerender } = render(<ProjectDescription description="Short text" />)
    expect(screen.queryByRole('button')).not.toBeInTheDocument()

    lines = 3
    rerender(<ProjectDescription description="Longer text" />)

    expect(screen.getByRole('button', { name: 'Show more' })).toBeInTheDocument()
  })

  it('AC-001-31: formatting code appears as typed', () => {
    lines = 1
    render(<ProjectDescription description="<b>text</b>" />)

    expect(screen.getByText('<b>text</b>')).toBeInTheDocument()
  })
})
