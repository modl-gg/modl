import * as React from "react"

import { FIELD_CLASSES } from "@/components/ui/field-styles"
import { cn } from "@/lib/utils"

function Textarea({ className, ...props }: React.ComponentProps<"textarea">) {
  return (
    <textarea
      className={cn(
        FIELD_CLASSES,
        "flex min-h-20 w-full px-3 py-2 text-base placeholder:text-muted-foreground md:text-sm",
        className
      )}
      {...props}
    />
  )
}

export { Textarea }
