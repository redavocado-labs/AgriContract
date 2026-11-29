package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.dto.UpdatePlotPinRequest;
import com.agricontract.product.common.exception.PlotUnderReviewException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.testsupport.InlineTransactionRunner;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Two identical updatePlot requests with the same Idempotency-Key (D113): both miss the key at first, the first commits
 * its 200 and opens an overlap review, the second takes the plot lock after it. The second must get the first 200 and
 * body, not the PLOT_UNDER_REVIEW that the first request's own review would cause.
 */
@ExtendWith(MockitoExtension.class)
class UpdatePlotUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-11-29T19:00:00Z");
    private static final String SELLER = "seller-1";
    private static final String KEY = "key-1";
    private static final RegistryEntryId ID = new RegistryEntryId("plot-1");

    @Mock private PlotRegistryRepository plotRegistryRepository;
    @Mock private PlotReviewRepository plotReviewRepository;
    @Mock private PlotRegistrar plotRegistrar;
    @Mock private PlotWriteKeys writeKeys;

    private UpdatePlotUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        useCase = new UpdatePlotUseCaseImpl(plotRegistryRepository, plotReviewRepository, plotRegistrar, writeKeys,
                new InlineTransactionRunner(), Clock.fixed(NOW, ZoneOffset.UTC));
        PlotRegistryEntry plot = PlotRegistryEntry.register(ID, SELLER, "Ho A", PlotFixtures.point(),
                PlotSource.MANUAL_PIN, null, Province.DAK_LAK, NOW);
        when(plotRegistryRepository.findAllById(List.of(ID))).thenReturn(List.of(plot));
        when(plotRegistryRepository.lockById(ID)).thenReturn(Optional.of(plot));
    }

    private static UpdatePlotPinRequest movedPin() {
        return new UpdatePlotPinRequest(null, 12.67, 108.06, new BigDecimal("1.5"), null, Province.DAK_LAK);
    }

    // lenient: a request answered from its committed key never looks at the review
    private void underReview() {
        lenient().when(plotReviewRepository.findOpenFor(ID)).thenReturn(Optional.of(PlotReview.open(new PlotReviewId("r-1"),
                ID, PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk(), NOW)));
    }

    @Test
    void sameRequestCommittedWhileWaitingForTheLock_getsTheFirstAnswer_notPlotUnderReview() {
        PlotRegistryItem first = PlotRegistryItem.from(PlotRegistryEntry.register(ID, SELLER, "Ho A",
                PlotFixtures.point(), PlotSource.MANUAL_PIN, null, Province.DAK_LAK, NOW), null);
        // missed before the lock, found once the first request has committed
        when(writeKeys.replay(eq(SELLER), eq(KEY), any(), eq(PlotRegistryItem.class)))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(first));
        // the overlap review the first request opened after its commit
        underReview();

        PlotRegistryItem answer = useCase.withPin(SELLER, ID.value(), KEY, movedPin());

        assertThat(answer).isSameAs(first);
        InOrder order = inOrder(plotRegistryRepository, writeKeys);
        order.verify(plotRegistryRepository).lockById(ID);
        order.verify(writeKeys).replay(eq(SELLER), eq(KEY), any(), eq(PlotRegistryItem.class));
        verify(plotRegistryRepository, never()).update(any());
        verify(writeKeys, never()).record(any(), any(), any(), anyInt(), any());
        verifyNoInteractions(plotRegistrar);
    }

    @Test
    void freshKey_onAPlotUnderReview_isStill409() {
        underReview();

        assertThatThrownBy(() -> useCase.withPin(SELLER, ID.value(), KEY, movedPin()))
                .isInstanceOf(PlotUnderReviewException.class);

        verify(plotRegistryRepository, never()).update(any());
        verify(writeKeys, never()).record(any(), any(), any(), anyInt(), any());
    }
}
