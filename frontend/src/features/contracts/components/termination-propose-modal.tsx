import { useRef, useState } from "react"
import type { ActionConsentStatement } from "@/features/consents"
import { newIdempotencyKey } from "@/shared/api/client"
import { parseApiError } from "@/shared/api/errors"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Modal } from "@/shared/ui/modal"
import { useToast } from "@/shared/ui/toast"
import { proposeMutualTermination } from "../api/termination"
import { contractError } from "../types/presentation"
import { TerminationConsentBlock } from "./termination-consent-block"

interface TerminationProposeModalProps {
  open: boolean
  contractId: string
  contractHash: string | null | undefined
  validHash: boolean
  statementsPending: boolean
  statement: ActionConsentStatement | null
  onClose: () => void
  onRefresh: () => Promise<void>
}

export function TerminationProposeModal({
  open,
  contractId,
  contractHash,
  validHash,
  statementsPending,
  statement,
  onClose,
  onRefresh,
}: TerminationProposeModalProps) {
  const toast = useToast()
  const [accepted, setAccepted] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const lock = useRef(false)
  const stableKey = useRef<string | null>(null)

  function handleClose() {
    if (busy) return
    stableKey.current = null
    setError("")
    setAccepted(false)
    onClose()
  }

  async function runPropose() {
    if (lock.current) return
    if (!accepted || !statement || !validHash || !contractHash) return
    lock.current = true
    setBusy(true)
    setError("")
    try {
      if (!stableKey.current) stableKey.current = newIdempotencyKey()
      await proposeMutualTermination(
        contractId,
        {
          consentStatementVersion: statement.statementVersion,
          presentedContentHash: contractHash,
        },
        stableKey.current
      )
      toast.add({
        title: "Đã gửi đề nghị chấm dứt hợp đồng theo thoả thuận",
        type: "success",
      })
      stableKey.current = null
      setAccepted(false)
      onClose()
      await onRefresh()
    } catch (failure) {
      const { status } = parseApiError(failure)
      if (status >= 400 && status < 500) {
        stableKey.current = null
      }
      setError(contractError(failure))
      if (status === 409) {
        await onRefresh()
      }
    } finally {
      lock.current = false
      setBusy(false)
    }
  }

  return (
    <Modal
      open={open}
      onOpenChange={(next) => !next && handleClose()}
      title="Đề nghị chấm dứt hợp đồng theo thoả thuận?"
      footer={
        <>
          <Button variant="outline" disabled={busy} onClick={handleClose}>
            <span>Đóng</span>
          </Button>
          <Button
            disabled={busy || !accepted || !statement || !validHash}
            onClick={() => void runPropose()}
          >
            <span>{busy ? "Đang gửi…" : "Gửi đề nghị"}</span>
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <TerminationConsentBlock
          mode="propose"
          contractHash={contractHash}
          statementsPending={statementsPending}
          statement={statement}
          accepted={accepted}
          disabled={busy}
          onAcceptedChange={setAccepted}
        />
        {error && (
          <Banner role="alert" variant="danger">
            {error}
          </Banner>
        )}
      </div>
    </Modal>
  )
}
