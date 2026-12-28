import { useRef, useState } from "react"
import { Link } from "react-router-dom"
import { Controller, useForm } from "react-hook-form"
import { zodResolver } from "@hookform/resolvers/zod"
import { setConsent, useConsentStatement } from "@/features/consents"
import { applyServerFieldErrors } from "@/shared/api/errors"
import { useAuthStore } from "@/shared/auth/auth-store"
import { Banner } from "@/shared/ui/banner"
import { Button } from "@/shared/ui/button"
import { Checkbox } from "@/shared/ui/checkbox"
import { RadioButton, RadioGroup } from "@/shared/ui/radio-group"
import { TextInput } from "@/shared/ui/text-input"
import { Textarea } from "@/shared/ui/textarea"
import {
  organizationFormSchema,
  organizationErrorMessage,
  registrationRoleProblem,
  type OrganizationFormValues,
} from "../api/profile"
import { useRegisterOrganization } from "../hooks/use-organization-profile"
import { OrganizationDocuments } from "./organization-documents"

export function OrganizationForm() {
  const { roles, email } = useAuthStore()
  const mutation = useRegisterOrganization()
  const termsQuery = useConsentStatement("TERMS_OF_USE")
  const terms = termsQuery.data
  const [acceptedTerms, setAcceptedTerms] = useState(false)
  const [termsError, setTermsError] = useState<string | null>(null)
  const submitting = useRef(false)
  const {
    register,
    control,
    watch,
    setError,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<OrganizationFormValues>({
    resolver: zodResolver(organizationFormSchema),
    defaultValues: {
      role:
        roles.length === 1 && (roles[0] === "BUYER" || roles[0] === "SELLER")
          ? roles[0]
          : undefined,
      organizationName: "",
      email: email ?? "",
      phone: "",
      address: "",
    },
  })
  const roleProblem = registrationRoleProblem(roles, watch("role"))
  const busy = isSubmitting || mutation.isPending
  const submit = handleSubmit(async (values) => {
    if (submitting.current) return
    if (!acceptedTerms) {
      setTermsError("Bạn cần đọc và đồng ý Điều khoản sử dụng trước khi gửi hồ sơ.")
      return
    }
    setTermsError(null)
    submitting.current = true
    try {
      await mutation.mutateAsync(values)
      if (terms) {
        try {
          await setConsent({
            code: "TERMS_OF_USE",
            scopeType: "PLATFORM",
            scopeId: "platform",
            granted: true,
            statementVersion: terms.statementVersion,
            presentedStatementHash: terms.statementHash,
          })
        } catch {
          /* Do not roll back an already created profile if consent ledger is not shipped yet. */
        }
      }
    } catch (error) {
      applyServerFieldErrors(
        error,
        setError,
        ["role", "organizationName", "email", "phone", "address"],
        {
          organizationName: "Tên doanh nghiệp chưa hợp lệ.",
          email: "Địa chỉ email liên hệ chưa hợp lệ hoặc đã được sử dụng.",
          phone: "Số điện thoại chưa đúng định dạng.",
          address: "Địa chỉ trụ sở chưa hợp lệ.",
        }
      )
    } finally {
      submitting.current = false
    }
  })
  return (
    <form onSubmit={submit} noValidate className="space-y-5">
      <section
        id="organization-profile"
        className="space-y-5 rounded-md border border-border bg-surface p-5 sm:p-6"
      >
        <h2 className="text-h3 font-bold text-text-primary">Thông tin doanh nghiệp</h2>
        <p className="text-sm text-text-secondary">
          Tên doanh nghiệp là thông tin bắt buộc. Hồ sơ được Bộ phận vận hành xem xét
          sau khi gửi; đăng ký không đồng nghĩa đã được xác minh.
        </p>
        <fieldset disabled={busy} className="space-y-5">
          <div>
            <p id="account-type-label" className="mb-2 text-sm">
              Loại tài khoản <span className="text-danger">*</span>
            </p>
            <Controller
              name="role"
              control={control}
              render={({ field }) => (
                <RadioGroup
                  aria-labelledby="account-type-label"
                  value={field.value ?? ""}
                  onValueChange={field.onChange}
                  className="flex-row flex-wrap gap-6"
                >
                  <RadioButton value="BUYER" label="Bên mua" disabled={busy} />
                  <RadioButton value="SELLER" label="Bên bán" disabled={busy} />
                </RadioGroup>
              )}
            />
            {errors.role && (
              <p role="alert" className="mt-1 text-sm text-danger">
                {errors.role.message}
              </p>
            )}
          </div>
          {roleProblem && <Banner variant="warning">{roleProblem}</Banner>}
          <TextInput
            id="organization-name"
            label="Tên doanh nghiệp"
            required
            autoComplete="organization"
            {...register("organizationName")}
            error={errors.organizationName?.message}
            aria-invalid={Boolean(errors.organizationName)}
            aria-describedby={
              errors.organizationName ? "organization-name-error" : undefined
            }
          />
          {errors.organizationName && (
            <span id="organization-name-error" className="sr-only" role="alert">
              {errors.organizationName.message}
            </span>
          )}
          <TextInput
            id="organization-email"
            label="Email liên hệ"
            type="email"
            required
            autoComplete="email"
            hint="Mã OTP ký hợp đồng và thông báo được gửi tới email này sau khi xác minh."
            {...register("email")}
            error={errors.email?.message}
          />
          <TextInput
            id="organization-phone"
            label="Số điện thoại"
            type="tel"
            autoComplete="tel"
            {...register("phone")}
            error={errors.phone?.message}
          />
          <Textarea
            id="organization-address"
            label="Địa chỉ"
            autoComplete="street-address"
            {...register("address")}
            error={errors.address?.message}
          />
        </fieldset>
      </section>
      <OrganizationDocuments />

      <section className="space-y-3 rounded-md border border-border bg-surface p-5 sm:p-6">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-h3 font-bold text-text-primary">
            Chấp thuận Điều khoản sử dụng
            {terms ? ` (Phiên bản ${terms.statementVersion})` : ""}
          </h2>
          <Link
            to="/terms"
            target="_blank"
            rel="noopener noreferrer"
            className="text-meta font-semibold text-primary underline underline-offset-4 hover:text-primary-hover"
          >
            Đọc toàn văn điều khoản
          </Link>
        </div>
        <Checkbox
          checked={acceptedTerms}
          disabled={busy}
          onCheckedChange={(checked) => {
            setAcceptedTerms(Boolean(checked))
            if (checked) setTermsError(null)
          }}
          label={
            terms?.text ??
            "Tôi đã đọc, hiểu và đồng ý tuân thủ Điều khoản sử dụng nền tảng AgriContract."
          }
        />
        {termsError ? (
          <p role="alert" className="text-meta text-danger">
            {termsError}
          </p>
        ) : null}
      </section>

      {mutation.isError && (
        <Banner role="alert" variant="danger">
          {organizationErrorMessage(mutation.error)}
        </Banner>
      )}
      <div className="flex flex-wrap items-center gap-3">
        <Button
          type="submit"
          size="lg"
          disabled={busy || Boolean(roleProblem) || !acceptedTerms}
        >
          {busy ? "Đang gửi hồ sơ…" : "Gửi hồ sơ doanh nghiệp"}
        </Button>
        <p className="text-xs text-text-secondary">
          Chỉ thông tin hồ sơ được gửi. Tệp đã chọn chưa được lưu lên hệ thống.
        </p>
      </div>
    </form>
  )
}
