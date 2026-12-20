package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.CategoryCommodityRequest;
import com.agricontract.product.application.dto.CategoryDetail;
import com.agricontract.product.application.dto.CategoryPage;
import com.agricontract.product.application.dto.CategoryResponse;
import com.agricontract.product.application.dto.CategoryReviewQuery;
import com.agricontract.product.application.dto.RejectCategoryRequest;
import com.agricontract.product.application.dto.RenameCategoryRequest;
import com.agricontract.product.application.usecase.ApproveCategoryUseCase;
import com.agricontract.product.application.usecase.ArchiveCategoryUseCase;
import com.agricontract.product.application.usecase.AssignCategoryCommodityUseCase;
import com.agricontract.product.application.usecase.ListCategoriesForReviewUseCase;
import com.agricontract.product.application.usecase.RejectCategoryUseCase;
import com.agricontract.product.application.usecase.RenameCategoryUseCase;
import com.agricontract.product.application.usecase.UnarchiveCategoryUseCase;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

// Category moderation under the canonical admin prefix (api-gateway design §3), OPERATOR only, no ADMIN fallback
// (data-governance §5.4).
@RestController
@RequestMapping("/api/v1/admin/categories")
@RequiredArgsConstructor
@PreAuthorize("hasRole('OPERATOR')")
public class AdminCategoryController {

    private final ApproveCategoryUseCase approveCategoryUseCase;
    private final RejectCategoryUseCase rejectCategoryUseCase;
    private final AssignCategoryCommodityUseCase assignCategoryCommodityUseCase;
    private final ListCategoriesForReviewUseCase listCategoriesForReviewUseCase;
    private final RenameCategoryUseCase renameCategoryUseCase;
    private final ArchiveCategoryUseCase archiveCategoryUseCase;
    private final UnarchiveCategoryUseCase unarchiveCategoryUseCase;

    // The Operator picks the commodity on approval; a body without it is 400.
    @PutMapping("/{categoryId}/approve")
    public ResponseEntity<CategoryResponse> approve(
            @PathVariable String categoryId,
            @RequestBody @Valid CategoryCommodityRequest request) {
        return ResponseEntity.ok(approveCategoryUseCase.execute(categoryId, request.commodity()));
    }

    @PutMapping("/{categoryId}/reject")
    public ResponseEntity<CategoryResponse> reject(
            @PathVariable String categoryId,
            @RequestBody @Valid RejectCategoryRequest request) {
        return ResponseEntity.ok(rejectCategoryUseCase.execute(categoryId, request.reason()));
    }

    // Maps a category approved before V7 (commodity NULL) so it can back products and listings again.
    @PutMapping("/{categoryId}/commodity")
    public ResponseEntity<CategoryResponse> assignCommodity(
            @PathVariable String categoryId,
            @RequestBody @Valid CategoryCommodityRequest request) {
        return ResponseEntity.ok(assignCategoryCommodityUseCase.execute(categoryId, request.commodity()));
    }

    /** listCategoriesForReview (#901): PENDING oldest first, any other status (or none) by name. */
    @GetMapping
    public ResponseEntity<CategoryPage> list(@ModelAttribute @Valid CategoryReviewQuery query) {
        return ResponseEntity.ok(listCategoriesForReviewUseCase.execute(query.getStatus(), query.getQ(),
                query.toPageQuery()));
    }

    /** renameCategory (#901): PENDING or APPROVED; a name taken by another category, archived included, is 409. */
    @PutMapping("/{categoryId}")
    public ResponseEntity<CategoryDetail> rename(@PathVariable String categoryId,
                                                 @RequestBody @Valid RenameCategoryRequest request) {
        return ResponseEntity.ok(renameCategoryUseCase.execute(categoryId, request.name()));
    }

    /** archiveCategory (#901, D157): APPROVED → ARCHIVED. */
    @PostMapping("/{categoryId}/archive")
    public ResponseEntity<CategoryDetail> archive(@PathVariable String categoryId) {
        return ResponseEntity.ok(archiveCategoryUseCase.execute(categoryId));
    }

    /** unarchiveCategory (#901, D157): ARCHIVED → APPROVED, same id. */
    @PostMapping("/{categoryId}/unarchive")
    public ResponseEntity<CategoryDetail> unarchive(@PathVariable String categoryId) {
        return ResponseEntity.ok(unarchiveCategoryUseCase.execute(categoryId));
    }
}
