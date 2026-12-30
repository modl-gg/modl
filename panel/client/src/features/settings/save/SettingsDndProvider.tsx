import { useEffect, type ReactNode } from 'react';
import { DndProvider, useDragLayer } from 'react-dnd';
import { HTML5Backend } from 'react-dnd-html5-backend';
import { SortAnnouncerProvider } from '@/lib/sorting/use-sort-announcer';
import { useHoldSaveBarWhile } from './SettingsSaveScope';

function acceptDragOver(event: DragEvent) {
  event.preventDefault();
  if (event.dataTransfer !== null) event.dataTransfer.dropEffect = 'move';
}

function acceptDrop(event: DragEvent) {
  event.preventDefault();
}

function useDropAcceptedAnywhereWhile(dragging: boolean) {
  useEffect(() => {
    if (!dragging) return undefined;
    window.addEventListener('dragover', acceptDragOver);
    window.addEventListener('drop', acceptDrop);
    return () => {
      window.removeEventListener('dragover', acceptDragOver);
      window.removeEventListener('drop', acceptDrop);
    };
  }, [dragging]);
}

function DragSession() {
  const dragging = useDragLayer((monitor) => monitor.isDragging());
  useHoldSaveBarWhile(dragging);
  useDropAcceptedAnywhereWhile(dragging);
  return null;
}

export function SettingsDndProvider({ children }: { children: ReactNode }) {
  return (
    <DndProvider backend={HTML5Backend}>
      <DragSession />
      <SortAnnouncerProvider>{children}</SortAnnouncerProvider>
    </DndProvider>
  );
}
