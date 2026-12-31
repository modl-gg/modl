import { createContext } from 'react';
import type { LastStepRef } from '@/components/ui/Slide';

export const LastSetupScreenContext = createContext<LastStepRef | null>(null);
