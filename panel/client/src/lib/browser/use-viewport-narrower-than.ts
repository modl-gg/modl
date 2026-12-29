import { useCallback, useSyncExternalStore } from "react"

function narrowerThanQuery(width: number): string {
  return `(max-width: ${String(width - 1)}px)`
}

function isNarrowerOnServer(): boolean {
  return false
}

export function useViewportNarrowerThan(width: number): boolean {
  const subscribe = useCallback((onChange: () => void) => {
    const mql = window.matchMedia(narrowerThanQuery(width))
    mql.addEventListener("change", onChange)
    return () => { mql.removeEventListener("change", onChange); }
  }, [width])
  const isNarrower = useCallback(() => window.innerWidth < width, [width])
  return useSyncExternalStore(subscribe, isNarrower, isNarrowerOnServer)
}
