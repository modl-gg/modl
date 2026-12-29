export function RequiredMarker({ required }: { required: boolean }) {
  return required ? <span aria-hidden="true" className="text-destructive-text ml-1">*</span> : null;
}
