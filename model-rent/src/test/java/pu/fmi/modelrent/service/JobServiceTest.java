package pu.fmi.modelrent.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import pu.fmi.modelrent.exception.ModelRentException;
import pu.fmi.modelrent.model.Client;
import pu.fmi.modelrent.model.Job;
import pu.fmi.modelrent.model.enums.JobStatus;
import pu.fmi.modelrent.model.enums.Role;
import pu.fmi.modelrent.repository.ModelRepository;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class JobServiceTest {

    private JobService jobService;
    private ModelRepository modelRepository;
    private PriceCalculator priceCalculator;

    @BeforeEach
    void setUp(){
        modelRepository = new ModelRepository();
        priceCalculator = new PriceCalculator();

        jobService = new JobService(modelRepository, priceCalculator);
    }

    @Test
    void testThatStudentCanCreateJobWith_10_000_tokens(){

        Client client = new Client(
                "Tsvetan Ivanov",
                Role.STUDENT
        );

       Job job = jobService.submitJob(client,
                "maritsa-small-1",
                10_000
       );

       BigDecimal expectedPrice = new BigDecimal("0.50");

       assertEquals(JobStatus.QUEUED, job.getStatus());
       assertEquals(10_000, job.getTokens());
       assertEquals("maritsa-small-1", job.getModel().getName());
       assertEquals(Role.STUDENT, job.getClient().getRole());

       assertEquals(0, expectedPrice.compareTo(job.getPrice()));
    }

    @Test
    void testThatStudentCannotUseLargeModel(){

        Client client = new Client(
                "Tsvetan Ivanov",
                Role.STUDENT);

        Executable task = () -> jobService.submitJob(client,
                "rodopi-large-1",
                10_000);

        ModelRentException exception = assertThrowsExactly(
                ModelRentException.class,
                task
        );

        assertEquals(
                "Role does not allow this model",
                exception.getMessage()
        );
    }

    @Test
    @DisplayName("Студент над месечната квота: 150 000 + 60 000 > 200 000")
    void testThatStudentCannotExceedMonthlyQuota(){

        Client client = new Client(
                "Tsvetan Ivanov",
                Role.STUDENT);
        client.addUsedTokens(150_000);

        Executable task = () -> jobService.submitJob(client,
                "maritsa-small-1",
                60_000);

        ModelRentException exception = assertThrowsExactly(
                ModelRentException.class,
                task
        );

        assertEquals(
                "Monthly quota exceeded",
                exception.getMessage()
        );
    }

    @Test
    @DisplayName("Втора задача не може да стартира, докато моделът е зает")
    void testThatSecondJobCannotStartWhenModelIsBusy(){

        Client client = new Client(
                "Tsvetan Ivanov",
                Role.STUDENT);

        Job firstJob = jobService.submitJob(client,
                "maritsa-small-1",
                10_000);
        Job secondJob = jobService.submitJob(client,
                "maritsa-small-1",
                10_000);

        jobService.startJob(firstJob.getId());
        assertEquals(JobStatus.RUNNING, firstJob.getStatus());

        Executable task = () -> jobService.startJob(secondJob.getId());

        ModelRentException exception = assertThrowsExactly(
                ModelRentException.class,
                task
        );

        assertEquals(
                "Model is busy",
                exception.getMessage()
        );
    }
}
