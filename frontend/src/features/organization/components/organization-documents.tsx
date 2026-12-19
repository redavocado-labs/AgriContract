import { KycDocumentsPanel } from "@/features/kyc"

interface OrganizationDocumentsProps {
  variant?: "profile" | "registration"
  verificationStatus?: string | null
}

export function OrganizationDocuments({
  variant = "profile",
  verificationStatus = null,
}: OrganizationDocumentsProps) {
  if (variant === "registration") {
    return (
      <section
        className="overflow-hidden rounded-lg border border-border bg-surface"
        aria-labelledby="organization-documents-title"
      >
        <div className="px-5 py-4">
          <h2
            id="organization-documents-title"
            className="text-h2 font-bold text-text-primary"
          >
            Giấy tờ doanh nghiệp
          </h2>
        </div>
        <div className="border-t border-border-soft p-5">
          <p className="text-meta text-text-secondary">
            Sau khi đăng ký, tải giấy phép kinh doanh ở trang Hồ sơ doanh nghiệp
            để được duyệt.
          </p>
        </div>
      </section>
    )
  }

  return <KycDocumentsPanel verificationStatus={verificationStatus} />
}
