import * as React from "react"

import { FIELD_CLASSES } from "@/components/ui/field-styles"
import { cn } from "@/lib/utils"

function Input({ className, type, ...props }: React.ComponentProps<"input">) {
  return (
    <input
      type={type}
      className={cn(
        FIELD_CLASSES,
        "flex h-10 w-full px-3 py-2 text-base file:border-0 file:bg-transparent file:text-sm file:font-medium file:text-foreground placeholder:text-muted-foreground md:text-sm",
        className
      )}
      {...props}
    />
  )
}

export { Input }
