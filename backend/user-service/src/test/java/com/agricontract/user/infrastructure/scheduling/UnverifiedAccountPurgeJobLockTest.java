package com.agricontract.user.infrastructure.scheduling;

import com.agricontract.user.application.usecase.PurgeUnverifiedAccountsUseCase;
import com.agricontract.user.infrastructure.config.SchedulerLockConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** #993: the purge runs on one replica at a time, through the shedlock table of V15. */
@JdbcTest(properties = {
        "user.unverified-account.purge.enabled=true",
        "user.unverified-account.purge.lock-at-least-for=PT0S"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({SchedulerLockConfiguration.class, UnverifiedAccountPurgeJob.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class UnverifiedAccountPurgeJobLockTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Autowired private UnverifiedAccountPurgeJob job;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockBean private PurgeUnverifiedAccountsUseCase purge;

    @BeforeEach
    void setUp() {
        // Release, never delete: ShedLock remembers which lock rows it inserted and from then on only UPDATEs them.
        jdbcTemplate.update("UPDATE shedlock SET lock_until = UTC_TIMESTAMP(3)");
    }

    @Test
    void aRunWhileAnotherHoldsTheLock_isSkipped() throws Exception {
        CountDownLatch firstRunning = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(purge.execute()).thenAnswer(inv -> {
            firstRunning.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return 0;
        });

        CompletableFuture<Void> first = CompletableFuture.runAsync(job::run);
        assertThat(firstRunning.await(10, TimeUnit.SECONDS)).isTrue();
        job.run(); // the other replica's turn comes while the first still runs
        release.countDown();
        first.get(10, TimeUnit.SECONDS);

        verify(purge, times(1)).execute();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shedlock WHERE name = 'unverified-account-purge'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void theNextRun_afterTheFirstEnds_takesTheLockAgain() {
        when(purge.execute()).thenReturn(0);

        job.run();
        job.run();

        verify(purge, times(2)).execute();
    }
}
