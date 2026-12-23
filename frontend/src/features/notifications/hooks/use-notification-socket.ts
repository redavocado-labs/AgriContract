import { useEffect, useRef, useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { create } from "zustand"
import { parseApiError } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import {
  STABLE_CONNECTION_MS,
  buildNotificationSocketUrl,
  issueWebSocketTicket,
  nextReconnectDelayMs,
  parseNotificationPushMessage,
} from "../api/socket"
import { notificationKeys } from "./notification-keys"

interface NotificationSocketState {
  connected: boolean
}

export const useNotificationSocketStore = create<NotificationSocketState>(
  () => ({
    connected: false,
  })
)

export function useNotificationSocketOpen(): boolean {
  return useNotificationSocketStore((state) => state.connected)
}

export interface NotificationSocketLike {
  onopen: ((event: Event) => void) | null
  onmessage: ((event: MessageEvent) => void) | null
  onerror: ((event: Event) => void) | null
  onclose: ((event: CloseEvent) => void) | null
  close: (code?: number, reason?: string) => void
}

export interface UseNotificationSocketOptions {
  enabled?: boolean
  createSocket?: (url: string) => NotificationSocketLike
  random?: () => number
  stableConnectionMs?: number
}

const defaultCreateSocket = (url: string): NotificationSocketLike =>
  new WebSocket(url)

export function useNotificationSocket(
  options: UseNotificationSocketOptions = {}
): void {
  const authenticated = useAuthStore((state) => state.authenticated)
  const userId = useAuthStore((state) => state.userId)
  const token = useAuthStore((state) => state.token)
  const queryClient = useQueryClient()

  const isOfflineBf04 =
    import.meta.env.DEV && import.meta.env.VITE_MOCK_API === "bf04"
  const enabled = options.enabled ?? !isOfflineBf04
  const createSocket = options.createSocket ?? defaultCreateSocket
  const random = options.random ?? Math.random
  const stableConnectionMs =
    options.stableConnectionMs ?? STABLE_CONNECTION_MS

  const createSocketRef = useRef(createSocket)
  createSocketRef.current = createSocket
  const randomRef = useRef(random)
  randomRef.current = random

  const blockedTokenRef = useRef<string | null>(null)
  const [sessionEpoch, setSessionEpoch] = useState(0)

  useEffect(() => {
    if (!authenticated) {
      blockedTokenRef.current = null
      return
    }
    if (
      blockedTokenRef.current !== null &&
      token &&
      token !== blockedTokenRef.current
    ) {
      blockedTokenRef.current = null
      setSessionEpoch((current) => current + 1)
    }
  }, [authenticated, token])

  useEffect(() => {
    blockedTokenRef.current = null
  }, [userId])

  useEffect(() => {
    if (!enabled || !authenticated || !userId || typeof WebSocket === "undefined") {
      useNotificationSocketStore.setState({ connected: false })
      return
    }

    let cancelled = false
    let attempt = 0
    let socket: NotificationSocketLike | null = null
    let abortController: AbortController | null = null
    let reconnectTimer: ReturnType<typeof setTimeout> | null = null
    let stableTimer: ReturnType<typeof setTimeout> | null = null

    const clearTimers = () => {
      if (reconnectTimer !== null) {
        clearTimeout(reconnectTimer)
        reconnectTimer = null
      }
      if (stableTimer !== null) {
        clearTimeout(stableTimer)
        stableTimer = null
      }
    }

    const closeSocket = () => {
      if (!socket) return
      const active = socket
      socket = null
      active.onopen = null
      active.onmessage = null
      active.onerror = null
      active.onclose = null
      try {
        active.close()
      } catch {
        /* Ignore close errors during teardown. */
      }
    }

    const scheduleReconnect = () => {
      if (cancelled) return
      clearTimers()
      const delay = nextReconnectDelayMs(attempt, randomRef.current)
      attempt += 1
      reconnectTimer = setTimeout(() => {
        reconnectTimer = null
        void connect()
      }, delay)
    }

    const connect = async () => {
      if (cancelled) return
      clearTimers()
      abortController?.abort()
      const controller = new AbortController()
      abortController = controller

      let ticket: string
      try {
        const issued = await issueWebSocketTicket(controller.signal)
        ticket = issued.ticket
      } catch (error) {
        if (cancelled || controller.signal.aborted) return
        useNotificationSocketStore.setState({ connected: false })
        if (parseApiError(error).status === 401) {
          blockedTokenRef.current = useAuthStore.getState().token ?? "__401__"
          return
        }
        scheduleReconnect()
        return
      }

      if (cancelled) return

      let ws: NotificationSocketLike
      try {
        ws = createSocketRef.current(buildNotificationSocketUrl(ticket))
      } catch {
        useNotificationSocketStore.setState({ connected: false })
        scheduleReconnect()
        return
      }

      socket = ws
      let closed = false

      const handleDisconnect = () => {
        if (closed) return
        closed = true
        if (socket === ws) {
          socket = null
        }
        if (stableTimer !== null) {
          clearTimeout(stableTimer)
          stableTimer = null
        }
        useNotificationSocketStore.setState({ connected: false })
        scheduleReconnect()
      }

      ws.onopen = () => {
        if (cancelled) {
          closeSocket()
          return
        }
        useNotificationSocketStore.setState({ connected: true })
        void queryClient.invalidateQueries({
          queryKey: notificationKeys.lists,
        })
        void queryClient.invalidateQueries({
          queryKey: notificationKeys.unreadCount,
        })
        stableTimer = setTimeout(() => {
          attempt = 0
          stableTimer = null
        }, stableConnectionMs)
      }

      ws.onmessage = (event) => {
        if (cancelled) return
        const message = parseNotificationPushMessage(event.data)
        if (!message) return
        if (message.kind === "NOTIFICATION") {
          queryClient.setQueryData(
            notificationKeys.unreadCount,
            message.unreadCount
          )
          void queryClient.invalidateQueries({
            queryKey: notificationKeys.lists,
          })
          return
        }
        queryClient.setQueryData(
          notificationKeys.unreadCount,
          message.unreadCount
        )
      }

      ws.onerror = () => {
        if (cancelled) return
        ws.onopen = null
        ws.onmessage = null
        ws.onerror = null
        ws.onclose = null
        try {
          ws.close()
        } catch {
          /* Ignore close error after transport failure. */
        }
        handleDisconnect()
      }

      ws.onclose = () => {
        if (cancelled) return
        handleDisconnect()
      }
    }

    void connect()

    return () => {
      cancelled = true
      abortController?.abort()
      abortController = null
      clearTimers()
      closeSocket()
      useNotificationSocketStore.setState({ connected: false })
    }
  }, [authenticated, enabled, queryClient, sessionEpoch, stableConnectionMs, userId])
}
