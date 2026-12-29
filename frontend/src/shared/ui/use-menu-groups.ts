import { useState } from "react"

const STORAGE_KEY = "agricontract.menu-groups"

type GroupChoices = Record<string, boolean>

function readChoices(): GroupChoices {
  try {
    const raw: unknown = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "{}")
    return raw && typeof raw === "object" ? (raw as GroupChoices) : {}
  } catch {
    return {}
  }
}

/**
 * Open/closed state of the menu groups. Every page mounts its own menu, so the
 * user's choices are kept in localStorage. The group of the current page always
 * starts open.
 */
export function useMenuGroups(activeSection: string | undefined, openByDefault: boolean) {
  const [choices, setChoices] = useState<GroupChoices>(() => {
    const saved = readChoices()
    if (activeSection) delete saved[activeSection]
    return saved
  })

  const isOpen = (section: string) =>
    choices[section] ?? (openByDefault || section === activeSection)

  function toggle(section: string) {
    const open = !isOpen(section)
    setChoices((current) => ({ ...current, [section]: open }))
    try {
      localStorage.setItem(
        STORAGE_KEY,
        JSON.stringify({ ...readChoices(), [section]: open })
      )
    } catch {
      // Storage blocked: the choice lasts until the page changes.
    }
  }

  return { isOpen, toggle }
}
