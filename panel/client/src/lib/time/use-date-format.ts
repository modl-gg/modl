import { useSyncExternalStore } from 'react';
import { currentDateFormat, subscribeToDateFormat, type DateFormatChoice } from '@/lib/time/date-utils';

export function useDateFormat(): DateFormatChoice {
  return useSyncExternalStore(subscribeToDateFormat, currentDateFormat);
}
