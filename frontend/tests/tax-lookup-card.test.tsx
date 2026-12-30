// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { afterEach, describe, expect, it } from "vitest"

import { TaxLookupCard } from "@/features/organization"

// Câu của docs/design/user-service-phase2-design.md §11 (D176), đúng từng chữ.
const NOTICE =
  "Mã số thuế sẽ được tra qua dịch vụ bên ngoài (VietQR) để đối chiếu tên, địa chỉ và trạng thái hoạt động."

function renderCard() {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <TaxLookupCard />
    </QueryClientProvider>
  )
}

afterEach(cleanup)

describe("TaxLookupCard external lookup notice (D176)", () => {
  it("says under the tax code field that an outside service is asked, before anything is sent", () => {
    renderCard()

    const field = screen.getByLabelText("Mã số thuế")
    const notice = screen.getByText(NOTICE)

    expect(field.getAttribute("aria-describedby")).toBe(notice.id)
    expect(
      field.compareDocumentPosition(notice) & Node.DOCUMENT_POSITION_FOLLOWING
    ).toBeTruthy()
    expect(
      notice.compareDocumentPosition(
        screen.getByRole("button", { name: "Tra cứu MST" })
      ) & Node.DOCUMENT_POSITION_FOLLOWING
    ).toBeTruthy()
  })

  it("keeps the notice when the tax code is refused", async () => {
    renderCard()

    await userEvent.type(screen.getByLabelText("Mã số thuế"), "123")
    await userEvent.click(screen.getByRole("button", { name: "Tra cứu MST" }))

    expect(screen.getByText(/Mã số thuế phải gồm 10 số/)).toBeTruthy()
    expect(screen.getByText(NOTICE)).toBeTruthy()
  })
})
