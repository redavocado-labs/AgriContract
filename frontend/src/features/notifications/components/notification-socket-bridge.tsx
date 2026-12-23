import { useNotificationSocket } from "../hooks/use-notification-socket"

/**
 * Keeps one notification WebSocket connection alive per browser tab while
 * signed in. Mounted once above route outlets in App.tsx so route transitions
 * never tear down the socket.
 */
export function NotificationSocketBridge() {
  useNotificationSocket()
  return null
}
