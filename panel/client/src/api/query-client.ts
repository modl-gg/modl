import { QueryClient } from "@tanstack/react-query";
import { isRetryableHttpError } from "./http-error.ts";

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      refetchInterval: false,
      refetchOnWindowFocus: false,
      refetchOnReconnect: true,
      staleTime: 30_000,
      retry: (failureCount, error) => failureCount < 1 && isRetryableHttpError(error),
    },
    mutations: {
      retry: false,
      gcTime: 0,
    },
  },
});
