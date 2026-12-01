import { useSearchParams } from "react-router-dom"

import { capabilities } from "@/features/contracts"
import {
  ListingPicker,
  OfferForm,
} from "@/features/contracts/components/create-contract-flow"
import { useOrganizationPermissions } from "@/features/organization"
import { AppPageShell } from "@/routes/layouts/app-page-shell"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Stepper } from "@/shared/ui/stepper"

export function CreateContractPage() {
  const [params, setParams] = useSearchParams()
  const listingId = params.get("listingId")
  const { canCreateOrSign } = useOrganizationPermissions()
  const roles = useAuthStore((state) => state.roles)
  const allowed =
    capabilities.create.enabled && canCreateOrSign && roles.includes("BUYER")

  return (
    <AppPageShell title="Tạo đề nghị hợp đồng cà phê">
      <Stepper
        steps={["Chọn nguồn hàng", "Điều khoản", "Gửi đề nghị"]}
        currentStep={listingId ? 2 : 1}
      />
      {!allowed ? (
        <Banner variant="warning">
          Chỉ bên mua có hồ sơ đã xác minh mới gửi được đề nghị hợp đồng.
        </Banner>
      ) : null}
      {listingId ? (
        <OfferForm
          key={listingId}
          listingId={listingId}
          allowed={allowed}
          onChangeListing={() => setParams({})}
        />
      ) : (
        <ListingPicker onPick={(id) => setParams({ listingId: id })} />
      )}
    </AppPageShell>
  )
}
