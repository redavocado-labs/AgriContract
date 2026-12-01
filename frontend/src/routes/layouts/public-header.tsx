import { AccountMenu } from "@/features/organization"
import { SiteHeader } from "@/shared/layout"

function PublicHeader() {
  return <SiteHeader accountSlot={<AccountMenu />} />
}

export { PublicHeader }
