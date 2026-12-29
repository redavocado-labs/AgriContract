/** Open/close motion for popups anchored to a trigger (menu, select, tooltip). */
export const POPUP_MOTION =
  "origin-(--transform-origin) transition-[opacity,scale] duration-150 ease-out data-[ending-style]:scale-95 data-[ending-style]:opacity-0 data-[starting-style]:scale-95 data-[starting-style]:opacity-0"

/** Height motion for a Base UI `Collapsible.Panel`. */
export const COLLAPSE_MOTION =
  "h-(--collapsible-panel-height) overflow-hidden transition-[height] duration-200 ease-out data-[ending-style]:h-0 data-[starting-style]:h-0"
