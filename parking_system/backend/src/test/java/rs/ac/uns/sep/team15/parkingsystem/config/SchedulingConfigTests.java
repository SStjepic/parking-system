package rs.ac.uns.sep.team15.parkingsystem.config;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import rs.ac.uns.sep.team15.parkingsystem.session.service.SessionJobService;

import static org.assertj.core.api.Assertions.assertThat;

/** The job service is a mock, so the live scheduler can't change rows that other test classes use. */
@SpringBootTest(properties = "app.jobs.enabled=true")
@ActiveProfiles("test")
@DirtiesContext
class SchedulingConfigTests {

    @Autowired
    private List<ScheduledTaskHolder> holders;

    @MockitoBean
    private SessionJobService jobs;

    @Test
    void registersBothJobs() {
        List<FixedDelayTask> tasks = holders.stream()
                .flatMap(holder -> holder.getScheduledTasks().stream())
                .map(task -> task.getTask())
                .filter(FixedDelayTask.class::isInstance)
                .map(FixedDelayTask.class::cast)
                .filter(task -> task.getRunnable().toString().contains("SessionJobs"))
                .toList();

        assertThat(tasks).extracting(task -> task.getRunnable().toString())
                .anySatisfy(name -> assertThat(name).endsWith("cancelAbandonedOrders"))
                .anySatisfy(name -> assertThat(name).endsWith("expireEndedSessions"))
                .hasSize(2);
        assertThat(tasks).allSatisfy(task -> assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofMinutes(1)));
    }
}
