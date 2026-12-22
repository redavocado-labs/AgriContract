package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryResponse;
import com.agricontract.product.application.dto.ProposeCategoryRequest;
import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.common.exception.DuplicateCategoryException;
import com.agricontract.product.common.exception.UserServiceUnavailableException;
import com.agricontract.product.common.util.TextNormalizer;
import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.SellerOrganization;
import com.agricontract.product.domain.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProposeCategoryUseCaseImpl implements ProposeCategoryUseCase {

    private final CategoryRepository categoryRepository;
    private final UserContactPort userContactPort;
    private final SellerOrganizationPort organizationPort;

    @Override
    public CategoryResponse execute(ProposeCategoryRequest request, String proposedBy) {
        String normalizedName = TextNormalizer.normalize(request.name());

        // Duplicate blocks regardless of existing status (PENDING/APPROVED/REJECTED all count).
        if (categoryRepository.findByNormalizedName(normalizedName).isPresent()) {
            throw new DuplicateCategoryException(request.name());
        }

        // Snapshot the proposer's contact email from user-service; fails closed if it cannot be resolved.
        String proposedByEmail = userContactPort.getEmail(proposedBy);

        CategoryId categoryId = (request.categoryId() != null && !request.categoryId().isBlank())
                ? new CategoryId(request.categoryId())
                : new CategoryId(UUID.randomUUID().toString());

        Category category = Category.propose(categoryId, request.name(), normalizedName, proposedBy, proposedByEmail);
        category.proposedByOrganization(proposerOrganizationName(proposedBy));

        // a concurrent propose of the same name trips uq_categories_normalized_name; the repository reports it as
        // DuplicateCategoryException
        return toResponse(categoryRepository.save(category));
    }

    // Display only (CategoryDetail.proposedByOrgName): an outage leaves it null and never blocks the proposal.
    private String proposerOrganizationName(String proposedBy) {
        try {
            return organizationPort.organizationOf(proposedBy).map(SellerOrganization::name).orElse(null);
        } catch (UserServiceUnavailableException e) {
            log.warn("event=category_proposer_organization_unread reason=user_service_unavailable");
            return null;
        }
    }

    private CategoryResponse toResponse(Category category) {
        return CategoryResponse.builder()
                .categoryId(category.getCategoryId().value())
                .name(category.getName())
                .status(category.getStatus())
                .rejectionReason(category.getRejectionReason())
                .proposedBy(category.getProposedBy())
                .proposedByOrgName(category.getProposedByOrgName())
                .commodity(category.getCommodity())
                .build();
    }
}
