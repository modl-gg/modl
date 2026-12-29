import { useViewportNarrowerThan } from "./use-viewport-narrower-than"

const MOBILE_BREAKPOINT = 768

export function useIsMobile(): boolean {
  return useViewportNarrowerThan(MOBILE_BREAKPOINT)
}
