import { useRef, useState, type ChangeEvent } from "react"
import { newIdempotencyKey } from "@/shared/api/client"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { SelectDropdown } from "@/shared/ui/select-dropdown"
import {
  KYC_CONTENT_TYPES,
  KYC_MAX_BYTES,
  type KycDocumentType,
} from "../api/kyc-documents"
import { KYC_DOCUMENT_TYPE_OPTIONS } from "../lib/kyc-document-presentation"

interface KycDocumentUploadProps {
  disabled?: boolean
  isUploading: boolean
  onUpload: (
    file: File,
    type: KycDocumentType,
    idempotencyKey: string
  ) => Promise<void>
}

function validateKycFile(file: File): string | null {
  if (
    !KYC_CONTENT_TYPES.includes(
      file.type as (typeof KYC_CONTENT_TYPES)[number]
    )
  ) {
    return "Chỉ nhận tệp PDF, JPG hoặc PNG."
  }
  if (file.size <= 0) {
    return "Tệp rỗng. Vui lòng chọn tệp hợp lệ."
  }
  if (file.size > KYC_MAX_BYTES) {
    return "Tệp lớn hơn 10 MB. Vui lòng chọn tệp nhỏ hơn."
  }
  return null
}

export function KycDocumentUpload({
  disabled = false,
  isUploading,
  onUpload,
}: KycDocumentUploadProps) {
  const inputRef = useRef<HTMLInputElement>(null)
  const [type, setType] = useState<KycDocumentType>("BUSINESS_LICENSE")
  const [selectedFile, setSelectedFile] = useState<File | null>(null)
  const [idempotencyKey, setIdempotencyKey] = useState<string | null>(null)
  const [validationError, setValidationError] = useState<string | null>(null)

  const busy = disabled || isUploading

  function handleTypeChange(value: string | null) {
    if (!value) return
    const nextType = value as KycDocumentType
    setType(nextType)
    if (selectedFile && !validationError) {
      setIdempotencyKey(newIdempotencyKey())
    }
  }

  function handleFileChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0] ?? null
    setSelectedFile(file)
    if (!file) {
      setValidationError(null)
      setIdempotencyKey(null)
      return
    }
    const problem = validateKycFile(file)
    setValidationError(problem)
    setIdempotencyKey(problem ? null : newIdempotencyKey())
  }

  async function handleUpload() {
    if (!selectedFile) return
    const problem = validateKycFile(selectedFile)
    if (problem) {
      setValidationError(problem)
      return
    }
    setValidationError(null)
    const key = idempotencyKey ?? newIdempotencyKey()
    if (!idempotencyKey) setIdempotencyKey(key)
    try {
      await onUpload(selectedFile, type, key)
      setSelectedFile(null)
      setIdempotencyKey(null)
      if (inputRef.current) inputRef.current.value = ""
    } catch {
      // Keep selectedFile and idempotencyKey so retrying sends the same key.
    }
  }

  return (
    <div className="space-y-3 rounded-md bg-surface-subtle p-4">
      <SelectDropdown
        id="kyc-document-type"
        label="Loại giấy tờ"
        options={KYC_DOCUMENT_TYPE_OPTIONS}
        value={type}
        onChange={handleTypeChange}
        disabled={busy}
      />

      <div className="flex flex-col gap-1.5">
        <label
          htmlFor="kyc-document-file"
          className="text-caption text-text-primary"
        >
          Chọn tệp giấy tờ
        </label>
        <input
          ref={inputRef}
          id="kyc-document-file"
          type="file"
          accept="application/pdf,image/jpeg,image/png"
          disabled={busy}
          onChange={handleFileChange}
          className="block w-full rounded-md border border-border-strong bg-surface px-3 py-2.5 text-body-sm text-text-primary file:mr-3 file:rounded-sm file:border-0 file:bg-surface-muted file:px-3 file:py-1.5 file:text-caption file:font-semibold file:text-text-primary"
        />
      </div>

      {validationError ? (
        <Banner role="alert" variant="danger">
          {validationError}
        </Banner>
      ) : null}

      <Button
        type="button"
        variant="outline"
        className="w-full"
        disabled={busy || !selectedFile}
        onClick={() => void handleUpload()}
      >
        <span className="ms text-base" aria-hidden="true">
          upload_file
        </span>
        <span>{isUploading ? "Đang tải lên…" : "Tải lên"}</span>
      </Button>
    </div>
  )
}
