export const notificationKeys = {
  all: ["notifications"] as const,
  lists: ["notifications", "list"] as const,
  list: (unread: boolean | undefined, page: number, size: number) =>
    ["notifications", "list", unread ?? "ALL", page, size] as const,
  unreadCount: ["notifications", "unread-count"] as const,
  preferences: ["notifications", "preferences"] as const,
}
