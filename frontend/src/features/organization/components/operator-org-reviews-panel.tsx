import { useAuthStore } from "@/shared/auth/auth-store"
import { EmptyState } from "@/shared/ui/empty-state"
import type { OrgReview } from "../api/organizations"
import { OperatorOrgReviewCard } from "./operator-org-review-card"

interface OperatorOrgReviewsPanelProps {
  reviews: OrgReview[]
}

export function OperatorOrgReviewsPanel({
  reviews,
}: OperatorOrgReviewsPanelProps) {
  const { userId } = useAuthStore()

  if (reviews.length === 0) {
    return (
      <EmptyState
        icon="task_alt"
        title="Không có hồ sơ tổ chức nào chờ duyệt"
        description="Khi có tổ chức đăng ký mới hoặc nộp giấy uỷ quyền ký, hồ sơ sẽ xuất hiện tại đây."
      />
    )
  }

  return (
    <div className="space-y-4">
      {reviews.map((review) => (
        <OperatorOrgReviewCard
          key={review.reviewId}
          review={review}
          currentUserId={userId}
        />
      ))}
    </div>
  )
}
