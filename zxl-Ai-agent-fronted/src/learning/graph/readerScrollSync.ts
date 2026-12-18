export interface ScrollReader { scrollTop: number }

/** Programmatic scroll events belong to a specific reader/node, never its successor. */
export function createReaderScrollSync(frame: () => Promise<void> = () => new Promise(resolve => requestAnimationFrame(() => resolve()))) {
  let revision = 0
  let owner: { nodeId: string; reader: ScrollReader } | undefined

  function invalidate(): void { revision++; owner = undefined }

  async function synchronize(nodeId: string, reader: ScrollReader, scrollTop: number,
    isCurrent: () => boolean = () => true): Promise<boolean> {
    const version = ++revision
    owner = undefined
    const position = Number.isFinite(scrollTop) ? Math.max(0, scrollTop) : 0
    // Scroll events are delivered before animation frames. Keep ownership suspended
    // through layout and its resulting scroll events, without guessing a sleep time.
    for (let pass = 0; pass < 3; pass++) {
      if (version !== revision || !isCurrent()) return false
      reader.scrollTop = position
      await frame()
    }
    if (version !== revision || !isCurrent()) return false
    owner = { nodeId, reader }
    return true
  }

  return {
    invalidate,
    synchronize,
    accepts(nodeId: string, reader: ScrollReader): boolean {
      return owner?.nodeId === nodeId && owner.reader === reader
    },
  }
}

export function shouldPersistReaderScroll(previous: number | undefined, next: number): boolean {
  return Number.isFinite(next) && next >= 0 && (previous === undefined ? next > 0 : previous !== next)
}
