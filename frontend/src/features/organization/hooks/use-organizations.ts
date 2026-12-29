import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  acceptOrganizationInvitation,
  approveOrganizationReview,
  cancelOrganizationInvitation,
  declineOrganizationInvitation,
  getMyOrganization,
  inviteOrganizationMember,
  listMyOrganizationAuthorizations,
  listMyOrganizationInvitations,
  listMyOrganizationMembers,
  listOrganizationReviews,
  listReceivedOrganizationInvitations,
  lookupTaxCode,
  proposeOrganizationReviewDecision,
  recheckOrganizationTaxCode,
  recheckReviewTaxCode,
  recordManualTaxLookup,
  removeOrganizationMember,
  revokeMemberAuthorization,
  setMemberTradePermission,
  type ApproveOrganizationReviewInput,
  type ManualTaxLookupInput,
  type OrgReviewProposal,
  type RevokeMemberAuthorizationInput,
} from "../api/organizations"

export const orgKeys = {
  all: ["org-v2"] as const,
  me: ["org-v2", "me"] as const,
  members: ["org-v2", "members"] as const,
  invitations: ["org-v2", "invitations"] as const,
  receivedInvitations: ["org-v2", "received-invitations"] as const,
  authorizations: ["org-v2", "authorizations"] as const,
  reviews: (stage?: string, page = 0) =>
    ["org-v2", "reviews", stage ?? "ALL", page] as const,
}

export function useMyOrganization(enabled = true) {
  return useQuery({
    queryKey: orgKeys.me,
    queryFn: ({ signal }) => getMyOrganization(signal),
    enabled,
  })
}

export function useOrgMembers(enabled = true) {
  return useQuery({
    queryKey: orgKeys.members,
    queryFn: ({ signal }) => listMyOrganizationMembers(signal),
    enabled,
  })
}

export function useOrgInvitations(enabled = true) {
  return useQuery({
    queryKey: orgKeys.invitations,
    queryFn: ({ signal }) => listMyOrganizationInvitations(signal),
    enabled,
  })
}

export function useReceivedInvitations() {
  return useQuery({
    queryKey: orgKeys.receivedInvitations,
    queryFn: ({ signal }) => listReceivedOrganizationInvitations(signal),
  })
}

export function useOrgAuthorizations(enabled = true) {
  return useQuery({
    queryKey: orgKeys.authorizations,
    queryFn: ({ signal }) => listMyOrganizationAuthorizations(signal),
    enabled,
  })
}

export function useTaxLookup() {
  return useMutation({
    mutationFn: (taxCode: string) => lookupTaxCode(taxCode),
  })
}

export function useInviteMember() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      email,
      permissions,
    }: {
      email: string
      permissions: ("TRADE" | "ADMINISTER")[]
    }) => inviteOrganizationMember(email, permissions),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.invitations })
    },
  })
}

export function useCancelInvitation() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (invitationId: string) =>
      cancelOrganizationInvitation(invitationId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.invitations })
    },
  })
}

export function useAcceptInvitation() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (invitationId: string) =>
      acceptOrganizationInvitation(invitationId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.all })
    },
  })
}

export function useDeclineInvitation() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (invitationId: string) =>
      declineOrganizationInvitation(invitationId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.receivedInvitations })
    },
  })
}

export function useToggleMemberTrade() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ userId, granted }: { userId: string; granted: boolean }) =>
      setMemberTradePermission(userId, granted),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.members })
    },
  })
}

export function useRemoveMember() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (userId: string) => removeOrganizationMember(userId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.members })
    },
  })
}

export function useRevokeMemberAuthorization() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      userId,
      ...input
    }: { userId: string } & RevokeMemberAuthorizationInput) =>
      revokeMemberAuthorization(userId, input),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.members })
      void qc.invalidateQueries({ queryKey: orgKeys.authorizations })
    },
  })
}

export function useOrgReviews(stage?: string, page = 0) {
  return useQuery({
    queryKey: orgKeys.reviews(stage, page),
    queryFn: ({ signal }) =>
      listOrganizationReviews({ stage, page, size: 20 }, signal),
  })
}

export function useProposeOrgReview() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      reviewId,
      proposal,
    }: {
      reviewId: string
      proposal: OrgReviewProposal
    }) => proposeOrganizationReviewDecision(reviewId, proposal),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.all })
    },
  })
}

export function useApproveOrgReview() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      reviewId,
      ...input
    }: { reviewId: string } & ApproveOrganizationReviewInput) =>
      approveOrganizationReview(reviewId, input),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.all })
    },
  })
}

export function useRecheckReviewTaxCode() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (reviewId: string) => recheckReviewTaxCode(reviewId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.all })
    },
  })
}

export function useRecordManualTaxLookup() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({
      reviewId,
      input,
    }: {
      reviewId: string
      input: ManualTaxLookupInput
    }) => recordManualTaxLookup(reviewId, input),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.all })
    },
  })
}

export function useRecheckOrganizationTaxCode() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (organizationId: string) =>
      recheckOrganizationTaxCode(organizationId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: orgKeys.all })
    },
  })
}
