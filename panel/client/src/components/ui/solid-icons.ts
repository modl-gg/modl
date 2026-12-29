import { createLucideIcon } from 'lucide-react';

const FILLED = { fill: 'currentColor', stroke: 'none' } as const;

export const PencilSolid = createLucideIcon('pencil-solid', [
  ['path', { ...FILLED, d: 'M14.4 5.3 18.7 9.6 8.6 19.7a3 3 0 0 1-1.3.76l-3.7 1.04a.9.9 0 0 1-1.1-1.1l1.04-3.7a3 3 0 0 1 .76-1.3Z', key: 'body' }],
  ['path', { ...FILLED, d: 'm15.7 4 1.1-1.1a3.04 3.04 0 0 1 4.3 4.3L20 8.3Z', key: 'cap' }],
]);

export const TrashSolid = createLucideIcon('trash-solid', [
  ['path', { ...FILLED, d: 'M9 4v-.5A1.5 1.5 0 0 1 10.5 2h3A1.5 1.5 0 0 1 15 3.5V4h4.75a1 1 0 0 1 0 2H4.25a1 1 0 0 1 0-2Z', key: 'lid' }],
  ['path', { ...FILLED, fillRule: 'evenodd', d: 'M5.2 7.5h13.6l-.75 11.9A2.75 2.75 0 0 1 15.3 22H8.7a2.75 2.75 0 0 1-2.75-2.6ZM9.1 11.4v6.2a.9.9 0 0 0 1.8 0v-6.2a.9.9 0 0 0-1.8 0Zm4 0v6.2a.9.9 0 0 0 1.8 0v-6.2a.9.9 0 0 0-1.8 0Z', key: 'can' }],
]);
